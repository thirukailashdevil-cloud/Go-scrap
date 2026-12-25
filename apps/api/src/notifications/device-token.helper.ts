import { createHash } from 'crypto';
import { PrismaService } from '../prisma/prisma.service';

export interface DeviceTokenRegistrationInput {
  fcmToken: string;
  deviceId?: string;
  deviceName?: string;
  platform?: string;
  appVersion?: string;
  supportsDataNotifications?: boolean;
}

function hashTokenKey(raw: string): string {
  return createHash('sha256').update(raw).digest('hex');
}

/**
 * Shared FCM device-token upsert ensuring a physical token belongs only to the
 * currently authenticated user and avoiding duplicate active rows.
 */
export async function upsertUserFcmDevice(
  prisma: PrismaService,
  userId: string,
  dto: DeviceTokenRegistrationInput,
) {
  const cleaned = dto.fcmToken.trim();
  const deviceKey =
    dto.deviceId?.trim() ||
    (cleaned ? `token-${hashTokenKey(cleaned).slice(0, 16)}` : '');

  if (cleaned) {
    // Reassign physical FCM token cleanly away from any previous account on this device.
    await Promise.all([
      prisma.user.updateMany({
        where: { fcmToken: cleaned, id: { not: userId } },
        data: { fcmToken: null },
      }),
      (prisma as any).userDevice?.updateMany
        ? prisma.userDevice.updateMany({
            where: { fcmToken: cleaned, userId: { not: userId } },
            data: { isActive: false, fcmToken: null },
          })
        : Promise.resolve(),
    ]);
  }

  if (deviceKey && (prisma as any).userDevice?.upsert) {
    await prisma.userDevice.upsert({
      where: { userId_deviceKey: { userId, deviceKey } },
      update: {
        fcmToken: cleaned || null,
        deviceName: dto.deviceName?.trim() || undefined,
        platform: dto.platform?.trim() || 'android',
        ...(dto.appVersion !== undefined
          ? { appVersion: dto.appVersion.trim() || null }
          : {}),
        ...(dto.supportsDataNotifications !== undefined
          ? { supportsDataNotifications: Boolean(dto.supportsDataNotifications) }
          : {}),
        isActive: Boolean(cleaned),
        lastActiveAt: new Date(),
      },
      create: {
        userId,
        deviceKey,
        deviceName: dto.deviceName?.trim() || null,
        platform: dto.platform?.trim() || 'android',
        appVersion: dto.appVersion?.trim() || null,
        supportsDataNotifications: Boolean(dto.supportsDataNotifications),
        fcmToken: cleaned || null,
        isActive: Boolean(cleaned),
      },
    });
  }

  await prisma.user.update({
    where: { id: userId },
    data: { fcmToken: cleaned || null },
  });

  return { ok: true };
}

/**
 * Shared FCM device deactivation used on logout or device unregistration.
 */
export async function deactivateUserFcmDevice(
  prisma: PrismaService,
  userId: string,
  deviceId?: string,
  fcmToken?: string,
) {
  const cleanedDevice = deviceId?.trim();
  const cleanedToken = fcmToken?.trim();

  if (cleanedDevice && (prisma as any).userDevice?.updateMany) {
    await prisma.userDevice.updateMany({
      where: { userId, deviceKey: cleanedDevice },
      data: { isActive: false, fcmToken: null },
    });
  } else if (cleanedToken && (prisma as any).userDevice?.updateMany) {
    await prisma.userDevice.updateMany({
      where: { userId, fcmToken: cleanedToken },
      data: { isActive: false, fcmToken: null },
    });
  }

  if (cleanedToken) {
    await prisma.user.updateMany({
      where: { id: userId, fcmToken: cleanedToken },
      data: { fcmToken: null },
    });
  }

  return { ok: true };
}
