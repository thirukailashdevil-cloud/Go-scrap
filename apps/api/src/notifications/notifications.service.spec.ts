import { ConfigService } from '@nestjs/config';
import { NotificationType } from '@prisma/client';
import { NotificationsService } from './notifications.service';

describe('NotificationsService (FCM)', () => {
  it('gracefully disables FCM when FIREBASE_SERVICE_ACCOUNT_PATH is empty', async () => {
    const prisma: any = {};
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    await expect(service.onModuleInit()).resolves.toBeUndefined();
  });

  it('gracefully handles missing service account file without throwing', async () => {
    const prisma: any = {};
    const config: any = {
      get: jest.fn((key: string, fallback = '') =>
        key === 'FIREBASE_SERVICE_ACCOUNT_PATH'
          ? './nonexistent-firebase-key.json'
          : fallback,
      ),
    };
    const service = new NotificationsService(prisma, config as ConfigService);
    await expect(service.onModuleInit()).resolves.toBeUndefined();
  });

  it('gracefully handles invalid FIREBASE_SERVICE_ACCOUNT_JSON without throwing', async () => {
    const prisma: any = {};
    const config: any = {
      get: jest.fn((key: string, fallback = '') =>
        key === 'FIREBASE_SERVICE_ACCOUNT_JSON' ? '{not-json' : fallback,
      ),
    };
    const service = new NotificationsService(prisma, config as ConfigService);
    await expect(service.onModuleInit()).resolves.toBeUndefined();
  });

  it('clears invalid/expired FCM token when Firebase rejects token', async () => {
    const sendMock = jest.fn().mockRejectedValue({
      code: 'messaging/registration-token-not-registered',
      message: 'Requested entity was not found.',
    });
    const prisma: any = {
      notification: {
        create: jest.fn().mockResolvedValue({ id: 'notif-1' }),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue({
          fcmToken: 'stale-fcm-token-123',
          isActive: true,
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    (service as any).firebaseApp = { messaging: () => ({ send: sendMock }) };

    await service.notifyUser({
      userId: 'user-1',
      type: NotificationType.PICKUP_STARTED,
      title: 'Pickup started',
      body: 'Agent arrived',
    });

    expect(sendMock).toHaveBeenCalledWith(
      expect.objectContaining({
        token: 'stale-fcm-token-123',
        android: {
          priority: 'high',
          notification: { channelId: 'goscrap_updates' },
        },
      }),
    );
    expect(prisma.user.updateMany).toHaveBeenCalledWith({
      where: { id: 'user-1', fcmToken: 'stale-fcm-token-123' },
      data: { fcmToken: null },
    });
  });

  it('clears malformed FCM token when Firebase returns messaging/invalid-argument', async () => {
    const sendMock = jest.fn().mockRejectedValue({
      code: 'messaging/invalid-argument',
      message: 'The registration token is not a valid FCM registration token',
    });
    const prisma: any = {
      notification: {
        create: jest.fn().mockResolvedValue({ id: 'notif-2' }),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue({
          fcmToken: 'bad-token',
          isActive: true,
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    (service as any).firebaseApp = { messaging: () => ({ send: sendMock }) };

    await service.notifyUser({
      userId: 'user-2',
      type: NotificationType.CHAT_MESSAGE,
      title: 'New msg',
      body: 'Hello',
    });

    expect(prisma.user.updateMany).toHaveBeenCalledWith({
      where: { id: 'user-2', fcmToken: 'bad-token' },
      data: { fcmToken: null },
    });
  });

  it('scopes notification listing and markRead strictly to the requesting userId', async () => {
    const prisma: any = {
      notification: {
        findMany: jest.fn().mockResolvedValue([]),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);

    await service.listForUser('user-abc');
    expect(prisma.notification.findMany).toHaveBeenCalledWith({
      where: { userId: 'user-abc' },
      orderBy: { createdAt: 'desc' },
      take: 100,
    });

    await service.markRead('user-abc', 'notif-other');
    expect(prisma.notification.updateMany).toHaveBeenCalledWith({
      where: { id: 'notif-other', userId: 'user-abc', isRead: false },
      data: expect.objectContaining({ isRead: true }),
    });
  });

  it('pushes to all active UserDevice tokens (data-only for modern, notification+data for legacy) and clears only failing token', async () => {
    const sendMock = jest
      .fn()
      .mockResolvedValueOnce('msg-ok')
      .mockRejectedValueOnce({
        code: 'messaging/registration-token-not-registered',
        message: 'Requested entity was not found.',
      });

    const prisma: any = {
      notification: {
        create: jest.fn().mockResolvedValue({ id: 'notif-multi' }),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue({
          fcmToken: null,
          isActive: true,
          notificationsEnabled: true,
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
      },
      userDevice: {
        findMany: jest.fn().mockResolvedValue([
          { fcmToken: 'valid-token-1', supportsDataNotifications: true },
          { fcmToken: 'dead-token-2', supportsDataNotifications: false },
        ]),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    (service as any).firebaseApp = { messaging: () => ({ send: sendMock }) };

    await service.notifyUser({
      userId: 'user-multi',
      type: NotificationType.CHAT_MESSAGE,
      title: 'Customer A',
      body: 'Hi there!',
      data: { conversationId: 'conv-123' },
    });

    expect(sendMock).toHaveBeenCalledTimes(2);
    expect(sendMock.mock.calls[0][0].notification).toBeUndefined();
    expect(sendMock.mock.calls[0][0].data.conversationId).toBe('conv-123');
    expect(sendMock.mock.calls[1][0].notification).toEqual({
      title: 'Customer A',
      body: 'Hi there!',
    });
    expect(prisma.userDevice.updateMany).toHaveBeenCalledWith({
      where: { userId: 'user-multi', fcmToken: 'dead-token-2' },
      data: { isActive: false, fcmToken: null },
    });
  });

  it('skips FCM push delivery when skipPush is true (muted conversation) while keeping DB notification', async () => {
    const sendMock = jest.fn();
    const prisma: any = {
      notification: {
        create: jest.fn().mockResolvedValue({ id: 'notif-muted' }),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    (service as any).firebaseApp = { messaging: () => ({ send: sendMock }) };

    await service.notifyUser({
      userId: 'user-muted',
      type: NotificationType.CHAT_MESSAGE,
      title: 'Customer A',
      body: 'Muted msg',
      skipPush: true,
    });

    expect(prisma.notification.create).toHaveBeenCalledTimes(1);
    expect(sendMock).not.toHaveBeenCalled();
  });

  it('sends silent data sync only to devices supporting data-only notifications', async () => {
    const sendMock = jest.fn().mockResolvedValue('sync-ok');
    const prisma: any = {
      userDevice: {
        findMany: jest.fn().mockResolvedValue([
          { fcmToken: 'modern-token-1' },
        ]),
      },
    };
    const config: any = { get: jest.fn().mockReturnValue('') };
    const service = new NotificationsService(prisma, config as ConfigService);
    (service as any).firebaseApp = { messaging: () => ({ send: sendMock }) };

    await service.sendSilentDataSync('user-sync', {
      type: 'CONVERSATION_READ',
      conversationId: 'conv-1',
    });

    expect(prisma.userDevice.findMany).toHaveBeenCalledWith(
      expect.objectContaining({
        where: expect.objectContaining({
          userId: 'user-sync',
          supportsDataNotifications: true,
        }),
      }),
    );
    expect(sendMock).toHaveBeenCalledWith(
      expect.objectContaining({
        token: 'modern-token-1',
        data: {
          type: 'CONVERSATION_READ',
          conversationId: 'conv-1',
        },
      }),
    );
  });
});
