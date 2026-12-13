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
import { normalizeGoScrapId } from '../users/users.service';
import {
  CreateConversationDto,
  CreateDirectConversationDto,
  SendMessageDto,
} from './chat.dto';

const PUBLIC_CHAT_USER_SELECT = {
  id: true,
  goScrapId: true,
  fullName: true,
  role: true,
  avatarUrl: true,
  isOnline: true,
  lastSeenAt: true,
  showOnlineStatus: true,
  showLastSeen: true,
} as const;

function maskParticipantUser(u: {
  id: string;
  goScrapId: string;
  fullName: string;
  role: UserRole;
  avatarUrl: string | null;
  isOnline: boolean;
  lastSeenAt: Date | null;
  showOnlineStatus: boolean;
  showLastSeen: boolean;
}) {
  return {
    id: u.id,
    goScrapId: u.goScrapId,
    fullName: u.fullName,
    role: u.role,
    avatarUrl: u.avatarUrl,
    isOnline: u.showOnlineStatus ? u.isOnline : false,
    lastSeenAt: u.showLastSeen ? u.lastSeenAt : null,
  };
}

@Injectable()
export class ChatService {
  private readonly roomBroadcasters = new Set<
    (conversationId: string, event: string, payload: unknown) => void
  >();
  private readonly userBroadcasters = new Set<
    (userId: string, event: string, payload: unknown) => void
  >();

  constructor(
    private readonly prisma: PrismaService,
    private readonly notifications: NotificationsService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
  ) {}

  registerBroadcaster(
    fn: (conversationId: string, event: string, payload: unknown) => void,
  ) {
    this.roomBroadcasters.add(fn);
    return () => this.roomBroadcasters.delete(fn);
  }

  registerUserBroadcaster(
    fn: (userId: string, event: string, payload: unknown) => void,
  ) {
    this.userBroadcasters.add(fn);
    return () => this.userBroadcasters.delete(fn);
  }

  private broadcastRoom(conversationId: string, event: string, payload: unknown) {
    for (const fn of this.roomBroadcasters) {
      fn(conversationId, event, payload);
    }
  }

  private broadcastUser(userId: string, event: string, payload: unknown) {
    for (const fn of this.userBroadcasters) {
      fn(userId, event, payload);
    }
  }

