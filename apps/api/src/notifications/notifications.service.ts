import { Injectable, Logger, OnModuleInit } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { NotificationType, Prisma } from '@prisma/client';
import * as fs from 'fs';
import * as path from 'path';
import { PrismaService } from '../prisma/prisma.service';
import {
  deactivateUserFcmDevice,
  upsertUserFcmDevice,
} from './device-token.helper';
import { RegisterNotificationDeviceDto } from './notifications.dto';

const INVALID_TOKEN_CODES = new Set([
  'messaging/registration-token-not-registered',
  'messaging/invalid-registration-token',
  'messaging/mismatched-credential',
]);

@Injectable()
export class NotificationsService implements OnModuleInit {
  private readonly logger = new Logger(NotificationsService.name);
  private firebaseApp: any = null;

  constructor(
    private readonly prisma: PrismaService,
    private readonly config: ConfigService,
  ) {}

  async onModuleInit() {
    const serviceAccountJson = this.config.get<string>(
      'FIREBASE_SERVICE_ACCOUNT_JSON',
      '',
    );
    const serviceAccountPath = this.config.get<string>(
      'FIREBASE_SERVICE_ACCOUNT_PATH',
      '',
    );
    if (!serviceAccountJson && !serviceAccountPath) {
      this.logger.log(
        'FCM disabled (FIREBASE_SERVICE_ACCOUNT_JSON / FIREBASE_SERVICE_ACCOUNT_PATH not set); in-app notifications active.',
      );
      return;
    }

    let rawCert: any = null;
    if (serviceAccountJson) {
      try {
        rawCert = JSON.parse(serviceAccountJson);
      } catch (err: any) {
        this.logger.warn(
          `Invalid FIREBASE_SERVICE_ACCOUNT_JSON: ${err?.message ?? err}`,
        );
        return;
      }
    } else {
      const resolved = path.resolve(process.cwd(), serviceAccountPath);
      if (!fs.existsSync(resolved)) {
        this.logger.warn(`FCM service account file not found at ${resolved}`);
        return;
      }
      rawCert = JSON.parse(fs.readFileSync(resolved, 'utf8'));
    }

    try {
      const admin = await import('firebase-admin');
      if (admin.apps && admin.apps.length > 0) {
        this.firebaseApp = admin.app();
      } else {
        this.firebaseApp = admin.initializeApp({
          credential: admin.credential.cert(rawCert),
        });
      }
      this.logger.log('Firebase Admin initialized for FCM push notifications.');
    } catch (err: any) {
      this.logger.warn(
        `Failed to initialize Firebase Admin: ${err?.message ?? err}`,
      );
    }
  }

  async notifyUser(params: {
    userId: string;
    type: NotificationType;
    title: string;
    body: string;
    data?: Record<string, string>;
    skipPush?: boolean;
  }) {
    const notification = await this.prisma.notification.create({
      data: {
        userId: params.userId,
        type: params.type,
        title: params.title,
        body: params.body,
        dataJson: (params.data ?? undefined) as Prisma.InputJsonValue | undefined,
      },
    });

    if (!this.firebaseApp || params.skipPush) {
      return notification;
    }

    const target = await this.prisma.user.findUnique({
      where: { id: params.userId },
      select: {
        fcmToken: true,
        isActive: true,
        notificationsEnabled: true,
      },
    });
    if (!target?.isActive || target.notificationsEnabled === false) {
      return notification;
    }

    const dataOnlyTokens = new Set<string>();
    const legacyTokens = new Set<string>();
    if ((this.prisma as any).userDevice?.findMany) {
      const devices = await this.prisma.userDevice.findMany({
        where: {
          userId: params.userId,
          isActive: true,
          fcmToken: { not: null },
        },
        select: {
          fcmToken: true,
          supportsDataNotifications: true,
        },
      });
      for (const dev of devices) {
        const t = dev.fcmToken?.trim();
        if (!t) continue;
        if (dev.supportsDataNotifications) {
          dataOnlyTokens.add(t);
        } else {
          legacyTokens.add(t);
        }
      }
    }
    const legacyToken = target.fcmToken?.trim();
    if (legacyToken && !dataOnlyTokens.has(legacyToken)) {
      legacyTokens.add(legacyToken);
    }

    const dataPayload: Record<string, string> = {
      ...(params.data ?? {}),
      notificationId: notification.id,
      type: params.type,
      title: params.title,
      body: params.body,
    };

    for (const token of dataOnlyTokens) {
      await this.sendFcmSafe(params.userId, token, {
        token,
        data: dataPayload,
        android: {
          priority: 'high',
          ttl: 24 * 60 * 60 * 1000,
        },
      });
    }

    for (const token of legacyTokens) {
      await this.sendFcmSafe(params.userId, token, {
        token,
        notification: {
          title: params.title,
          body: params.body,
        },
        data: dataPayload,
        android: {
          priority: 'high',
          notification: {
            channelId: 'goscrap_updates',
          },
        },
      });
    }

    return notification;
  }

