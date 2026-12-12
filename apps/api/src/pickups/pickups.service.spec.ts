import {
  BadRequestException,
  ForbiddenException,
  NotFoundException,
} from '@nestjs/common';
import { PickupStatus, UserRole } from '@prisma/client';
import { PickupsService } from './pickups.service';

describe('PickupsService Security & Ownership', () => {
  const mockPrisma = {
    pickup: {
      findUnique: jest.fn(),
      update: jest.fn(),
    },
    complaint: {
      create: jest.fn(),
    },
    user: {
      findMany: jest.fn(),
    },
  } as any;

  const mockCatalog = { resolveRate: jest.fn() } as any;
  const mockNotifications = { notifyUser: jest.fn() } as any;
  const mockChat = { getOrCreatePickupConversation: jest.fn() } as any;
  const mockAudit = { log: jest.fn() } as any;
  const mockStorage = { saveFile: jest.fn() } as any;

  const service = new PickupsService(
    mockPrisma,
    mockCatalog,
    mockNotifications,
    mockChat,
    mockAudit,
    mockStorage,
  );

  beforeEach(() => {
    jest.clearAllMocks();
  });

  it('rejects complaint linked to non-existent pickupId with NotFoundException', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue(null);

    await expect(
      service.createComplaint('cust-1', UserRole.CUSTOMER, {
        pickupId: 'missing-pickup',
        subject: 'Delay',
        description: 'Agent delayed',
      }),
    ).rejects.toThrow(NotFoundException);
    expect(mockPrisma.complaint.create).not.toHaveBeenCalled();
  });

  it('rejects complaint linked to another customer pickup with ForbiddenException', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue({
      id: 'pickup-2',
      customerId: 'cust-2',
      assignedAgentId: 'agent-1',
    });

    await expect(
      service.createComplaint('cust-1', UserRole.CUSTOMER, {
        pickupId: 'pickup-2',
        subject: 'Tamper',
        description: 'Attempt link to someone else pickup',
      }),
    ).rejects.toThrow(ForbiddenException);
    expect(mockPrisma.complaint.create).not.toHaveBeenCalled();
  });

  it('allows customer to file complaint linked to own pickup', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue({
      id: 'pickup-1',
      customerId: 'cust-1',
      assignedAgentId: 'agent-1',
    });
    mockPrisma.complaint.create.mockResolvedValue({
      id: 'comp-1',
      ticketCode: 'TKT-123456',
      userId: 'cust-1',
      pickupId: 'pickup-1',
      subject: 'Weight question',
    });
    mockPrisma.user.findMany.mockResolvedValue([{ id: 'admin-1' }]);

    const result = await service.createComplaint('cust-1', UserRole.CUSTOMER, {
      pickupId: 'pickup-1',
      subject: 'Weight question',
      description: 'Please verify final weight',
    });

    expect(result.pickupId).toBe('pickup-1');
    expect(mockNotifications.notifyUser).toHaveBeenCalledTimes(1);
  });

  it('blocks unrelated user from viewing another customer pickup detail', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue({
      id: 'pickup-9',
      customerId: 'cust-2',
      assignedAgentId: 'agent-2',
    });

    await expect(
      service.getPickupDetail('cust-1', UserRole.CUSTOMER, 'pickup-9'),
    ).rejects.toThrow(ForbiddenException);
  });

  it('blocks wrong agent from accepting another agent pickup', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue({
      id: 'pickup-9',
      customerId: 'cust-2',
      assignedAgentId: 'agent-2',
      status: PickupStatus.ASSIGNED,
    });

    await expect(
      service.agentAccept('agent-1', 'pickup-9'),
    ).rejects.toThrow(ForbiddenException);
  });

  it('rejects agentComplete when pickup is still PENDING', async () => {
    mockPrisma.pickup.findUnique.mockResolvedValue({
      id: 'pickup-9',
      customerId: 'cust-2',
      assignedAgentId: 'agent-1',
      status: PickupStatus.PENDING,
    });

    await expect(
      service.agentComplete('agent-1', 'pickup-9'),
    ).rejects.toThrow(BadRequestException);
  });
});