  emitToUser(userId: string, event: string, payload: unknown) {
    this.broadcastUser(userId, event, payload);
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

  private async assertNotBlockedPair(userA: string, userB: string) {
    const block = await this.prisma.blockedUser.findFirst({
      where: {
        OR: [
          { blockerId: userA, blockedId: userB },
          { blockerId: userB, blockedId: userA },
        ],
      },
    });
    if (block) {
      throw new ForbiddenException(
        'Cannot exchange messages because one account has blocked the other.',
      );
    }
  }

  private formatConversation(conv: any, viewerId: string) {
    const participants = (conv.participants ?? []).map((p: any) => ({
      ...p,
      user: p.user ? maskParticipantUser(p.user) : null,
    }));
    const lastMessage = conv.messages?.[0] ?? conv.lastMessage ?? null;
    return {
      ...conv,
      participants,
      lastMessage,
      messages: undefined,
      unreadCount: conv.unreadCount ?? 0,
      viewerId,
    };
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

  async createOrGetDirectConversation(
    userId: string,
    dto: CreateDirectConversationDto,
  ) {
    let targetUser: { id: string; fullName: string; isActive: boolean } | null =
      null;

    if (dto.goScrapId) {
      const normalized = normalizeGoScrapId(dto.goScrapId);
      targetUser = await this.prisma.user.findFirst({
        where: { goScrapId: normalized, isActive: true },
        select: { id: true, fullName: true, isActive: true },
      });
      if (!targetUser) {
        throw new NotFoundException(
          `No active customer found with GoScrap ID ${normalized}`,
        );
      }
    } else if (dto.recipientUserId) {
      targetUser = await this.prisma.user.findFirst({
        where: { id: dto.recipientUserId, isActive: true },
        select: { id: true, fullName: true, isActive: true },
      });
      if (!targetUser) {
        throw new NotFoundException('Recipient customer not found');
      }
    } else {
      throw new BadRequestException(
        'Either goScrapId or recipientUserId is required',
      );
    }

    if (targetUser.id === userId) {
      throw new BadRequestException('Cannot message yourself');
    }

    await this.assertNotBlockedPair(userId, targetUser.id);

    const candidates = await this.prisma.chatConversation.findMany({
      where: {
        type: ChatConversationType.DIRECT,
        pickupId: null,
        participants: { some: { userId } },
      },
      include: {
        participants: {
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
        messages: {
          where: { deletedAt: null },
          orderBy: { createdAt: 'desc' },
          take: 1,
          include: { attachments: true },
        },
      },
    });

    const existing = candidates.find(
      (c) =>
        c.participants.length === 2 &&
        c.participants.some((p) => p.userId === targetUser!.id),
    );
    if (existing) {
      return this.formatConversation(existing, userId);
    }

    const created = await this.prisma.chatConversation.create({
      data: {
        type: ChatConversationType.DIRECT,
        title: null,
        participants: {
          create: [
            { userId, roleInChat: 'CUSTOMER' },
            { userId: targetUser.id, roleInChat: 'CUSTOMER' },
          ],
        },
      },
      include: {
        participants: {
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
      },
    });

    const formatted = this.formatConversation(created, userId);
    this.broadcastUser(targetUser.id, 'conversation_updated', formatted);
    return formatted;
  }

  async createOrGetConversation(userId: string, dto: CreateConversationDto) {
    if (dto.goScrapId || dto.type === ChatConversationType.DIRECT) {
      return this.createOrGetDirectConversation(userId, {
        goScrapId: dto.goScrapId,
        recipientUserId: dto.recipientUserId,
      });
    }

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
            include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
          },
        },
      });
      if (existing) return this.formatConversation(existing, userId);

      const participantIds = new Set<string>([pickup.customerId, userId]);
      if (pickup.assignedAgentId) participantIds.add(pickup.assignedAgentId);

      const created = await this.prisma.chatConversation.create({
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
            include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
          },
        },
      });
      return this.formatConversation(created, userId);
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
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
      },
    });
    const existing = candidates.find(
      (c) =>
        c.participants.length === 2 &&
        c.participants.some((p) => p.userId === targetUserId),
    );
    if (existing) return this.formatConversation(existing, userId);

    const created = await this.prisma.chatConversation.create({
      data: {
        type: convType,
        title:
          dto.title ??
          (convType === ChatConversationType.SUPPORT_CHAT
            ? 'GoScrap Support'
            : 'Direct Chat'),
        participants: {
          create: [
            { userId, roleInChat: 'MEMBER' },
            { userId: targetUserId, roleInChat: 'MEMBER' },
          ],
        },
      },
      include: {
        participants: {
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
      },
    });
    return this.formatConversation(created, userId);
  }

  async getConversation(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const conv = await this.prisma.chatConversation.findUniqueOrThrow({
      where: { id: conversationId },
      include: {
        pickup: { select: { id: true, pickupCode: true, status: true } },
        participants: {
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
        messages: {
          where: { deletedAt: null },
          orderBy: { createdAt: 'desc' },
          take: 1,
          include: { attachments: true },
        },
      },
    });

    const selfParticipant = conv.participants.find((p) => p.userId === userId);
    const unreadCount = await this.prisma.chatMessage.count({
      where: {
        conversationId: conv.id,
        deletedAt: null,
        senderId: { not: userId },
        ...(selfParticipant?.lastReadAt
          ? { createdAt: { gt: selfParticipant.lastReadAt } }
          : {}),
      },
    });

    const peerIds = conv.participants
      .map((p) => p.userId)
      .filter((id) => id !== userId);
    const blockExists = peerIds.length
      ? Boolean(
          await this.prisma.blockedUser.findFirst({
            where: {
              OR: [
                { blockerId: userId, blockedId: { in: peerIds } },
                { blockerId: { in: peerIds }, blockedId: userId },
              ],
            },
          }),
        )
      : false;

    return {
      ...this.formatConversation(conv, userId),
      unreadCount,
      isBlocked: blockExists,
    };
  }

  async listConversations(userId: string) {
    const conversations = await this.prisma.chatConversation.findMany({
      where: { participants: { some: { userId } } },
      orderBy: [{ lastMessageAt: 'desc' }, { updatedAt: 'desc' }],
      include: {
        pickup: { select: { id: true, pickupCode: true, status: true } },
        participants: {
          include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
        },
        messages: {
          where: { deletedAt: null },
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
            deletedAt: null,
            senderId: { not: userId },
            ...(selfParticipant?.lastReadAt
              ? { createdAt: { gt: selfParticipant.lastReadAt } }
              : {}),
          },
        });
        return {
          ...this.formatConversation(conv, userId),
          unreadCount,
        };
      }),
    );
  }

  async getMessages(
    userId: string,
    conversationId: string,
    limit = 50,
    before?: string,
  ) {
    await this.ensureParticipant(conversationId, userId);

    const beforeDate = before ? new Date(before) : null;
    const validBefore =
      beforeDate && !Number.isNaN(beforeDate.getTime()) ? beforeDate : undefined;

    const latestFirst = await this.prisma.chatMessage.findMany({
      where: {
        conversationId,
        deletedAt: null,
        ...(validBefore ? { createdAt: { lt: validBefore } } : {}),
      },
      orderBy: { createdAt: 'desc' },
      take: Math.min(Math.max(limit, 1), 200),
      include: {
        sender: {
          select: {
            id: true,
            goScrapId: true,
            fullName: true,
            role: true,
            avatarUrl: true,
          },
        },
        replyTo: {
          select: {
            id: true,
            body: true,
            messageType: true,
            sender: { select: { id: true, fullName: true } },
          },
        },
        attachments: true,
        reads: true,
      },
    });

    // Mark fetched messages from other users as delivered if not yet stamped
    const undeliveredIds = latestFirst
      .filter((m) => m.senderId !== userId && !m.deliveredAt)
      .map((m) => m.id);
    if (undeliveredIds.length > 0) {
      const now = new Date();
      await this.prisma.chatMessage.updateMany({
        where: { id: { in: undeliveredIds }, deliveredAt: null },
        data: { deliveredAt: now },
      });
      this.broadcastRoom(conversationId, 'message_delivered', {
        conversationId,
        userId,
        deliveredAt: now.toISOString(),
      });
    }

    return latestFirst.reverse();
  }

  async sendMessage(
    userId: string,
    conversationId: string,
    dto: SendMessageDto,
    file?: Express.Multer.File,
  ) {
    await this.ensureParticipant(conversationId, userId);

    const conv = await this.prisma.chatConversation.findUniqueOrThrow({
      where: { id: conversationId },
      include: {
        participants: {
          include: { user: { select: { id: true, isOnline: true } } },
        },
      },
    });

    if (conv.type === ChatConversationType.DIRECT) {
      const peer = conv.participants.find((p) => p.userId !== userId);
      if (peer) {
        await this.assertNotBlockedPair(userId, peer.userId);
      }
    }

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
          sender: {
            select: {
              id: true,
              goScrapId: true,
              fullName: true,
              role: true,
              avatarUrl: true,
            },
          },
          replyTo: {
            select: {
              id: true,
              body: true,
              messageType: true,
              sender: { select: { id: true, fullName: true } },
            },
          },
          attachments: true,
          reads: true,
        },
      });
      if (existing) {
        return existing;
      }
    }

    if (dto.replyToId) {
      const parent = await this.prisma.chatMessage.findFirst({
        where: { id: dto.replyToId, conversationId },
        select: { id: true },
      });
      if (!parent) {
        throw new BadRequestException('Replied message not found in conversation');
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

    const anyPeerOnline = conv.participants.some(
      (p) => p.userId !== userId && p.user?.isOnline,
    );

    const created = await this.prisma.$transaction(async (tx) => {
      const msg = await tx.chatMessage.create({
        data: {
          conversationId,
          senderId: userId,
          clientMsgId: dto.clientMsgId ?? null,
          replyToId: dto.replyToId ?? null,
          body: dto.body.trim(),
          messageType,
          deliveredAt: anyPeerOnline ? new Date() : null,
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
          sender: {
            select: {
              id: true,
              goScrapId: true,
              fullName: true,
              role: true,
              avatarUrl: true,
            },
          },
          replyTo: {
            select: {
              id: true,
              body: true,
              messageType: true,
              sender: { select: { id: true, fullName: true } },
            },
          },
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

    this.broadcastRoom(conversationId, 'message_new', created);
    for (const p of conv.participants) {
      this.broadcastUser(p.userId, 'message_new', created);
    }

    const others = conv.participants.filter((p) => p.userId !== userId);
    for (const p of others) {
      await this.notifications.notifyUser({
        userId: p.userId,
        type: NotificationType.CHAT_MESSAGE,
        title: `${created.sender.fullName}`,
        body:
          created.messageType === ChatMessageType.IMAGE
            ? 'Sent a photo'
            : created.body.slice(0, 120),
        data: {
          conversationId,
          messageId: created.id,
          senderId: userId,
          senderGoScrapId: created.sender.goScrapId ?? '',
        },
      });
    }

    return created;
  }

  async markConversationDelivered(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const now = new Date();
    const res = await this.prisma.chatMessage.updateMany({
      where: {
        conversationId,
        senderId: { not: userId },
        deliveredAt: null,
      },
      data: { deliveredAt: now },
    });
    if (res.count > 0) {
      this.broadcastRoom(conversationId, 'message_delivered', {
        conversationId,
        userId,
        deliveredAt: now.toISOString(),
      });
    }
    return { ok: true, deliveredCount: res.count };
  }

  async markConversationRead(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const now = new Date();

    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { lastReadAt: now },
    });

    await this.prisma.chatMessage.updateMany({
      where: {
        conversationId,
        senderId: { not: userId },
        deliveredAt: null,
      },
      data: { deliveredAt: now },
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

    this.broadcastRoom(conversationId, 'message_read', {
      conversationId,
      userId,
      readAt: now.toISOString(),
    });

    return { ok: true, readCount: unreadMessages.length };
  }
}
