import {
  BadRequestException,
  ForbiddenException,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import {
  NotificationType,
  PickupImageCategory,
  PickupStatus,
  UserRole,
} from '@prisma/client';
import { AuditService } from '../audit/audit.service';
import { CatalogService } from '../catalog/catalog.service';
import { ChatService } from '../chat/chat.service';
import { NotificationsService } from '../notifications/notifications.service';
import { PrismaService } from '../prisma/prisma.service';
import { STORAGE_SERVICE, StorageService } from '../storage/storage.interface';
import {
  AssignPickupDto,
  CreateComplaintDto,
  CreatePickupDto,
  CreateReviewDto,
  ResolveComplaintDto,
  VerifyPickupDto,
} from './pickups.dto';

const PICKUP_DETAIL_INCLUDE = {
  customer: {
    select: { id: true, fullName: true, phone: true, email: true, avatarUrl: true },
  },
  assignedAgent: {
    select: { id: true, fullName: true, phone: true, email: true, avatarUrl: true },
  },
  slot: true,
  serviceArea: true,
  items: {
    include: {
      material: { select: { id: true, code: true, name: true, unit: true } },
    },
  },
  images: { orderBy: { createdAt: 'desc' as const } },
  statusHistory: {
    orderBy: { createdAt: 'asc' as const },
    include: {
      changedBy: { select: { id: true, fullName: true, role: true } },
    },
  },
  review: true,
};

@Injectable()
export class PickupsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly catalog: CatalogService,
    private readonly notifications: NotificationsService,
    private readonly chat: ChatService,
    private readonly audit: AuditService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
  ) {}

  private generatePickupCode() {
    const suffix = Math.floor(100000 + Math.random() * 900000);
    return `GS-${suffix}`;
  }

  async createPickup(customerId: string, dto: CreatePickupDto) {
    if (!dto.items || dto.items.length === 0) {
      throw new BadRequestException('At least one scrap item is required');
    }

    let addressSnapshot = dto.addressSnapshot?.trim() ?? '';
    let citySnapshot = dto.citySnapshot?.trim() ?? '';
    let pincodeSnapshot = dto.pincodeSnapshot?.trim() ?? '';

    if (dto.addressId) {
      const addr = await this.prisma.address.findFirst({
        where: { id: dto.addressId, userId: customerId },
      });
      if (!addr) throw new NotFoundException('Selected address not found');
      addressSnapshot = [addr.addressLine1, addr.addressLine2, addr.landmark]
        .filter(Boolean)
        .join(', ');
      citySnapshot = addr.city;
      pincodeSnapshot = addr.pincode;
    }

    if (!addressSnapshot || !citySnapshot || !pincodeSnapshot) {
      throw new BadRequestException(
        'Provide either addressId or addressSnapshot, citySnapshot, and pincodeSnapshot',
      );
    }

    let timeWindowLabel = dto.timeWindowLabel?.trim() || 'Morning: 9am–12pm';
    if (dto.slotId) {
      const slot = await this.prisma.pickupSlot.findUnique({
        where: { id: dto.slotId },
      });
      if (!slot || !slot.isActive) {
        throw new BadRequestException('Selected pickup slot is unavailable');
      }
      timeWindowLabel = slot.label;
    }

    const area = await this.prisma.serviceArea.findUnique({
      where: { pincode: pincodeSnapshot },
    });

    let estimatedTotalWeightKg = 0;
    let estimatedValueInr = 0;
    const itemCreates: Array<{
      materialId: string;
      estimatedWeightKg: number;
      unitRateApplied: number;
      estimatedAmountInr: number;
      notes: string | null;
    }> = [];

    for (const item of dto.items) {
      const rate = await this.catalog.resolveRate(
        item.materialId,
        item.estimatedWeightKg,
        area?.id ?? null,
      );
      const estAmt = Math.round(rate * item.estimatedWeightKg * 100) / 100;
      estimatedTotalWeightKg += item.estimatedWeightKg;
      estimatedValueInr += estAmt;
      itemCreates.push({
        materialId: item.materialId,
        estimatedWeightKg: item.estimatedWeightKg,
        unitRateApplied: rate,
        estimatedAmountInr: estAmt,
        notes: item.notes?.trim() ?? null,
      });
    }

    const pickup = await this.prisma.pickup.create({
      data: {
        pickupCode: this.generatePickupCode(),
        customerId,
        addressId: dto.addressId ?? null,
        serviceAreaId: area?.id ?? null,
        slotId: dto.slotId ?? null,
        addressSnapshot,
        citySnapshot,
        pincodeSnapshot,
        scheduledDate: new Date(dto.scheduledDate),
        timeWindowLabel,
        status: PickupStatus.PENDING,
        estimatedTotalWeightKg: Math.round(estimatedTotalWeightKg * 100) / 100,
        estimatedValueInr: Math.round(estimatedValueInr * 100) / 100,
        customerNotes: dto.customerNotes?.trim() ?? null,
        items: { create: itemCreates },
        statusHistory: {
          create: {
            fromStatus: null,
            toStatus: PickupStatus.PENDING,
            changedById: customerId,
            note: 'Pickup request created',
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    const admins = await this.prisma.user.findMany({
      where: { role: UserRole.ADMIN, isActive: true },
      select: { id: true },
    });
    for (const admin of admins) {
      await this.notifications.notifyUser({
        userId: admin.id,
        type: NotificationType.PICKUP_CREATED,
        title: `New pickup request ${pickup.pickupCode}`,
        body: `${pickup.estimatedTotalWeightKg} kg in ${pickup.citySnapshot} (${pickup.pincodeSnapshot})`,
        data: { pickupId: pickup.id, pickupCode: pickup.pickupCode },
      });
    }

    return pickup;
  }

  listMyPickups(customerId: string) {
    return this.prisma.pickup.findMany({
      where: { customerId },
      orderBy: { createdAt: 'desc' },
      include: PICKUP_DETAIL_INCLUDE,
    });
  }

  listAssignedPickups(agentId: string, status?: PickupStatus) {
    return this.prisma.pickup.findMany({
      where: {
        assignedAgentId: agentId,
        ...(status ? { status } : {}),
      },
      orderBy: { scheduledDate: 'asc' },
      include: PICKUP_DETAIL_INCLUDE,
    });
  }

  listAllPickups(status?: PickupStatus) {
    return this.prisma.pickup.findMany({
      where: status ? { status } : undefined,
      orderBy: { createdAt: 'desc' },
      include: PICKUP_DETAIL_INCLUDE,
    });
  }

  async getPickupDetail(userId: string, role: UserRole, pickupId: string) {
    const pickup = await this.prisma.pickup.findUnique({
      where: { id: pickupId },
      include: PICKUP_DETAIL_INCLUDE,
    });
    if (!pickup) throw new NotFoundException('Pickup not found');

    if (
      role !== UserRole.ADMIN &&
      pickup.customerId !== userId &&
      pickup.assignedAgentId !== userId
    ) {
      throw new ForbiddenException('You do not have access to this pickup');
    }

    return pickup;
  }

  async cancelPickup(customerId: string, role: UserRole, pickupId: string, reason?: string) {
    const pickup = await this.prisma.pickup.findUnique({ where: { id: pickupId } });
    if (!pickup) throw new NotFoundException('Pickup not found');
    if (role !== UserRole.ADMIN && pickup.customerId !== customerId) {
      throw new ForbiddenException('Only the customer or admin can cancel');
    }
    if (
      pickup.status === PickupStatus.COMPLETED ||
      pickup.status === PickupStatus.CANCELLED
    ) {
      throw new BadRequestException(`Cannot cancel pickup in status ${pickup.status}`);
    }

    const updated = await this.prisma.pickup.update({
      where: { id: pickupId },
      data: {
        status: PickupStatus.CANCELLED,
        cancelReason: reason?.trim() || 'Cancelled by user',
        cancelledAt: new Date(),
        statusHistory: {
          create: {
            fromStatus: pickup.status,
            toStatus: PickupStatus.CANCELLED,
            changedById: customerId,
            note: reason?.trim() || 'Cancelled by user',
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    return updated;
  }

  async assignAgent(adminId: string, pickupId: string, dto: AssignPickupDto) {
    const pickup = await this.prisma.pickup.findUnique({ where: { id: pickupId } });
    if (!pickup) throw new NotFoundException('Pickup not found');
    if (
      pickup.status === PickupStatus.COMPLETED ||
      pickup.status === PickupStatus.CANCELLED
    ) {
      throw new BadRequestException(`Cannot assign pickup in status ${pickup.status}`);
    }

    const agent = await this.prisma.user.findUnique({ where: { id: dto.agentId } });
    if (!agent || agent.role !== UserRole.PICKUP_AGENT || !agent.isActive) {
      throw new BadRequestException('Selected user is not an active Pickup Agent');
    }

    const previousAgentId = pickup.assignedAgentId;
    const isReassignment = Boolean(previousAgentId && previousAgentId !== agent.id);
    const reason = dto.note?.trim() || (isReassignment ? `Reassigned to ${agent.fullName}` : `Assigned to ${agent.fullName}`);

    const updated = await this.prisma.pickup.update({
      where: { id: pickupId },
      data: {
        assignedAgentId: agent.id,
        assignedAt: new Date(),
        status: PickupStatus.ASSIGNED,
        statusHistory: {
          create: {
            fromStatus: pickup.status,
            toStatus: PickupStatus.ASSIGNED,
            changedById: adminId,
            note: reason,
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    if ((this.prisma as any).pickupAssignmentHistory?.create) {
      await (this.prisma as any).pickupAssignmentHistory
        .create({
          data: {
            pickupId: pickup.id,
            previousAgentId: previousAgentId ?? null,
            newAgentId: agent.id,
            assignedById: adminId,
            reason,
          },
        })
        .catch(() => undefined);
    }

    await this.chat.getOrCreatePickupConversation(
      pickup.id,
      pickup.customerId,
      agent.id,
      `Pickup ${pickup.pickupCode}`,
    );

    if (isReassignment && previousAgentId) {
      await this.notifications
        .notifyUser({
          userId: previousAgentId,
          type: NotificationType.AGENT_ASSIGNED,
          title: `Pickup ${pickup.pickupCode} reassigned`,
          body: `This pickup has been reassigned to another agent.${dto.note?.trim() ? ` Reason: ${dto.note.trim()}` : ''}`,
          data: { pickupId: pickup.id, reassigned: 'true' },
        })
        .catch(() => undefined);
    }

    await this.notifications.notifyUser({
      userId: agent.id,
      type: NotificationType.AGENT_ASSIGNED,
      title: isReassignment ? `Reassigned pickup ${pickup.pickupCode}` : `Assigned pickup ${pickup.pickupCode}`,
      body: `${pickup.addressSnapshot} (${pickup.timeWindowLabel})`,
      data: { pickupId: pickup.id },
    });

    await this.notifications.notifyUser({
      userId: pickup.customerId,
      type: NotificationType.AGENT_ASSIGNED,
      title: isReassignment ? `New agent assigned to ${pickup.pickupCode}` : `Agent assigned to ${pickup.pickupCode}`,
      body: `${agent.fullName} is assigned for ${pickup.timeWindowLabel}`,
      data: { pickupId: pickup.id },
    });

    await this.audit.log({
      actorId: adminId,
      action: isReassignment ? 'REASSIGN_PICKUP_AGENT' : 'ASSIGN_PICKUP_AGENT',
      entityType: 'pickups',
      entityId: pickup.id,
      metadata: {
        previousAgentId: previousAgentId ?? null,
        agentId: agent.id,
        reason,
      },
    });

    return updated;
  }

  async agentAccept(agentId: string, pickupId: string) {
    const pickup = await this.ensureAssignedAgent(agentId, pickupId);
    if (pickup.status !== PickupStatus.ASSIGNED) {
      throw new BadRequestException(`Pickup must be ASSIGNED to accept (was ${pickup.status})`);
    }
    const updated = await this.prisma.pickup.update({
      where: { id: pickupId },
      data: {
        status: PickupStatus.ACCEPTED,
        acceptedAt: new Date(),
        statusHistory: {
          create: {
            fromStatus: pickup.status,
            toStatus: PickupStatus.ACCEPTED,
            changedById: agentId,
            note: 'Agent accepted pickup',
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    await this.notifications.notifyUser({
      userId: pickup.customerId,
      type: NotificationType.PICKUP_ACCEPTED,
      title: `Pickup ${pickup.pickupCode} accepted`,
      body: 'Your pickup agent has accepted the request and will arrive in your time slot.',
      data: { pickupId: pickup.id },
    });

    await this.notifyAdmins(
      NotificationType.PICKUP_ACCEPTED,
      `Pickup ${pickup.pickupCode} accepted`,
      `${updated.assignedAgent?.fullName ?? 'Agent'} accepted pickup ${pickup.pickupCode}.`,
      { pickupId: pickup.id },
    );

    return updated;
  }

  async agentStart(agentId: string, pickupId: string) {
    const pickup = await this.ensureAssignedAgent(agentId, pickupId);
    if (
      pickup.status !== PickupStatus.ACCEPTED &&
      pickup.status !== PickupStatus.ASSIGNED
    ) {
      throw new BadRequestException(`Cannot start pickup in status ${pickup.status}`);
    }
    const updated = await this.prisma.pickup.update({
      where: { id: pickupId },
      data: {
        status: PickupStatus.IN_PROGRESS,
        startedAt: new Date(),
        statusHistory: {
          create: {
            fromStatus: pickup.status,
            toStatus: PickupStatus.IN_PROGRESS,
            changedById: agentId,
            note: 'Agent started doorstep pickup',
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    await this.notifications.notifyUser({
      userId: pickup.customerId,
      type: NotificationType.PICKUP_STARTED,
      title: `Pickup ${pickup.pickupCode} started`,
      body: 'Your pickup agent has arrived and started the doorstep collection.',
      data: { pickupId: pickup.id },
    });

    await this.notifyAdmins(
      NotificationType.PICKUP_STARTED,
      `Pickup ${pickup.pickupCode} in progress`,
      `${updated.assignedAgent?.fullName ?? 'Agent'} started pickup ${pickup.pickupCode}.`,
      { pickupId: pickup.id },
    );

    return updated;
  }

  async agentVerify(agentId: string, pickupId: string, dto: VerifyPickupDto) {
    const pickup = await this.ensureAssignedAgent(agentId, pickupId);
    if (
      pickup.status !== PickupStatus.IN_PROGRESS &&
      pickup.status !== PickupStatus.ACCEPTED &&
      pickup.status !== PickupStatus.VERIFIED
    ) {
      throw new BadRequestException(`Cannot verify pickup in status ${pickup.status}`);
    }

    const existingItems = await this.prisma.pickupItem.findMany({
      where: { pickupId },
    });
    const itemMap = new Map(existingItems.map((i) => [i.id, i]));

    let verifiedTotalWeightKg = 0;
    let finalAssessedValueInr = 0;

    await this.prisma.$transaction(async (tx) => {
      for (const itemDto of dto.items) {
        const existing = itemMap.get(itemDto.pickupItemId);
        if (!existing) {
          throw new BadRequestException(`Pickup item ${itemDto.pickupItemId} not found`);
        }
        const verifiedAmt =
          Math.round(existing.unitRateApplied * itemDto.verifiedWeightKg * 100) /
          100;
        verifiedTotalWeightKg += itemDto.verifiedWeightKg;
        finalAssessedValueInr += verifiedAmt;
        await tx.pickupItem.update({
          where: { id: existing.id },
          data: {
            verifiedWeightKg: itemDto.verifiedWeightKg,
            verifiedAmountInr: verifiedAmt,
            notes: itemDto.notes?.trim() ?? existing.notes,
          },
        });
      }

      await tx.pickup.update({
        where: { id: pickupId },
        data: {
          status: PickupStatus.VERIFIED,
          verifiedTotalWeightKg: Math.round(verifiedTotalWeightKg * 100) / 100,
          finalAssessedValueInr: Math.round(finalAssessedValueInr * 100) / 100,
          agentNotes: dto.agentNotes?.trim() ?? pickup.agentNotes,
          statusHistory: {
            create: {
              fromStatus: pickup.status,
              toStatus: PickupStatus.VERIFIED,
              changedById: agentId,
              note: `Verified ${Math.round(verifiedTotalWeightKg * 100) / 100} kg`,
            },
          },
        },
      });
    });

    return this.prisma.pickup.findUnique({
      where: { id: pickupId },
      include: PICKUP_DETAIL_INCLUDE,
    });
  }

  async agentComplete(agentId: string, pickupId: string) {
    const pickup = await this.ensureAssignedAgent(agentId, pickupId);
    if (
      pickup.status !== PickupStatus.VERIFIED &&
      pickup.status !== PickupStatus.IN_PROGRESS
    ) {
      throw new BadRequestException(`Cannot complete pickup in status ${pickup.status}`);
    }

    const updated = await this.prisma.pickup.update({
      where: { id: pickupId },
      data: {
        status: PickupStatus.COMPLETED,
        completedAt: new Date(),
        statusHistory: {
          create: {
            fromStatus: pickup.status,
            toStatus: PickupStatus.COMPLETED,
            changedById: agentId,
            note: 'Pickup completed',
          },
        },
      },
      include: PICKUP_DETAIL_INCLUDE,
    });

    await this.notifications.notifyUser({
      userId: pickup.customerId,
      type: NotificationType.PICKUP_COMPLETED,
      title: `Pickup ${pickup.pickupCode} completed`,
      body: 'Thank you for recycling with GoScrap! Rate your pickup experience.',
      data: { pickupId: pickup.id },
    });

    await this.notifyAdmins(
      NotificationType.PICKUP_COMPLETED,
      `Pickup ${pickup.pickupCode} completed`,
      `${updated.assignedAgent?.fullName ?? 'Agent'} completed pickup ${pickup.pickupCode}.`,
      { pickupId: pickup.id },
    );

    return updated;
  }

  async uploadPickupImage(
    userId: string,
    role: UserRole,
    pickupId: string,
    file: Express.Multer.File,
    category?: PickupImageCategory,
    caption?: string,
  ) {
    const pickup = await this.prisma.pickup.findUnique({ where: { id: pickupId } });
    if (!pickup) throw new NotFoundException('Pickup not found');

    if (
      role !== UserRole.ADMIN &&
      pickup.customerId !== userId &&
      pickup.assignedAgentId !== userId
    ) {
      throw new ForbiddenException('Not authorized to upload image for this pickup');
    }

    const resolvedCategory =
      category ??
      (role === UserRole.PICKUP_AGENT
        ? PickupImageCategory.AGENT_WASTE
        : PickupImageCategory.CUSTOMER_PICKUP);

    const bucket =
      resolvedCategory === PickupImageCategory.AGENT_WASTE
        ? 'waste-images'
        : 'pickup-images';

    const stored = await this.storage.saveFile(bucket, file);

    return this.prisma.pickupImage.create({
      data: {
        pickupId,
        uploadedById: userId,
        category: resolvedCategory,
        storageKey: stored.storageKey,
        url: stored.url,
        caption: caption?.trim() ?? null,
      },
    });
  }

  async submitReview(customerId: string, pickupId: string, dto: CreateReviewDto) {
    const pickup = await this.prisma.pickup.findUnique({ where: { id: pickupId } });
    if (!pickup) throw new NotFoundException('Pickup not found');
    if (pickup.customerId !== customerId) {
      throw new ForbiddenException('Only the customer can review this pickup');
    }
    if (pickup.status !== PickupStatus.COMPLETED) {
      throw new BadRequestException('You can review only completed pickups');
    }

    return this.prisma.review.upsert({
      where: { pickupId },
      update: { rating: dto.rating, comment: dto.comment?.trim() ?? null },
      create: {
        pickupId,
        customerId,
        agentId: pickup.assignedAgentId,
        rating: dto.rating,
        comment: dto.comment?.trim() ?? null,
      },
    });
  }

  async createComplaint(userId: string, role: UserRole, dto: CreateComplaintDto) {
    if (dto.pickupId) {
      const pickup = await this.prisma.pickup.findUnique({
        where: { id: dto.pickupId },
        select: { id: true, customerId: true, assignedAgentId: true },
      });
      if (!pickup) {
        throw new NotFoundException('Referenced pickup not found');
      }
      if (
        role !== UserRole.ADMIN &&
        pickup.customerId !== userId &&
        pickup.assignedAgentId !== userId
      ) {
        throw new ForbiddenException(
          'You can only link complaints to your own pickups',
        );
      }
    }

    const ticketCode = `TKT-${Math.floor(100000 + Math.random() * 900000)}`;
    const complaint = await this.prisma.complaint.create({
      data: {
        ticketCode,
        userId,
        pickupId: dto.pickupId ?? null,
        subject: dto.subject.trim(),
        description: dto.description.trim(),
      },
    });

    const admins = await this.prisma.user.findMany({
      where: { role: UserRole.ADMIN, isActive: true },
      select: { id: true },
    });
    for (const admin of admins) {
      await this.notifications.notifyUser({
        userId: admin.id,
        type: NotificationType.COMPLAINT_UPDATED,
        title: `New support ticket ${complaint.ticketCode}`,
        body: complaint.subject.slice(0, 120),
        data: { complaintId: complaint.id },
      });
    }

    return complaint;
  }

  listMyComplaints(userId: string) {
    return this.prisma.complaint.findMany({
      where: { userId },
      orderBy: { createdAt: 'desc' },
    });
  }

  listAllComplaints() {
    return this.prisma.complaint.findMany({
      orderBy: { createdAt: 'desc' },
      include: {
        user: { select: { id: true, fullName: true, email: true, role: true } },
        pickup: { select: { id: true, pickupCode: true, status: true } },
      },
    });
  }

  async resolveComplaint(
    adminId: string,
    complaintId: string,
    dto: ResolveComplaintDto,
  ) {
    const complaint = await this.prisma.complaint.findUnique({
      where: { id: complaintId },
    });
    if (!complaint) throw new NotFoundException('Complaint not found');

    const status = dto.status ?? 'RESOLVED';
    const updated = await this.prisma.complaint.update({
      where: { id: complaintId },
      data: {
        status,
        adminResolution: dto.adminResolution.trim(),
        resolvedById: adminId,
        resolvedAt: status === 'RESOLVED' || status === 'CLOSED' ? new Date() : null,
      },
    });

    await this.notifications.notifyUser({
      userId: complaint.userId,
      type: NotificationType.COMPLAINT_UPDATED,
      title: `Ticket ${complaint.ticketCode} ${status}`,
      body: dto.adminResolution.trim().slice(0, 120),
      data: { complaintId: complaint.id },
    });

    await this.audit.log({
      actorId: adminId,
      action: 'RESOLVE_COMPLAINT',
      entityType: 'complaints',
      entityId: complaint.id,
      metadata: { status },
    });

    return updated;
  }

  private async ensureAssignedAgent(agentId: string, pickupId: string) {
    const pickup = await this.prisma.pickup.findUnique({ where: { id: pickupId } });
    if (!pickup) throw new NotFoundException('Pickup not found');
    if (pickup.assignedAgentId !== agentId) {
      throw new ForbiddenException('Pickup is not assigned to this agent');
    }
    return pickup;
  }

  private async notifyAdmins(
    type: NotificationType,
    title: string,
    body: string,
    data: Record<string, string>,
  ) {
    const admins = await this.prisma.user
      .findMany({
        where: { role: UserRole.ADMIN, isActive: true },
        select: { id: true },
      })
      .catch(() => []);
    for (const admin of admins) {
      await this.notifications
        .notifyUser({ userId: admin.id, type, title, body, data })
        .catch(() => undefined);
    }
  }
}
