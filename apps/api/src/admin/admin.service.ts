import { ConflictException, Injectable, NotFoundException } from '@nestjs/common';
import { AgentRequestStatus, PickupStatus, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { AuditService } from '../audit/audit.service';
import { PrismaService } from '../prisma/prisma.service';
import { CreateStaffUserDto } from './admin.dto';

@Injectable()
export class AdminService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly audit: AuditService,
  ) {}

  async getDashboard() {
    const [
      totalCustomers,
      totalAgents,
      pendingPickups,
      activePickups,
      completedPickups,
      openComplaints,
      pendingAgentRequests,
      verifiedAgg,
    ] = await Promise.all([
      this.prisma.user.count({ where: { role: UserRole.CUSTOMER } }),
      this.prisma.user.count({ where: { role: UserRole.PICKUP_AGENT, isActive: true } }),
      this.prisma.pickup.count({ where: { status: PickupStatus.PENDING } }),
      this.prisma.pickup.count({
        where: {
          status: {
            in: [
              PickupStatus.ASSIGNED,
              PickupStatus.ACCEPTED,
              PickupStatus.IN_PROGRESS,
              PickupStatus.VERIFIED,
            ],
          },
        },
      }),
      this.prisma.pickup.count({ where: { status: PickupStatus.COMPLETED } }),
      this.prisma.complaint.count({ where: { status: { in: ['OPEN', 'IN_REVIEW'] } } }),
      this.prisma.agentRegistrationRequest.count({
        where: { status: AgentRequestStatus.PENDING },
      }),
      this.prisma.pickup.aggregate({
        where: { status: PickupStatus.COMPLETED },
        _sum: { verifiedTotalWeightKg: true, finalAssessedValueInr: true },
      }),
    ]);

    return {
      totalCustomers,
      totalAgents,
      pendingPickups,
      activePickups,
      completedPickups,
      openComplaints,
      pendingAgentRequests,
      totalVerifiedWeightKg: verifiedAgg._sum.verifiedTotalWeightKg ?? 0,
      totalAssessedValueInr: verifiedAgg._sum.finalAssessedValueInr ?? 0,
    };
  }

  listUsers(role?: UserRole) {
    return this.prisma.user.findMany({
      where: role ? { role } : undefined,
      orderBy: { createdAt: 'desc' },
      select: {
        id: true,
        email: true,
        fullName: true,
        phone: true,
        role: true,
        avatarUrl: true,
        isActive: true,
        isOnline: true,
        lastSeenAt: true,
        createdAt: true,
      },
    });
  }

  private async generateNextGoScrapId(): Promise<string> {
    const existing = await this.prisma.user.findMany({
      where: { goScrapId: { startsWith: 'GS-' } },
      select: { goScrapId: true },
    });
    let maxNum = 100000;
    for (const row of existing) {
      const match = /^GS-(\d+)$/.exec(row.goScrapId ?? '');
      if (match) {
        const n = Number(match[1]);
        if (n > maxNum) maxNum = n;
      }
    }
    return `GS-${maxNum + 1}`;
  }

  async createStaffUser(adminId: string, dto: CreateStaffUserDto) {
    const email = dto.email.trim().toLowerCase();
    const existing = await this.prisma.user.findUnique({ where: { email } });
    if (existing) {
      throw new ConflictException('Email is already registered');
    }
    const passwordHash = await bcrypt.hash(dto.password, 10);
    const goScrapId = await this.generateNextGoScrapId();
    const created = await this.prisma.user.create({
      data: {
        email,
        passwordHash,
        fullName: dto.fullName.trim(),
        phone: dto.phone?.trim() || null,
        role: dto.role,
        goScrapId,
        isEmailVerified: true,
      },
      select: {
        id: true,
        goScrapId: true,
        email: true,
        fullName: true,
        phone: true,
        role: true,
        isActive: true,
        createdAt: true,
      },
    });

    await this.audit.log({
      actorId: adminId,
      action: 'CREATE_STAFF_USER',
      entityType: 'users',
      entityId: created.id,
      metadata: { role: created.role, email: created.email },
    });

    return created;
  }

  async updateUserStatus(adminId: string, userId: string, isActive: boolean) {
    const user = await this.prisma.user.findUnique({ where: { id: userId } });
    if (!user) throw new NotFoundException('User not found');

    const updated = await this.prisma.user.update({
      where: { id: userId },
      data: { isActive },
      select: {
        id: true,
        email: true,
        fullName: true,
        role: true,
        isActive: true,
      },
    });

    await this.audit.log({
      actorId: adminId,
      action: isActive ? 'ACTIVATE_USER' : 'DEACTIVATE_USER',
      entityType: 'users',
      entityId: userId,
    });

    return updated;
  }

  listAuditLogs(limit = 100) {
    return this.prisma.auditLog.findMany({
      orderBy: { createdAt: 'desc' },
      take: Math.min(Math.max(limit, 1), 200),
      include: {
        actor: { select: { id: true, fullName: true, email: true, role: true } },
      },
    });
  }
}
