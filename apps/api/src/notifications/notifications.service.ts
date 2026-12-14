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

    if (!this.firebaseApp) {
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

    const tokens = new Set<string>();
    if ((this.prisma as any).userDevice?.findMany) {
      const devices = await this.prisma.userDevice.findMany({
        where: {
          userId: params.userId,
          isActive: true,
          fcmToken: { not: null },
        },
        select: { fcmToken: true },
      });
      for (const dev of devices) {
        const t = dev.fcmToken?.trim();
        if (t) tokens.add(t);
      }
    }
    const legacyToken = target.fcmToken?.trim();
    if (legacyToken) {
      tokens.add(legacyToken);
    }

    for (const token of tokens) {
      try {
        await this.firebaseApp.messaging().send({
          token,
          notification: {
            title: params.title,
            body: params.body,
          },
          data: {
            ...(params.data ?? {}),
            type: params.type,
            title: params.title,
            body: params.body,
          },
          android: {
            priority: 'high',
            notification: {
              channelId: 'goscrap_updates',
            },
          },
        });
      } catch (err: any) {
        const code = err?.code || err?.errorInfo?.code || 'unknown';
        const msg = String(err?.message ?? 'error');
        this.logger.warn(
          `FCM send failed for user ${params.userId} (code=${code}): ${msg}`,
        );
        const isMalformedToken =
          code === 'messaging/invalid-argument' &&
          msg.toLowerCase().includes('registration token');
        if (INVALID_TOKEN_CODES.has(code) || isMalformedToken) {
          await this.clearInvalidToken(params.userId, token);
          this.logger.log(
            `Cleared invalid FCM token for user ${params.userId} (${code})`,
          );
        }
      }
    }

    return notification;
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
