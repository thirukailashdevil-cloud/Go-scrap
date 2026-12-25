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
});
