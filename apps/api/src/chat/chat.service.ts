import {
  BadRequestException,
  ForbiddenException,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import {
  ChatConversationType,
  ChatMessageType,
  NotificationType,
  UserRole,
} from '@prisma/client';
import { NotificationsService } from '../notifications/notifications.service';
import { PrismaService } from '../prisma/prisma.service';
import { STORAGE_SERVICE, StorageService } from '../storage/storage.interface';
import { CreateConversationDto, SendMessageDto } from './chat.dto';

@Injectable()
export class ChatService {
  private readonly messageBroadcasters = new Set<
    (conversationId: string, event: string, payload: unknown) => void
  >();

  constructor(
    private readonly prisma: PrismaService,
    private readonly notifications: NotificationsService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
  ) {}

  registerBroadcaster(
    fn: (conversationId: string, event: string, payload: unknown) => void,
  ) {
    this.messageBroadcasters.add(fn);
    return () => this.messageBroadcasters.delete(fn);
  }

  private broadcast(conversationId: string, event: string, payload: unknown) {
    for (const fn of this.messageBroadcasters) {
      fn(conversationId, event, payload);
    }
  }

  async ensureParticipant(conversationId: string, userId: string) {
    const participant = await this.prisma.chatParticipant.findUnique({
      where: { conversationId_userId: { conversationId, userId } },
    });
    if (!participant) {
      throw new ForbiddenException('Not a participant in this conversation');
    }
    return participant;
  }

  async getOrCreatePickupConversation(
    pickupId: string,
    customerId: string,
    agentId: string,
    title: string,
  ) {
    const existing = await this.prisma.chatConversation.findFirst({
      where: { pickupId, type: ChatConversationType.PICKUP_CHAT },
      include: { participants: true },
    });
    if (existing) {
      const hasAgent = existing.participants.some((p) => p.userId === agentId);
      if (!hasAgent) {
        await this.prisma.chatParticipant.create({
          data: {
            conversationId: existing.id,
            userId: agentId,
            roleInChat: 'AGENT',
          },
        });
      }
      return existing;
    }

    return this.prisma.chatConversation.create({
      data: {
        pickupId,
        type: ChatConversationType.PICKUP_CHAT,
        title,
        participants: {
          create: [
            { userId: customerId, roleInChat: 'CUSTOMER' },
            { userId: agentId, roleInChat: 'AGENT' },
          ],
        },
      },
      include: { participants: true },
    });
  }

  async createOrGetConversation(userId: string, dto: CreateConversationDto) {
    if (dto.pickupId) {
      const pickup = await this.prisma.pickup.findUnique({
        where: { id: dto.pickupId },
      });
      if (!pickup) throw new NotFoundException('Pickup not found');
      if (pickup.customerId !== userId && pickup.assignedAgentId !== userId) {
        const user = await this.prisma.user.findUnique({ where: { id: userId } });
        if (user?.role !== UserRole.ADMIN) {
          throw new ForbiddenException('Not allowed on this pickup');
        }
      }
      const existing = await this.prisma.chatConversation.findFirst({
        where: { pickupId: pickup.id },
        include: {
          participants: {
            include: {
              user: { select: { id: true, fullName: true, role: true, avatarUrl: true, isOnline: true } },
            },
          },
        },
      });
      if (existing) return existing;

      const participantIds = new Set<string>([pickup.customerId, userId]);
      if (pickup.assignedAgentId) participantIds.add(pickup.assignedAgentId);

      return this.prisma.chatConversation.create({
        data: {
          pickupId: pickup.id,
          type: ChatConversationType.PICKUP_CHAT,
          title: dto.title ?? `Pickup ${pickup.pickupCode}`,
          participants: {
            create: [...participantIds].map((uid) => ({
              userId: uid,
              roleInChat: uid === pickup.customerId ? 'CUSTOMER' : 'MEMBER',
            })),
          },
        },
        include: {
          participants: {
            include: {
              user: { select: { id: true, fullName: true, role: true, avatarUrl: true, isOnline: true } },
            },
          },
        },
      });
    }

    let targetUserId = dto.recipientUserId;
    if (!targetUserId) {
      const admin = await this.prisma.user.findFirst({
        where: { role: UserRole.ADMIN, isActive: true },
        orderBy: { createdAt: 'asc' },
      });
      if (!admin) {
        throw new BadRequestException('No support admin account available');
      }
      targetUserId = admin.id;
    }

    if (targetUserId === userId) {
      throw new BadRequestException('Cannot create conversation with yourself');
    }

    const convType = dto.type ?? ChatConversationType.SUPPORT_CHAT;
    const candidates = await this.prisma.chatConversation.findMany({
      where: {
        type: convType,
        pickupId: null,
        participants: { some: { userId } },
      },
      include: {
        participants: {
          include: {
            user: { select: { id: true, fullName: true, role: true, avatarUrl: true, isOnline: true } },
          },
        },
      },
    });
    const existing = candidates.find(
      (c) =>
        c.participants.length === 2 &&
        c.participants.some((p) => p.userId === targetUserId),
    );
    if (existing) return existing;

    return this.prisma.chatConversation.create({
      data: {
        type: convType,
        title: dto.title ?? (convType === ChatConversationType.SUPPORT_CHAT ? 'GoScrap Support' : 'Direct Chat'),
        participants: {
          create: [
            { userId, roleInChat: 'MEMBER' },
            { userId: targetUserId, roleInChat: 'MEMBER' },
          ],
        },
      },
      include: {
        participants: {
          include: {
            user: { select: { id: true, fullName: true, role: true, avatarUrl: true, isOnline: true } },
          },
        },
      },
    });
  }

  async listConversations(userId: string) {
    const conversations = await this.prisma.chatConversation.findMany({
      where: { participants: { some: { userId } } },
      orderBy: [{ lastMessageAt: 'desc' }, { updatedAt: 'desc' }],
      include: {
        pickup: { select: { id: true, pickupCode: true, status: true } },
        participants: {
          include: {
            user: {
              select: {
                id: true,
                fullName: true,
                role: true,
                avatarUrl: true,
                isOnline: true,
              },
            },
          },
        },
        messages: {
          orderBy: { createdAt: 'desc' },
          take: 1,
          include: { attachments: true },
        },
      },
    });

    return Promise.all(
      conversations.map(async (conv) => {
        const selfParticipant = conv.participants.find((p) => p.userId === userId);
        const unreadCount = await this.prisma.chatMessage.count({
          where: {
            conversationId: conv.id,
            senderId: { not: userId },
            ...(selfParticipant?.lastReadAt
              ? { createdAt: { gt: selfParticipant.lastReadAt } }
              : {}),
          },
        });
        return {
          ...conv,
          lastMessage: conv.messages[0] ?? null,
          unreadCount,
        };
      }),
    );
  }

  async getMessages(userId: string, conversationId: string, limit = 50) {
    await this.ensureParticipant(conversationId, userId);
    const messages = await this.prisma.chatMessage.findMany({
      where: { conversationId, deletedAt: null },
      orderBy: { createdAt: 'asc' },
      take: Math.min(Math.max(limit, 1), 200),
      include: {
        sender: {
          select: { id: true, fullName: true, role: true, avatarUrl: true },
        },
        attachments: true,
        reads: true,
      },
    });
    return messages;
  }

  async sendMessage(
    userId: string,
    conversationId: string,
    dto: SendMessageDto,
    file?: Express.Multer.File,
  ) {
    await this.ensureParticipant(conversationId, userId);

    if (dto.clientMsgId) {
      const existing = await this.prisma.chatMessage.findUnique({
        where: {
          conversationId_senderId_clientMsgId: {
            conversationId,
            senderId: userId,
            clientMsgId: dto.clientMsgId,
          },
        },
        include: {
          sender: { select: { id: true, fullName: true, role: true, avatarUrl: true } },
          attachments: true,
          reads: true,
        },
      });
      if (existing) {
        return existing;
      }
    }

    const messageType = file
      ? file.mimetype?.startsWith('image/')
        ? ChatMessageType.IMAGE
        : ChatMessageType.FILE
      : dto.messageType ?? ChatMessageType.TEXT;

    const storedAttachment = file
      ? await this.storage.saveFile('chat-attachments', file)
      : null;

    const created = await this.prisma.$transaction(async (tx) => {
      const msg = await tx.chatMessage.create({
        data: {
          conversationId,
          senderId: userId,
          clientMsgId: dto.clientMsgId ?? null,
          body: dto.body.trim(),
          messageType,
          ...(storedAttachment
            ? {
                attachments: {
                  create: {
                    storageKey: storedAttachment.storageKey,
                    fileName: storedAttachment.fileName,
                    mimeType: storedAttachment.mimeType,
                    sizeBytes: storedAttachment.sizeBytes,
                    url: storedAttachment.url,
                  },
                },
              }
            : {}),
        },
        include: {
          sender: { select: { id: true, fullName: true, role: true, avatarUrl: true } },
          attachments: true,
          reads: true,
        },
      });

      await tx.chatConversation.update({
        where: { id: conversationId },
        data: { lastMessageAt: msg.createdAt },
      });

      await tx.chatMessageRead.upsert({
        where: { messageId_userId: { messageId: msg.id, userId } },
        update: { readAt: msg.createdAt },
        create: { messageId: msg.id, userId, readAt: msg.createdAt },
      });

      return msg;
    });

    this.broadcast(conversationId, 'message_new', created);

    const others = await this.prisma.chatParticipant.findMany({
      where: { conversationId, userId: { not: userId } },
      include: { user: { select: { id: true, isOnline: true } } },
    });

    for (const p of others) {
      await this.notifications.notifyUser({
        userId: p.userId,
        type: NotificationType.CHAT_MESSAGE,
        title: `Message from ${created.sender.fullName}`,
        body: created.body.slice(0, 120),
        data: { conversationId, messageId: created.id },
      });
    }

    return created;
  }

  async markConversationRead(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const now = new Date();

    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { lastReadAt: now },
    });

    const unreadMessages = await this.prisma.chatMessage.findMany({
      where: {
        conversationId,
        senderId: { not: userId },
        reads: { none: { userId } },
      },
      select: { id: true },
    });

    if (unreadMessages.length > 0) {
      await this.prisma.chatMessageRead.createMany({
        data: unreadMessages.map((m) => ({
          messageId: m.id,
          userId,
          readAt: now,
        })),
        skipDuplicates: true,
      });
    }

    this.broadcast(conversationId, 'message_read', {
      conversationId,
      userId,
      readAt: now.toISOString(),
    });

    return { ok: true, readCount: unreadMessages.length };
  }
}
