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
  MuteConversationDto,
  SendMessageDto,
} from './chat.dto';
import { BUILT_IN_STICKERS, STICKER_MAP } from './stickers-data';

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

function isEffectivelyMuted(
  participant:
    | { isMuted?: boolean | null; mutedUntil?: Date | null }
    | null
    | undefined,
  now = new Date(),
): boolean {
  if (!participant?.isMuted) return false;
  if (!participant.mutedUntil) return true;
  return participant.mutedUntil.getTime() > now.getTime();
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

  async assertCanCallConversation(conversationId: string, userId: string) {
    await this.ensureParticipant(conversationId, userId);
    const conv = await this.prisma.chatConversation.findUnique({
      where: { id: conversationId },
      include: { participants: { select: { userId: true } } },
    });
    if (!conv) {
      throw new NotFoundException('Conversation not found');
    }
    if (conv.type === ChatConversationType.DIRECT) {
      const peer = conv.participants.find((p) => p.userId !== userId);
      if (peer) {
        await this.assertNotBlockedPair(userId, peer.userId);
      }
    }
    return conv;
  }

  getCallIceConfig() {
    const rawStun = (process.env.WEBRTC_STUN_URLS || 'stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    const iceServers: Array<{ urls: string | string[]; username?: string; credential?: string }> =
      rawStun.length > 0 ? [{ urls: rawStun }] : [];
    const turnUrl = (process.env.WEBRTC_TURN_URL || '').trim();
    const turnUser = (process.env.WEBRTC_TURN_USERNAME || '').trim();
    const turnCred = (process.env.WEBRTC_TURN_CREDENTIAL || '').trim();
    const hasTurnServer = Boolean(turnUrl && turnUser && turnCred);
    if (hasTurnServer) {
      iceServers.push({
        urls: turnUrl.split(',').map((s) => s.trim()).filter(Boolean),
        username: turnUser,
        credential: turnCred,
      });
    }
    return {
      iceServers,
      hasTurnServer,
    };
  }

  async listStickerPacks(baseUrl = 'https://go-scrap.onrender.com') {
    const existingCount = await this.prisma.chatStickerPack.count();
    if (existingCount === 0) {
      const packsBySlug = new Map<string, { slug: string; title: string; stickers: typeof BUILT_IN_STICKERS }>();
      for (const s of BUILT_IN_STICKERS) {
        const entry = packsBySlug.get(s.packSlug) || { slug: s.packSlug, title: s.packTitle, stickers: [] };
        entry.stickers.push(s);
        packsBySlug.set(s.packSlug, entry);
      }
      let pOrder = 0;
      for (const packDef of packsBySlug.values()) {
        const pack = await this.prisma.chatStickerPack.upsert({
          where: { slug: packDef.slug },
          update: { title: packDef.title, sortOrder: pOrder },
          create: { slug: packDef.slug, title: packDef.title, sortOrder: pOrder },
        });
        pOrder++;
        for (let i = 0; i < packDef.stickers.length; i++) {
          const st = packDef.stickers[i];
          await this.prisma.chatSticker.upsert({
            where: { code: st.code },
            update: { label: st.label, sortOrder: i },
            create: {
              packId: pack.id,
              code: st.code,
              label: st.label,
              mimeType: 'image/png',
              sortOrder: i,
            },
          });
        }
      }
    }

    const packs = await this.prisma.chatStickerPack.findMany({
      where: { isActive: true },
      orderBy: { sortOrder: 'asc' },
      include: {
        stickers: {
          orderBy: { sortOrder: 'asc' },
        },
      },
    });
    const cleanBase = baseUrl.replace(/\/+$/, '');
    return {
      packs: packs.map((p) => ({
        id: p.id,
        slug: p.slug,
        title: p.title,
        stickers: p.stickers.map((s) => ({
          id: s.id,
          code: s.code,
          label: s.label,
          mimeType: s.mimeType,
          url: `${cleanBase}/api/v1/chat/stickers/asset/${s.code}.png`,
        })),
      })),
    };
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
    const selfParticipant = (conv.participants ?? []).find(
      (p: any) => p.userId === viewerId,
    );
    const lastMessage = conv.messages?.[0] ?? conv.lastMessage ?? null;
    const isMuted = isEffectivelyMuted(selfParticipant);
    return {
      ...conv,
      participants,
      lastMessage,
      messages: undefined,
      unreadCount: conv.unreadCount ?? 0,
      isMuted,
      mutedUntil: selfParticipant?.mutedUntil ?? null,
      lastDismissedAt: selfParticipant?.lastDismissedAt ?? null,
      isPinned: Boolean(selfParticipant?.isPinned),
      pinnedAt: selfParticipant?.pinnedAt ?? null,
      isArchived: Boolean(selfParticipant?.isArchived),
      isFavourite: Boolean(selfParticipant?.isFavourite),
      mediaVisibility: selfParticipant?.mediaVisibility ?? 'DEFAULT',
      wallpaperKey: selfParticipant?.wallpaperKey ?? 'DEFAULT',
      messageTone: selfParticipant?.messageTone ?? null,
      messageVibrate: selfParticipant?.messageVibrate ?? true,
      callTone: selfParticipant?.callTone ?? null,
      callVibrate: selfParticipant?.callVibrate ?? true,
      viewerId,
    };
  }

  private async computeUnreadSummaryForUser(userId: string) {
    const memberships = await this.prisma.chatParticipant.findMany({
      where: { userId },
      include: {
        conversation: {
          include: {
            participants: {
              include: { user: { select: PUBLIC_CHAT_USER_SELECT } },
            },
            messages: {
              where: { deletedAt: null },
              orderBy: { createdAt: 'desc' },
              take: 1,
              include: {
                sender: {
                  select: {
                    id: true,
                    fullName: true,
                    avatarUrl: true,
                  },
                },
              },
            },
          },
        },
      },
    });

    const now = new Date();
    let totalUnreadMessages = 0;
    const unreadConversations: Array<{
      conversationId: string;
      type: ChatConversationType;
      title: string;
      isGroup: boolean;
      unreadCount: number;
      isMuted: boolean;
      mutedUntil: string | null;
      lastMessageBody: string;
      lastMessageType: ChatMessageType | null;
      lastMessageAt: string | null;
      lastSenderId: string | null;
      lastSenderName: string | null;
      lastSenderAvatarUrl: string | null;
      conversationAvatarUrl: string | null;
    }> = [];

    for (const m of memberships) {
      const unreadCount = await this.prisma.chatMessage.count({
        where: {
          conversationId: m.conversationId,
          deletedAt: null,
          senderId: { not: userId },
          ...(m.lastReadAt ? { createdAt: { gt: m.lastReadAt } } : {}),
        },
      });
      if (unreadCount <= 0) continue;

      totalUnreadMessages += unreadCount;
      const conv = m.conversation;
      const peer = conv.participants.find((p) => p.userId !== userId)?.user;
      const isGroup = conv.participants.length > 2;
      const title =
        conv.title && peer && conv.type !== ChatConversationType.DIRECT
          ? `${conv.title} · ${peer.fullName}`
          : peer?.fullName || conv.title || 'GoScrap Support';
      const lastMsg = conv.messages[0] ?? null;

      unreadConversations.push({
        conversationId: conv.id,
        type: conv.type,
        title,
        isGroup,
        unreadCount,
        isMuted: isEffectivelyMuted(m, now),
        mutedUntil: m.mutedUntil ? m.mutedUntil.toISOString() : null,
        lastMessageBody:
          lastMsg?.messageType === ChatMessageType.IMAGE
            ? 'Sent a photo'
            : lastMsg?.messageType === ChatMessageType.FILE
              ? 'Sent an attachment'
              : (lastMsg?.body ?? ''),
        lastMessageType: lastMsg?.messageType ?? null,
        lastMessageAt: lastMsg?.createdAt
          ? lastMsg.createdAt.toISOString()
          : conv.lastMessageAt
            ? conv.lastMessageAt.toISOString()
            : null,
        lastSenderId: lastMsg?.senderId ?? null,
        lastSenderName: lastMsg?.sender?.fullName ?? null,
        lastSenderAvatarUrl: lastMsg?.sender?.avatarUrl ?? null,
        conversationAvatarUrl: peer?.avatarUrl ?? null,
      });
    }

    unreadConversations.sort((a, b) => {
      const ta = a.lastMessageAt ? Date.parse(a.lastMessageAt) : 0;
      const tb = b.lastMessageAt ? Date.parse(b.lastMessageAt) : 0;
      return tb - ta;
    });

    return {
      totalUnreadMessages,
      unreadConversationsCount: unreadConversations.length,
      conversations: unreadConversations,
    };
  }

  getUnreadSummary(userId: string) {
    return this.computeUnreadSummaryForUser(userId);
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
        reactions: true,
        starredBy: {
          where: { userId },
          select: { id: true },
        },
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

    return latestFirst.reverse().map((m: any) => ({
      ...m,
      reactions: Array.isArray(m.reactions) ? m.reactions : [],
      isStarred: Array.isArray(m.starredBy) && m.starredBy.length > 0,
      starredBy: undefined,
    }));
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
          include: {
            user: {
              select: {
                id: true,
                fullName: true,
                isOnline: true,
              },
            },
          },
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

    if (messageType === ChatMessageType.STICKER) {
      const code = (dto.body || '').trim();
      if (!STICKER_MAP.has(code)) {
        throw new BadRequestException(`Unknown sticker code: ${code}`);
      }
    }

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
    const isGroup = conv.participants.length > 2;
    const previewBody =
      created.messageType === ChatMessageType.IMAGE
        ? 'Sent a photo'
        : created.messageType === ChatMessageType.STICKER
          ? 'Sent a sticker'
          : created.messageType === ChatMessageType.FILE
            ? (created.attachments?.[0]?.mimeType?.startsWith('video/')
                ? 'Sent a video'
                : created.attachments?.[0]?.mimeType?.startsWith('audio/')
                  ? 'Sent a voice message'
                  : `Sent ${created.attachments?.[0]?.fileName || 'an attachment'}`)
            : created.body.slice(0, 160);
    const now = new Date();

    for (const p of others) {
      const muted = isEffectivelyMuted(p, now);
      let conversationUnreadCount = 1;
      let totalUnreadMessages = 1;
      let unreadConversationsCount = 1;

      if (!muted) {
        conversationUnreadCount = await this.prisma.chatMessage.count({
          where: {
            conversationId,
            deletedAt: null,
            senderId: { not: p.userId },
            ...(p.lastReadAt ? { createdAt: { gt: p.lastReadAt } } : {}),
          },
        });
        const summary = await this.computeUnreadSummaryForUser(p.userId);
        totalUnreadMessages = summary.totalUnreadMessages;
        unreadConversationsCount = summary.unreadConversationsCount;
      }

      const conversationTitle =
        conv.title && conv.type !== ChatConversationType.DIRECT
          ? isGroup
            ? conv.title
            : `${conv.title} · ${created.sender.fullName}`
          : created.sender.fullName;

      await this.notifications.notifyUser({
        userId: p.userId,
        type: NotificationType.CHAT_MESSAGE,
        title: `${created.sender.fullName}`,
        body: previewBody,
        skipPush: muted,
        data: {
          conversationId,
          conversationType: conv.type,
          conversationTitle,
          messageId: created.id,
          clientMsgId: created.clientMsgId ?? '',
          senderId: userId,
          senderName: created.sender.fullName,
          senderAvatarUrl: created.sender.avatarUrl ?? '',
          senderGoScrapId: created.sender.goScrapId ?? '',
          messageBody: previewBody,
          messageType: created.messageType,
          createdAt: created.createdAt.toISOString(),
          isGroup: isGroup ? 'true' : 'false',
          channelId: isGroup ? 'group_messages' : 'direct_messages',
          conversationUnreadCount: String(Math.max(1, conversationUnreadCount)),
          totalUnreadMessages: String(Math.max(1, totalUnreadMessages)),
          unreadConversationsCount: String(Math.max(1, unreadConversationsCount)),
          isMuted: muted ? 'true' : 'false',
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

    const summary = await this.computeUnreadSummaryForUser(userId);
    const readPayload = {
      conversationId,
      userId,
      readAt: now.toISOString(),
      totalUnreadMessages: summary.totalUnreadMessages,
      unreadConversationsCount: summary.unreadConversationsCount,
    };

    this.broadcastRoom(conversationId, 'message_read', readPayload);
    this.broadcastUser(userId, 'conversation_read', readPayload);

    await this.notifications.sendSilentDataSync(userId, {
      type: 'CONVERSATION_READ',
      conversationId,
      readAt: now.toISOString(),
      totalUnreadMessages: String(summary.totalUnreadMessages),
      unreadConversationsCount: String(summary.unreadConversationsCount),
    });

    return {
      ok: true,
      readCount: unreadMessages.length,
      totalUnreadMessages: summary.totalUnreadMessages,
      unreadConversationsCount: summary.unreadConversationsCount,
    };
  }

  async updateConversationMute(
    userId: string,
    conversationId: string,
    dto: MuteConversationDto,
  ) {
    await this.ensureParticipant(conversationId, userId);

    const parsedUntil = dto.isMuted && dto.mutedUntil
      ? new Date(dto.mutedUntil)
      : null;
    if (parsedUntil && Number.isNaN(parsedUntil.getTime())) {
      throw new BadRequestException('mutedUntil must be a valid ISO-8601 timestamp');
    }

    const updated = await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: {
        isMuted: dto.isMuted,
        mutedUntil: dto.isMuted ? parsedUntil : null,
      },
      select: {
        conversationId: true,
        isMuted: true,
        mutedUntil: true,
      },
    });

    const effectivelyMuted = isEffectivelyMuted(updated);
    const syncPayload = {
      conversationId,
      isMuted: effectivelyMuted,
      mutedUntil: updated.mutedUntil ? updated.mutedUntil.toISOString() : null,
    };

    this.broadcastUser(userId, 'conversation_mute_updated', syncPayload);
    await this.notifications.sendSilentDataSync(userId, {
      type: 'CONVERSATION_MUTED',
      conversationId,
      isMuted: effectivelyMuted ? 'true' : 'false',
      mutedUntil: syncPayload.mutedUntil ?? '',
    });

    return { ok: true, ...syncPayload };
  }

  async recordNotificationDismissed(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const now = new Date();
    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { lastDismissedAt: now },
    });
    return { ok: true, conversationId, dismissedAt: now.toISOString() };
  }

  async updateConversationPin(
    userId: string,
    conversationId: string,
    isPinned: boolean,
  ) {
    await this.ensureParticipant(conversationId, userId);
    const now = new Date();
    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: {
        isPinned,
        pinnedAt: isPinned ? now : null,
      },
    });
    const payload = { conversationId, isPinned, pinnedAt: isPinned ? now.toISOString() : null };
    this.broadcastUser(userId, 'conversation_pin_updated', payload);
    return { ok: true, ...payload };
  }

  async updateConversationArchive(
    userId: string,
    conversationId: string,
    isArchived: boolean,
  ) {
    await this.ensureParticipant(conversationId, userId);
    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { isArchived },
    });
    const payload = { conversationId, isArchived };
    this.broadcastUser(userId, 'conversation_archive_updated', payload);
    return { ok: true, ...payload };
  }

  async editMessage(userId: string, messageId: string, newBody: string) {
    const cleaned = (newBody || '').trim();
    if (!cleaned) {
      throw new BadRequestException('Message text cannot be empty');
    }
    const existing = await this.prisma.chatMessage.findUnique({
      where: { id: messageId },
    });
    if (!existing || existing.deletedAt) {
      throw new NotFoundException('Message not found');
    }
    await this.ensureParticipant(existing.conversationId, userId);
    if (existing.senderId !== userId) {
      throw new ForbiddenException('You can only edit your own messages');
    }
    const updated = await this.prisma.chatMessage.update({
      where: { id: messageId },
      data: { body: cleaned, editedAt: new Date() },
      include: {
        sender: {
          select: { id: true, goScrapId: true, fullName: true, role: true, avatarUrl: true },
        },
        attachments: true,
        reads: true,
        reactions: true,
      },
    });
    this.broadcastRoom(existing.conversationId, 'message_updated', updated);
    return updated;
  }

  async deleteMessage(userId: string, messageId: string) {
    const existing = await this.prisma.chatMessage.findUnique({
      where: { id: messageId },
    });
    if (!existing) {
      throw new NotFoundException('Message not found');
    }
    await this.ensureParticipant(existing.conversationId, userId);
    if (existing.senderId !== userId) {
      throw new ForbiddenException('You can only delete your own messages');
    }
    const now = new Date();
    await this.prisma.chatMessage.update({
      where: { id: messageId },
      data: { deletedAt: now, body: '' },
    });
    const payload = {
      conversationId: existing.conversationId,
      messageId,
      deletedAt: now.toISOString(),
    };
    this.broadcastRoom(existing.conversationId, 'message_deleted', payload);
    return { ok: true, ...payload };
  }

  async toggleReaction(userId: string, messageId: string, rawEmoji: string) {
    const emoji = (rawEmoji || '').trim().slice(0, 16);
    if (!emoji) {
      throw new BadRequestException('Emoji is required');
    }
    const existingMsg = await this.prisma.chatMessage.findUnique({
      where: { id: messageId },
      select: { id: true, conversationId: true, deletedAt: true },
    });
    if (!existingMsg || existingMsg.deletedAt) {
      throw new NotFoundException('Message not found');
    }
    await this.ensureParticipant(existingMsg.conversationId, userId);

    const existingReaction = await this.prisma.chatMessageReaction.findUnique({
      where: {
        messageId_userId_emoji: { messageId, userId, emoji },
      },
    });

    if (existingReaction) {
      await this.prisma.chatMessageReaction.delete({
        where: { id: existingReaction.id },
      });
    } else {
      await this.prisma.chatMessageReaction.create({
        data: { messageId, userId, emoji },
      });
    }

    const reactions = await this.prisma.chatMessageReaction.findMany({
      where: { messageId },
      orderBy: { createdAt: 'asc' },
    });

    const payload = {
      conversationId: existingMsg.conversationId,
      messageId,
      reactions,
    };
    this.broadcastRoom(existingMsg.conversationId, 'message_reaction', payload);
    return { ok: true, ...payload };
  }

  async toggleStar(userId: string, messageId: string) {
    const existingMsg = await this.prisma.chatMessage.findUnique({
      where: { id: messageId },
      select: { id: true, conversationId: true, deletedAt: true },
    });
    if (!existingMsg || existingMsg.deletedAt) {
      throw new NotFoundException('Message not found');
    }
    await this.ensureParticipant(existingMsg.conversationId, userId);

    const existingStar = await this.prisma.chatStarredMessage.findUnique({
      where: { messageId_userId: { messageId, userId } },
    });

    let isStarred = false;
    if (existingStar) {
      await this.prisma.chatStarredMessage.delete({
        where: { id: existingStar.id },
      });
    } else {
      await this.prisma.chatStarredMessage.create({
        data: { messageId, userId },
      });
      isStarred = true;
    }
    return { ok: true, messageId, isStarred };
  }

  async listStarredMessages(userId: string) {
    const stars = await this.prisma.chatStarredMessage.findMany({
      where: { userId },
      orderBy: { createdAt: 'desc' },
      take: 100,
      include: {
        message: {
          include: {
            sender: {
              select: { id: true, goScrapId: true, fullName: true, role: true, avatarUrl: true },
            },
            attachments: true,
          },
        },
      },
    });
    return stars
      .filter((s) => !s.message.deletedAt)
      .map((s) => ({
        ...s.message,
        isStarred: true,
        starredAt: s.createdAt,
      }));
  }

  async searchConversationMessages(
    userId: string,
    conversationId: string,
    query: string,
  ) {
    await this.ensureParticipant(conversationId, userId);
    const cleaned = (query || '').trim();
    if (!cleaned) return [];
    const results = await this.prisma.chatMessage.findMany({
      where: {
        conversationId,
        deletedAt: null,
        body: { contains: cleaned, mode: 'insensitive' },
      },
      orderBy: { createdAt: 'desc' },
      take: 50,
      include: {
        sender: {
          select: { id: true, goScrapId: true, fullName: true, role: true, avatarUrl: true },
        },
        attachments: true,
        reads: true,
        reactions: true,
      },
    });
    return results;
  }

  async forwardMessage(
    userId: string,
    sourceMessageId: string,
    targetConversationId: string,
  ) {
    const source = await this.prisma.chatMessage.findUnique({
      where: { id: sourceMessageId },
      include: { attachments: true },
    });
    if (!source || source.deletedAt) {
      throw new NotFoundException('Message not found');
    }
    // Validate membership in BOTH source and target conversations.
    await this.ensureParticipant(source.conversationId, userId);
    await this.ensureParticipant(targetConversationId, userId);

    const forwardedText = source.body?.trim()
      ? source.body.trim()
      : source.attachments[0]?.fileName || 'Forwarded attachment';

    return this.sendMessage(userId, targetConversationId, {
      body: forwardedText,
      messageType: source.messageType,
    });
  }

  async updateConversationFavourite(
    userId: string,
    conversationId: string,
    isFavourite: boolean,
  ) {
    await this.ensureParticipant(conversationId, userId);
    await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: { isFavourite },
    });
    return { ok: true, conversationId, isFavourite };
  }

  async updateConversationPreferences(
    userId: string,
    conversationId: string,
    dto: {
      mediaVisibility?: 'DEFAULT' | 'YES' | 'NO';
      wallpaperKey?: string;
      messageTone?: string | null;
      messageVibrate?: boolean;
      callTone?: string | null;
      callVibrate?: boolean;
    },
  ) {
    await this.ensureParticipant(conversationId, userId);
    const updated = await this.prisma.chatParticipant.update({
      where: { conversationId_userId: { conversationId, userId } },
      data: {
        ...(dto.mediaVisibility !== undefined ? { mediaVisibility: dto.mediaVisibility } : {}),
        ...(dto.wallpaperKey !== undefined ? { wallpaperKey: dto.wallpaperKey.trim().slice(0, 40) || 'DEFAULT' } : {}),
        ...(dto.messageTone !== undefined ? { messageTone: dto.messageTone?.trim().slice(0, 240) || null } : {}),
        ...(dto.messageVibrate !== undefined ? { messageVibrate: Boolean(dto.messageVibrate) } : {}),
        ...(dto.callTone !== undefined ? { callTone: dto.callTone?.trim().slice(0, 240) || null } : {}),
        ...(dto.callVibrate !== undefined ? { callVibrate: Boolean(dto.callVibrate) } : {}),
      },
      select: {
        conversationId: true,
        isFavourite: true,
        mediaVisibility: true,
        wallpaperKey: true,
        messageTone: true,
        messageVibrate: true,
        callTone: true,
        callVibrate: true,
      },
    });
    return { ok: true, ...updated };
  }

  /**
   * Returns real shared media metadata grouped by category (PHOTOS | VIDEOS | DOCS | LINKS | STICKERS).
   * For LINKS, strictly extracts safe http(s) URLs without performing any server-side URL fetch (SSRF-safe).
   */
  async getConversationMedia(
    userId: string,
    conversationId: string,
    category?: string,
    query?: string,
    baseUrl = 'https://go-scrap.onrender.com',
  ) {
    await this.ensureParticipant(conversationId, userId);
    const normalizedCat = (category || 'PHOTOS').toUpperCase();
    const search = (query || '').trim().toLowerCase();

    if (normalizedCat === 'LINKS') {
      const messages = await this.prisma.chatMessage.findMany({
        where: {
          conversationId,
          deletedAt: null,
          OR: [
            { body: { contains: 'https://', mode: 'insensitive' } },
            { body: { contains: 'http://', mode: 'insensitive' } },
          ],
        },
        orderBy: { createdAt: 'desc' },
        take: 150,
        include: {
          sender: { select: { id: true, fullName: true } },
        },
      });
      const urlRegex = /https?:\/\/[^\s<>"')]+/gi;
      const items: Array<{
        id: string;
        messageId: string;
        url: string;
        domain: string;
        title: string;
        senderId: string;
        senderName: string;
        createdAt: string;
      }> = [];
      for (const m of messages) {
        const matches = m.body.match(urlRegex) || [];
        for (const raw of matches) {
          try {
            const parsed = new URL(raw);
            if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') continue;
            const entry = {
              id: `${m.id}:${raw}`,
              messageId: m.id,
              url: parsed.toString(),
              domain: parsed.hostname.replace(/^www\./, ''),
              title: parsed.hostname.replace(/^www\./, ''),
              senderId: m.senderId,
              senderName: m.sender.fullName,
              createdAt: m.createdAt.toISOString(),
            };
            if (
              !search ||
              entry.url.toLowerCase().includes(search) ||
              entry.domain.toLowerCase().includes(search) ||
              entry.senderName.toLowerCase().includes(search)
            ) {
              items.push(entry);
            }
          } catch {
            // Skip malformed URLs
          }
        }
      }
      return { category: 'LINKS', items };
    }

    if (normalizedCat === 'STICKERS') {
      const stickerMsgs = await this.prisma.chatMessage.findMany({
        where: {
          conversationId,
          deletedAt: null,
          messageType: ChatMessageType.STICKER,
        },
        orderBy: { createdAt: 'desc' },
        take: 150,
        include: {
          sender: { select: { id: true, fullName: true } },
        },
      });
      const cleanBase = baseUrl.replace(/\/+$/, '');
      const items = stickerMsgs
        .map((m) => {
          const code = (m.body || '').trim();
          const def = STICKER_MAP.get(code);
          return {
            id: m.id,
            messageId: m.id,
            fileName: def?.label || code,
            mimeType: 'image/png',
            sizeBytes: def ? Math.floor((def.pngBase64.length * 3) / 4) : 0,
            url: `${cleanBase}/api/v1/chat/stickers/asset/${code}.png`,
            senderId: m.senderId,
            senderName: m.sender.fullName,
            createdAt: m.createdAt.toISOString(),
          };
        })
        .filter(
          (item) =>
            !search ||
            item.fileName.toLowerCase().includes(search) ||
            item.senderName.toLowerCase().includes(search),
        );
      return { category: 'STICKERS', items };
    }

    const attachments = await this.prisma.chatAttachment.findMany({
      where: {
        message: { conversationId, deletedAt: null },
        ...(normalizedCat === 'PHOTOS'
          ? { mimeType: { startsWith: 'image/' } }
          : normalizedCat === 'VIDEOS'
            ? { mimeType: { startsWith: 'video/' } }
            : {
                NOT: [
                  { mimeType: { startsWith: 'image/' } },
                  { mimeType: { startsWith: 'video/' } },
                ],
              }),
      },
      orderBy: { createdAt: 'desc' },
      take: 200,
      include: {
        message: {
          select: {
            id: true,
            body: true,
            senderId: true,
            createdAt: true,
            sender: { select: { id: true, fullName: true } },
          },
        },
      },
    });

    const items = attachments
      .map((a) => ({
        id: a.id,
        messageId: a.messageId,
        fileName: a.fileName,
        mimeType: a.mimeType,
        sizeBytes: a.sizeBytes,
        url: a.url,
        senderId: a.message.senderId,
        senderName: a.message.sender.fullName,
        createdAt: a.message.createdAt.toISOString(),
      }))
      .filter(
        (item) =>
          !search ||
          item.fileName.toLowerCase().includes(search) ||
          item.senderName.toLowerCase().includes(search),
      );

    return { category: normalizedCat, items };
  }

  async getConversationStorage(userId: string, conversationId: string) {
    await this.ensureParticipant(conversationId, userId);
    const attachments = await this.prisma.chatAttachment.findMany({
      where: { message: { conversationId, deletedAt: null } },
      orderBy: { sizeBytes: 'desc' },
      include: {
        message: {
          select: {
            id: true,
            senderId: true,
            createdAt: true,
            sender: { select: { fullName: true } },
          },
        },
      },
    });
    const totalBytes = attachments.reduce((sum, a) => sum + (a.sizeBytes || 0), 0);
    return {
      conversationId,
      totalBytes,
      itemCount: attachments.length,
      items: attachments.map((a) => ({
        id: a.id,
        messageId: a.messageId,
        fileName: a.fileName,
        mimeType: a.mimeType,
        sizeBytes: a.sizeBytes,
        url: a.url,
        senderId: a.message.senderId,
        senderName: a.message.sender.fullName,
        createdAt: a.message.createdAt.toISOString(),
      })),
    };
  }

  async listCustomFilters(userId: string) {
    const rows = await this.prisma.chatCustomFilter.findMany({
      where: { userId },
      orderBy: { createdAt: 'asc' },
    });
    return rows.map((r) => ({
      id: r.id,
      name: r.name,
      conversationIds: Array.isArray(r.conversationIdsJson)
        ? (r.conversationIdsJson as string[])
        : [],
      createdAt: r.createdAt.toISOString(),
    }));
  }

  async createCustomFilter(
    userId: string,
    name: string,
    conversationIds: string[],
  ) {
    const cleanedName = (name || '').trim().slice(0, 32);
    if (!cleanedName) {
      throw new BadRequestException('Filter name is required');
    }
    const memberships = await this.prisma.chatParticipant.findMany({
      where: { userId, conversationId: { in: conversationIds } },
      select: { conversationId: true },
    });
    const allowedIds = memberships.map((m) => m.conversationId);
    const created = await this.prisma.chatCustomFilter.create({
      data: {
        userId,
        name: cleanedName,
        conversationIdsJson: allowedIds,
      },
    });
    return {
      id: created.id,
      name: created.name,
      conversationIds: allowedIds,
      createdAt: created.createdAt.toISOString(),
    };
  }

  async deleteCustomFilter(userId: string, filterId: string) {
    await this.prisma.chatCustomFilter.deleteMany({
      where: { id: filterId, userId },
    });
    return { ok: true };
  }
}
