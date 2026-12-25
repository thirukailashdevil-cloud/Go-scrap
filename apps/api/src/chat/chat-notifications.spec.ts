import { ForbiddenException } from '@nestjs/common';
import { ChatConversationType, ChatMessageType } from '@prisma/client';
import { ChatService } from './chat.service';

describe('ChatService (Mute, Dismiss, Unread Summary & Sync)', () => {
  it('toggles conversation mute and broadcasts sync without affecting non-participants', async () => {
    const notifications = {
      notifyUser: jest.fn(),
      sendSilentDataSync: jest.fn().mockResolvedValue(undefined),
    };
    const prisma: any = {
      chatParticipant: {
        findUnique: jest.fn().mockResolvedValue({
          conversationId: 'conv-1',
          userId: 'user-1',
        }),
        update: jest.fn().mockResolvedValue({
          conversationId: 'conv-1',
          isMuted: true,
          mutedUntil: null,
        }),
      },
    };
    const service = new ChatService(prisma, notifications as any, {} as any);
    const userEvents: Array<{ userId: string; event: string; payload: any }> = [];
    service.registerUserBroadcaster((userId, event, payload) => {
      userEvents.push({ userId, event, payload });
    });

    const res = await service.updateConversationMute('user-1', 'conv-1', {
      isMuted: true,
    });
    expect(res.ok).toBe(true);
    expect(res.isMuted).toBe(true);
    expect(userEvents).toHaveLength(1);
    expect(userEvents[0].event).toBe('conversation_mute_updated');
    expect(notifications.sendSilentDataSync).toHaveBeenCalledWith('user-1', {
      type: 'CONVERSATION_MUTED',
      conversationId: 'conv-1',
      isMuted: 'true',
      mutedUntil: '',
    });

    prisma.chatParticipant.findUnique.mockResolvedValueOnce(null);
    await expect(
      service.updateConversationMute('outsider', 'conv-1', { isMuted: false }),
    ).rejects.toThrow(ForbiddenException);
  });

  it('records dismissal without updating lastReadAt or ChatMessageRead', async () => {
    const prisma: any = {
      chatParticipant: {
        findUnique: jest.fn().mockResolvedValue({
          conversationId: 'conv-1',
          userId: 'user-1',
        }),
        update: jest.fn().mockResolvedValue({}),
      },
      chatMessageRead: {
        createMany: jest.fn(),
      },
    };
    const service = new ChatService(prisma, {} as any, {} as any);
    const res = await service.recordNotificationDismissed('user-1', 'conv-1');

    expect(res.ok).toBe(true);
    expect(prisma.chatParticipant.update).toHaveBeenCalledWith(
      expect.objectContaining({
        data: { lastDismissedAt: expect.any(Date) },
      }),
    );
    expect(prisma.chatMessageRead.createMany).not.toHaveBeenCalled();
  });

  it('computes authoritative unread message and conversation totals', async () => {
    const now = new Date('2026-12-25T10:00:00.000Z');
    const prisma: any = {
      chatParticipant: {
        findMany: jest.fn().mockResolvedValue([
          {
            conversationId: 'conv-1',
            userId: 'me',
            lastReadAt: null,
            isMuted: false,
            mutedUntil: null,
            conversation: {
              id: 'conv-1',
              type: ChatConversationType.DIRECT,
              title: null,
              lastMessageAt: now,
              participants: [
                { userId: 'me', user: { id: 'me', fullName: 'Me', avatarUrl: null, showOnlineStatus: true, showLastSeen: true, isOnline: true, lastSeenAt: now } },
                { userId: 'peer-1', user: { id: 'peer-1', fullName: 'Alice', avatarUrl: 'https://cdn/alice.png', showOnlineStatus: true, showLastSeen: true, isOnline: true, lastSeenAt: now } },
              ],
              messages: [
                {
                  id: 'm1',
                  body: 'Hello!',
                  messageType: ChatMessageType.TEXT,
                  createdAt: now,
                  senderId: 'peer-1',
                  sender: { id: 'peer-1', fullName: 'Alice', avatarUrl: 'https://cdn/alice.png' },
                },
              ],
            },
          },
          {
            conversationId: 'conv-2',
            userId: 'me',
            lastReadAt: now,
            isMuted: true,
            mutedUntil: null,
            conversation: {
              id: 'conv-2',
              type: ChatConversationType.DIRECT,
              title: null,
              lastMessageAt: now,
              participants: [],
              messages: [],
            },
          },
        ]),
      },
      chatMessage: {
        count: jest
          .fn()
          .mockResolvedValueOnce(3)
          .mockResolvedValueOnce(0),
      },
    };
    const service = new ChatService(prisma, {} as any, {} as any);
    const summary = await service.getUnreadSummary('me');

    expect(summary.totalUnreadMessages).toBe(3);
    expect(summary.unreadConversationsCount).toBe(1);
    expect(summary.conversations[0].title).toBe('Alice');
    expect(summary.conversations[0].unreadCount).toBe(3);
  });

  it('aggregates 5 + 3 + 7 = 15 unread messages across 3 conversations including same sender in separate conversations', async () => {
    const now = new Date('2026-12-25T10:00:00.000Z');
    const makeConv = (id: string, type: ChatConversationType, title: string | null, peerName: string) => ({
      conversationId: id,
      userId: 'me',
      lastReadAt: null,
      isMuted: false,
      mutedUntil: null,
      conversation: {
        id,
        type,
        title,
        lastMessageAt: now,
        participants: [
          { userId: 'me', user: { id: 'me', fullName: 'Me', avatarUrl: null, showOnlineStatus: true, showLastSeen: true, isOnline: true, lastSeenAt: now } },
          { userId: 'peer-a', user: { id: 'peer-a', fullName: peerName, avatarUrl: null, showOnlineStatus: true, showLastSeen: true, isOnline: true, lastSeenAt: now } },
        ],
        messages: [
          {
            id: `msg-${id}`,
            body: `Latest from ${id}`,
            messageType: ChatMessageType.TEXT,
            createdAt: now,
            senderId: 'peer-a',
            sender: { id: 'peer-a', fullName: peerName, avatarUrl: null },
          },
        ],
      },
    });

    const prisma: any = {
      chatParticipant: {
        findMany: jest.fn().mockResolvedValue([
          makeConv('conv-direct-a', ChatConversationType.DIRECT, null, 'Thirukailash RN'),
          makeConv('conv-pickup-a', ChatConversationType.PICKUP_CHAT, 'Pickup GS-100', 'Thirukailash RN'),
          makeConv('conv-direct-b', ChatConversationType.DIRECT, null, 'Kumar'),
        ]),
      },
      chatMessage: {
        count: jest
          .fn()
          .mockResolvedValueOnce(5)
          .mockResolvedValueOnce(3)
          .mockResolvedValueOnce(7),
      },
    };

    const service = new ChatService(prisma, {} as any, {} as any);
    const summary = await service.getUnreadSummary('me');

    expect(summary.totalUnreadMessages).toBe(15);
    expect(summary.unreadConversationsCount).toBe(3);
    expect(summary.conversations.map((c) => c.conversationId)).toEqual([
      'conv-direct-a',
      'conv-pickup-a',
      'conv-direct-b',
    ]);
    expect(summary.conversations.map((c) => c.unreadCount)).toEqual([5, 3, 7]);
  });

  it('enforces author-only edit/delete and dual-membership forwarding inside Chat', async () => {
    const prisma: any = {
      chatParticipant: {
        findUnique: jest.fn().mockResolvedValue({ conversationId: 'conv-1', userId: 'user-1' }),
      },
      chatMessage: {
        findUnique: jest.fn().mockResolvedValue({
          id: 'm-1',
          conversationId: 'conv-1',
          senderId: 'other-user',
          body: 'hi',
          deletedAt: null,
          attachments: [],
        }),
        update: jest.fn(),
      },
    };
    const service = new ChatService(prisma, {} as any, {} as any);

    await expect(service.editMessage('user-1', 'm-1', 'tampered')).rejects.toThrow(
      ForbiddenException,
    );
    await expect(service.deleteMessage('user-1', 'm-1')).rejects.toThrow(
      ForbiddenException,
    );

    // Forwarding requires membership in target conversation too
    prisma.chatParticipant.findUnique
      .mockResolvedValueOnce({ conversationId: 'conv-1', userId: 'user-1' })
      .mockResolvedValueOnce(null);
    await expect(
      service.forwardMessage('user-1', 'm-1', 'conv-outsider'),
    ).rejects.toThrow(ForbiddenException);
  });

  it('toggles message reactions and starred messages safely per user', async () => {
    const prisma: any = {
      chatParticipant: {
        findUnique: jest.fn().mockResolvedValue({ conversationId: 'conv-1', userId: 'user-1' }),
      },
      chatMessage: {
        findUnique: jest.fn().mockResolvedValue({ id: 'm-1', conversationId: 'conv-1', deletedAt: null }),
      },
      chatMessageReaction: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({ id: 'r-1' }),
        delete: jest.fn(),
        findMany: jest.fn().mockResolvedValue([{ id: 'r-1', messageId: 'm-1', userId: 'user-1', emoji: '👍' }]),
      },
      chatStarredMessage: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({ id: 's-1' }),
        delete: jest.fn(),
      },
    };
    const service = new ChatService(prisma, {} as any, {} as any);

    const reacted = await service.toggleReaction('user-1', 'm-1', '👍');
    expect(reacted.ok).toBe(true);
    expect(reacted.reactions).toHaveLength(1);

    const starred = await service.toggleStar('user-1', 'm-1');
    expect(starred.ok).toBe(true);
    expect(starred.isStarred).toBe(true);
  });
});
