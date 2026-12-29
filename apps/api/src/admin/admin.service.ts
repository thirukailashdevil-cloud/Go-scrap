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
      totalUsers,
      totalCustomers,
      totalAgents,
      totalPickups,
      pendingPickups,
      assignedPickups,
      activePickups,
      completedPickups,
      cancelledPickups,
      openComplaints,
      pendingAgentRequests,
      approvedAgentRequests,
      rejectedAgentRequests,
      verifiedAgg,
    ] = await Promise.all([
      this.prisma.user.count(),
      this.prisma.user.count({ where: { role: UserRole.CUSTOMER } }),
      this.prisma.user.count({ where: { role: UserRole.PICKUP_AGENT } }),
      this.prisma.pickup.count(),
      this.prisma.pickup.count({ where: { status: PickupStatus.PENDING } }),
      this.prisma.pickup.count({ where: { status: PickupStatus.ASSIGNED } }),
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
      this.prisma.pickup.count({ where: { status: PickupStatus.CANCELLED } }),
      this.prisma.complaint.count({ where: { status: { in: ['OPEN', 'IN_REVIEW'] } } }),
      this.prisma.agentRegistrationRequest.count({
        where: {
          status: {
            in: [
              AgentRequestStatus.PENDING,
              AgentRequestStatus.SUBMITTED,
              AgentRequestStatus.UNDER_REVIEW,
            ],
          },
        },
      }),
      this.prisma.agentRegistrationRequest.count({
        where: { status: AgentRequestStatus.APPROVED },
      }),
      this.prisma.agentRegistrationRequest.count({
        where: { status: AgentRequestStatus.REJECTED },
      }),
      this.prisma.pickup.aggregate({
        where: { status: PickupStatus.COMPLETED },
        _sum: { verifiedTotalWeightKg: true, finalAssessedValueInr: true },
      }),
    ]);

    return {
      totalUsers,
      totalCustomers,
      totalAgents,
      totalPickups,
      pendingPickups,
      assignedPickups,
      activePickups,
      completedPickups,
      cancelledPickups,
      openComplaints,
      pendingAgentRequests,
      approvedAgentRequests,
      rejectedAgentRequests,
      totalVerifiedWeightKg: verifiedAgg._sum.verifiedTotalWeightKg ?? 0,
      totalAssessedValueInr: verifiedAgg._sum.finalAssessedValueInr ?? 0,
    };
  }

  listUsers(role?: UserRole, q?: string) {
    const query = q?.trim();
    return this.prisma.user.findMany({
      where: {
        ...(role ? { role } : {}),
        ...(query
          ? {
              OR: [
                { fullName: { contains: query, mode: 'insensitive' as const } },
                { email: { contains: query, mode: 'insensitive' as const } },
                { goScrapId: { contains: query, mode: 'insensitive' as const } },
                { phone: { contains: query, mode: 'insensitive' as const } },
              ],
            }
          : {}),
      },
      orderBy: { createdAt: 'desc' },
      select: {
        id: true,
        goScrapId: true,
        email: true,
        fullName: true,
        phone: true,
        role: true,
        avatarUrl: true,
        isActive: true,
        isEmailVerified: true,
        isOnline: true,
        lastSeenAt: true,
        createdAt: true,
      },
    });
  }

  async getAgentsSummary() {
    const [agents, grouped] = await Promise.all([
      this.prisma.user.findMany({
        where: { role: UserRole.PICKUP_AGENT },
        orderBy: { createdAt: 'desc' },
        select: {
          id: true,
          goScrapId: true,
          email: true,
          fullName: true,
          phone: true,
          avatarUrl: true,
          isActive: true,
          isOnline: true,
          lastSeenAt: true,
          createdAt: true,
        },
      }),
      this.prisma.pickup.groupBy({
        by: ['assignedAgentId', 'status'],
        where: { assignedAgentId: { not: null } },
        _count: { _all: true },
      }),
    ]);

    const statsByAgent = new Map<
      string,
      {
        total: number;
        assigned: number;
        accepted: number;
        inProgress: number;
        verified: number;
        completed: number;
        cancelled: number;
      }
    >();

    for (const row of grouped) {
      if (!row.assignedAgentId) continue;
      const entry = statsByAgent.get(row.assignedAgentId) ?? {
        total: 0,
        assigned: 0,
        accepted: 0,
        inProgress: 0,
        verified: 0,
        completed: 0,
        cancelled: 0,
      };
      const c = row._count._all;
      entry.total += c;
      switch (row.status) {
        case PickupStatus.ASSIGNED:
          entry.assigned += c;
          break;
        case PickupStatus.ACCEPTED:
          entry.accepted += c;
          break;
        case PickupStatus.IN_PROGRESS:
          entry.inProgress += c;
          break;
        case PickupStatus.VERIFIED:
          entry.verified += c;
          break;
        case PickupStatus.COMPLETED:
          entry.completed += c;
          break;
        case PickupStatus.CANCELLED:
          entry.cancelled += c;
          break;
      }
      statsByAgent.set(row.assignedAgentId, entry);
    }

    return agents.map((agent) => {
      const stats = statsByAgent.get(agent.id) ?? {
        total: 0,
        assigned: 0,
        accepted: 0,
        inProgress: 0,
        verified: 0,
        completed: 0,
        cancelled: 0,
      };
      const activeWorkload =
        stats.assigned + stats.accepted + stats.inProgress + stats.verified;
      return {
        ...agent,
        activeWorkload,
        ...stats,
      };
    });
  }

  async createStaffUser(adminId: string, dto: CreateStaffUserDto) {
    const email = dto.email.trim().toLowerCase();
    const existing = await this.prisma.user.findUnique({ where: { email } });
    if (existing) {
      throw new ConflictException('Email is already registered');
    }
    const passwordHash = await bcrypt.hash(dto.password, 10);
    const created = await this.prisma.user.create({
      data: {
        email,
        passwordHash,
        fullName: dto.fullName.trim(),
        phone: dto.phone?.trim() || null,
        role: dto.role,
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