  /**
   * Sends a one-shot high-priority FCM push directly to a device token captured before
   * first login (e.g., Agent registration approval welcome notification).
   * Returns { delivered: boolean, error?: string } — never claims delivery without FCM acceptance.
   */
  async sendDirectTokenPush(params: {
    token: string;
    title: string;
    body: string;
    data?: Record<string, string>;
  }): Promise<{ delivered: boolean; error?: string }> {
    const cleanToken = (params.token || '').trim();
    if (!cleanToken) {
      return { delivered: false, error: 'Missing device token' };
    }
    if (!this.firebaseApp) {
      return { delivered: false, error: 'Firebase Admin is not configured' };
    }
    try {
      const admin = await import('firebase-admin');
      await admin.messaging(this.firebaseApp).send({
        token: cleanToken,
        notification: {
          title: params.title,
          body: params.body,
        },
        data: {
          ...(params.data ?? {}),
          title: params.title,
          body: params.body,
        },
        android: {
          priority: 'high',
          ttl: 24 * 60 * 60 * 1000,
        },
      });
      return { delivered: true };
    } catch (err: any) {
      const msg = err?.message || String(err);
      this.logger.warn(`Direct FCM push failed: ${msg}`);
      return { delivered: false, error: msg };
    }
  }

  /**
   * Sends a silent data-only FCM sync signal (e.g. read or mute sync) strictly
   * to modern devices that handle data-only FCM payloads.
   */
  async sendSilentDataSync(userId: string, data: Record<string, string>) {
    if (!this.firebaseApp) return;
    if (!(this.prisma as any).userDevice?.findMany) return;

    const devices = await this.prisma.userDevice.findMany({
      where: {
        userId,
        isActive: true,
        supportsDataNotifications: true,
        fcmToken: { not: null },
      },
      select: { fcmToken: true },
    });

    const uniqueTokens = new Set<string>();
    for (const dev of devices) {
      const t = dev.fcmToken?.trim();
      if (t) uniqueTokens.add(t);
    }

    for (const token of uniqueTokens) {
      await this.sendFcmSafe(userId, token, {
        token,
        data,
        android: {
          priority: 'normal',
          ttl: 60 * 60 * 1000,
        },
      });
    }
  }

  private async sendFcmSafe(userId: string, token: string, payload: any) {
    try {
      await this.firebaseApp.messaging().send(payload);
    } catch (err: any) {
      const code = err?.code || err?.errorInfo?.code || 'unknown';
      const msg = String(err?.message ?? 'error');
      this.logger.warn(
        `FCM send failed for user ${userId} (code=${code}): ${msg}`,
      );
      const isMalformedToken =
        code === 'messaging/invalid-argument' &&
        msg.toLowerCase().includes('registration token');
      if (INVALID_TOKEN_CODES.has(code) || isMalformedToken) {
        await this.clearInvalidToken(userId, token);
        this.logger.log(
          `Cleared invalid FCM token for user ${userId} (${code})`,
        );
      }
    }
  }

  private async clearInvalidToken(userId: string, token: string) {
    if ((this.prisma as any).userDevice?.updateMany) {
      await this.prisma.userDevice.updateMany({
        where: { userId, fcmToken: token },
        data: { isActive: false, fcmToken: null },
      });
    }
    await this.prisma.user.updateMany({
      where: { id: userId, fcmToken: token },
      data: { fcmToken: null },
    });
  }

  listForUser(userId: string) {
    return this.prisma.notification.findMany({
      where: { userId },
      orderBy: { createdAt: 'desc' },
      take: 100,
    });
  }

  /** Registers or refreshes an authenticated user's FCM device token. */
  registerDevice(userId: string, dto: RegisterNotificationDeviceDto) {
    return upsertUserFcmDevice(this.prisma, userId, dto);
  }

  /** Deactivates an authenticated user's FCM device token registration. */
  deactivateDevice(userId: string, deviceId?: string, fcmToken?: string) {
    return deactivateUserFcmDevice(this.prisma, userId, deviceId, fcmToken);
  }

  async markRead(userId: string, id: string) {
    await this.prisma.notification.updateMany({
      where: { id, userId, isRead: false },
      data: { isRead: true, readAt: new Date() },
    });
    return { ok: true };
  }

  async markAllRead(userId: string) {
    await this.prisma.notification.updateMany({
      where: { userId, isRead: false },
      data: { isRead: true, readAt: new Date() },
    });
    return { ok: true };
  }
}
