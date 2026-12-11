import {
  BadRequestException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { User } from '@prisma/client';
import { PrismaService } from '../prisma/prisma.service';
import { ReportUserDto, UpdateSelfProfileDto } from './users.dto';

export function normalizeGoScrapId(raw: string): string {
  const cleaned = (raw || '').trim().toUpperCase().replace(/\s+/g, '');
  if (!/^GS-\d{6,}$/.test(cleaned)) {
    throw new BadRequestException(
      'Invalid GoScrap ID format. Expected format like GS-100001.',
    );
  }
  return cleaned;
}

export function sanitizeSelfUser(user: User) {
  return {
    id: user.id,
    goScrapId: user.goScrapId,
    email: user.email,
    fullName: user.fullName,
    phone: user.phone,
    role: user.role,
    isEmailVerified: user.isEmailVerified,
    showOnlineStatus: user.showOnlineStatus,
    showLastSeen: user.showLastSeen,
    notificationsEnabled: user.notificationsEnabled,
    avatarUrl: user.avatarUrl,
    isActive: user.isActive,
    isOnline: user.isOnline,
    lastSeenAt: user.lastSeenAt,
    createdAt: user.createdAt,
  };
}

export function toPublicCustomerProfile(
  user: Pick<
    User,
    | 'id'
    | 'goScrapId'
    | 'fullName'
    | 'avatarUrl'
    | 'isOnline'
    | 'lastSeenAt'
    | 'showOnlineStatus'
    | 'showLastSeen'
  >,
  extras?: { isSelf?: boolean; isBlocked?: boolean; hasBlockedMe?: boolean },
) {
  return {
    id: user.id,
    goScrapId: user.goScrapId,
    fullName: user.fullName,
    avatarUrl: user.avatarUrl,
    isOnline: user.showOnlineStatus ? user.isOnline : false,
    lastSeenAt: user.showLastSeen ? user.lastSeenAt : null,
    ...(extras ?? {}),
  };
}

@Injectable()
export class UsersService {
  constructor(private readonly prisma: PrismaService) {}

  async getMe(userId: string) {
    const user = await this.prisma.user.findUniqueOrThrow({
      where: { id: userId },
    });
    return sanitizeSelfUser(user);
  }

  async updateMe(userId: string, dto: UpdateSelfProfileDto) {
    const user = await this.prisma.user.update({
      where: { id: userId },
      data: {
        ...(dto.fullName !== undefined ? { fullName: dto.fullName.trim() } : {}),
        ...(dto.phone !== undefined ? { phone: dto.phone.trim() || null } : {}),
        ...(dto.showOnlineStatus !== undefined
          ? { showOnlineStatus: dto.showOnlineStatus }
          : {}),
        ...(dto.showLastSeen !== undefined
          ? { showLastSeen: dto.showLastSeen }
          : {}),
        ...(dto.notificationsEnabled !== undefined
          ? { notificationsEnabled: dto.notificationsEnabled }
          : {}),
      },
    });
    return sanitizeSelfUser(user);
  }

  async searchByGoScrapId(requesterId: string, rawGoScrapId: string) {
    const goScrapId = normalizeGoScrapId(rawGoScrapId);
    const target = await this.prisma.user.findFirst({
      where: { goScrapId, isActive: true },
      select: {
        id: true,
        goScrapId: true,
        fullName: true,
        avatarUrl: true,
        isOnline: true,
        lastSeenAt: true,
        showOnlineStatus: true,
        showLastSeen: true,
      },
    });

    if (!target) {
      throw new NotFoundException(`No active customer found for ID ${goScrapId}`);
    }

    const blocks = await this.prisma.blockedUser.findMany({
      where: {
        OR: [
          { blockerId: requesterId, blockedId: target.id },
          { blockerId: target.id, blockedId: requesterId },
        ],
      },
    });

    return toPublicCustomerProfile(target, {
      isSelf: target.id === requesterId,
      isBlocked: blocks.some((b) => b.blockerId === requesterId),
      hasBlockedMe: blocks.some((b) => b.blockerId === target.id),
    });
  }

  async getPublicProfile(requesterId: string, targetUserId: string) {
    const target = await this.prisma.user.findFirst({
      where: { id: targetUserId, isActive: true },
      select: {
        id: true,
        goScrapId: true,
        fullName: true,
        avatarUrl: true,
        isOnline: true,
        lastSeenAt: true,
        showOnlineStatus: true,
        showLastSeen: true,
      },
    });

    if (!target) {
      throw new NotFoundException('User not found');
    }

    const blocks = await this.prisma.blockedUser.findMany({
      where: {
        OR: [
          { blockerId: requesterId, blockedId: target.id },
          { blockerId: target.id, blockedId: requesterId },
        ],
      },
    });

    return toPublicCustomerProfile(target, {
      isSelf: target.id === requesterId,
      isBlocked: blocks.some((b) => b.blockerId === requesterId),
      hasBlockedMe: blocks.some((b) => b.blockerId === target.id),
    });
  }

  async listBlocked(userId: string) {
    const rows = await this.prisma.blockedUser.findMany({
      where: { blockerId: userId },
      orderBy: { createdAt: 'desc' },
      include: {
        blocked: {
          select: {
            id: true,
            goScrapId: true,
            fullName: true,
            avatarUrl: true,
            isOnline: true,
            lastSeenAt: true,
            showOnlineStatus: true,
            showLastSeen: true,
          },
        },
      },
    });
    return rows.map((r) => ({
      blockedAt: r.createdAt,
      user: toPublicCustomerProfile(r.blocked, { isBlocked: true }),
    }));
  }

  async blockUser(blockerId: string, targetUserId: string) {
    if (blockerId === targetUserId) {
      throw new BadRequestException('Cannot block yourself');
    }
    const target = await this.prisma.user.findUnique({
      where: { id: targetUserId },
      select: { id: true },
    });
    if (!target) {
      throw new NotFoundException('Target user not found');
    }

    await this.prisma.blockedUser.upsert({
      where: {
        blockerId_blockedId: { blockerId, blockedId: targetUserId },
      },
      update: {},
      create: { blockerId, blockedId: targetUserId },
    });
    return { ok: true, blockedUserId: targetUserId };
  }

  async unblockUser(blockerId: string, targetUserId: string) {
    await this.prisma.blockedUser.deleteMany({
      where: { blockerId, blockedId: targetUserId },
    });
    return { ok: true };
  }

  async reportUser(
    reporterId: string,
    targetUserId: string,
    dto: ReportUserDto,
  ) {
    if (reporterId === targetUserId) {
      throw new BadRequestException('Cannot report yourself');
    }
    const target = await this.prisma.user.findUnique({
      where: { id: targetUserId },
      select: { id: true },
    });
    if (!target) {
      throw new NotFoundException('Target user not found');
    }

    const report = await this.prisma.userReport.create({
      data: {
        reporterId,
        reportedId: targetUserId,
        conversationId: dto.conversationId ?? null,
        reason: dto.reason.trim(),
        details: dto.details?.trim() || null,
      },
    });
    return { ok: true, reportId: report.id };
  }
}
