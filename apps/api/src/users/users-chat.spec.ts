import { BadRequestException, ForbiddenException } from '@nestjs/common';
import { ChatConversationType, UserRole } from '@prisma/client';
import { ChatService } from '../chat/chat.service';
import { UsersService, normalizeGoScrapId } from './users.service';

describe('UsersService & ChatService (Discovery, Privacy, Direct Chat, Blocking)', () => {
  it('validates and normalizes GoScrap IDs and never leaks private fields on search', async () => {
    expect(normalizeGoScrapId(' gs-100002 ')).toBe('GS-100002');
    expect(() => normalizeGoScrapId('bad-id')).toThrow(BadRequestException);

    const prisma: any = {
      user: {
        findFirst: jest.fn().mockResolvedValue({
          id: 'user-b',
          goScrapId: 'GS-100002',
          fullName: 'Customer B',
          avatarUrl: null,
          isOnline: true,
          lastSeenAt: new Date(),
          showOnlineStatus: true,
          showLastSeen: false,
        }),
      },
      blockedUser: {
        findMany: jest.fn().mockResolvedValue([]),
      },
    };

    const users = new UsersService(prisma);
    const result = await users.searchByGoScrapId('user-a', 'gs-100002');

    expect(result.goScrapId).toBe('GS-100002');
    expect(result.fullName).toBe('Customer B');
    expect(result.lastSeenAt).toBeNull();
    expect((result as any).email).toBeUndefined();
    expect((result as any).phone).toBeUndefined();
    expect((result as any).passwordHash).toBeUndefined();
  });

  it('prevents self-chat, duplicate direct chats, and blocked direct chats', async () => {
    const existingConv = {
      id: 'conv-1',
      type: ChatConversationType.DIRECT,
      pickupId: null,
      participants: [
        {
          userId: 'user-a',
          user: {
            id: 'user-a',
            goScrapId: 'GS-100001',
            fullName: 'Customer A',
            role: UserRole.CUSTOMER,
            avatarUrl: null,
            isOnline: true,
            lastSeenAt: null,
            showOnlineStatus: true,
            showLastSeen: true,
          },
        },
        {
          userId: 'user-b',
          user: {
            id: 'user-b',
            goScrapId: 'GS-100002',
            fullName: 'Customer B',
            role: UserRole.CUSTOMER,
            avatarUrl: null,
            isOnline: true,
            lastSeenAt: null,
            showOnlineStatus: true,
            showLastSeen: true,
          },
        },
      ],
      messages: [],
    };

    const prisma: any = {
      user: {
        findFirst: jest.fn().mockResolvedValue({
          id: 'user-b',
          fullName: 'Customer B',
          isActive: true,
        }),
      },
      blockedUser: {
        findFirst: jest.fn().mockResolvedValue(null),
      },
      chatConversation: {
        findMany: jest.fn().mockResolvedValue([existingConv]),
        create: jest.fn(),
      },
    };

    const chat = new ChatService(
      prisma,
      { notifyUser: jest.fn() } as any,
      { saveFile: jest.fn() } as any,
    );

    // Duplicate-free direct conversation reuses existingConv
    const reused = await chat.createOrGetDirectConversation('user-a', {
      goScrapId: 'GS-100002',
    });
    expect(reused.id).toBe('conv-1');
    expect(prisma.chatConversation.create).not.toHaveBeenCalled();

    // Blocked pair cannot create or reopen direct conversation
    prisma.blockedUser.findFirst.mockResolvedValueOnce({ id: 'blk-1' });
    await expect(
      chat.createOrGetDirectConversation('user-a', { goScrapId: 'GS-100002' }),
    ).rejects.toThrow(ForbiddenException);

    // Self-chat is blocked
    prisma.user.findFirst.mockResolvedValueOnce({
      id: 'user-a',
      fullName: 'Customer A',
      isActive: true,
    });
    await expect(
      chat.createOrGetDirectConversation('user-a', { goScrapId: 'GS-100001' }),
    ).rejects.toThrow(BadRequestException);
  });
});
