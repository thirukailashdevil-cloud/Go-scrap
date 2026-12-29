import {
  BadRequestException,
  ConflictException,
  NotFoundException,
} from '@nestjs/common';
import {
  AgentRequestStatus,
  NotificationType,
  OtpPurpose,
  UserRole,
} from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { AgentRegistrationService } from './agent-registration.service';

describe('AgentRegistrationService Onboarding & Approval', () => {
  const mockJwt = {
    verifyAsync: jest.fn(),
  } as any;
  const mockConfig = {
    get: jest.fn((_: string, fallback: string) => fallback),
  } as any;
  const mockNotifications = {
    notifyUser: jest.fn().mockResolvedValue({ id: 'notif-1' }),
  } as any;
  const mockAudit = { log: jest.fn() } as any;
  const mockEmailService = {
    sendAgentDecisionEmail: jest.fn().mockResolvedValue(undefined),
  } as any;
  const mockChatService = {
    emitToUser: jest.fn(),
  } as any;
  const mockStorage = {
    savePrivateFile: jest.fn().mockResolvedValue({
      storageKey: 'agent-kyc/aadhaar/test.jpg',
      mimeType: 'image/jpeg',
      sizeBytes: 1024,
    }),
    createSignedUrl: jest
      .fn()
      .mockResolvedValue('https://signed.example.com/doc?token=short'),
  } as any;

  function makeService(prismaMock: any) {
    return new AgentRegistrationService(
      prismaMock,
      mockJwt,
      mockConfig,
      mockNotifications,
      mockAudit,
      mockEmailService,
      mockChatService,
      mockStorage,
    );
  }

  beforeEach(() => {
    jest.clearAllMocks();
  });

  it('requires Email OTP verification before creating a PENDING agent request when REGISTRATION_OTP_REQUIRED=true', async () => {
    const prisma: any = {
      user: { findUnique: jest.fn().mockResolvedValue(null) },
      agentRegistrationRequest: { findFirst: jest.fn().mockResolvedValue(null) },
    };
    const otpConfig = {
      get: jest.fn((key: string, fallback: string) =>
        key === 'REGISTRATION_OTP_REQUIRED' ? 'true' : fallback,
      ),
    } as any;
    const service = new AgentRegistrationService(
      prisma,
      mockJwt,
      otpConfig,
      mockNotifications,
      mockAudit,
      mockEmailService,
      mockChatService,
      mockStorage,
    );

    await expect(
      service.submitRequest({
        fullName: 'Ramesh Agent',
        email: 'ramesh@example.com',
        phone: '+919876543210',
        password: 'Password@123',
      }),
    ).rejects.toThrow(BadRequestException);
  });

  it('allows Phase 1 PENDING agent request without OTP when REGISTRATION_OTP_REQUIRED=false (emailVerified=false)', async () => {
    const prisma: any = {
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        findMany: jest.fn().mockResolvedValue([{ id: 'admin-1' }]),
        create: jest.fn(),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockImplementation(async ({ data }: any) => ({
          id: 'req-p1',
          ...data,
          submittedAt: new Date('2026-12-14T10:00:00Z'),
          createdAt: new Date('2026-12-14T10:00:00Z'),
          updatedAt: new Date('2026-12-14T10:00:00Z'),
        })),
      },
    };

    const service = makeService(prisma);
    const created = await service.submitRequest({
      fullName: 'Phase One Agent',
      email: 'phase1-agent@example.com',
      phone: '+919876543210',
      password: 'Password@123',
      confirmPassword: 'Password@123',
      applicationDetails: 'Cargo van • South Chennai',
    });

    expect(created.status).toBe(AgentRequestStatus.PENDING);
    expect(created.emailVerified).toBe(false);
    expect(prisma.user.create).not.toHaveBeenCalled();
    expect(mockNotifications.notifyUser).toHaveBeenCalledWith(
      expect.objectContaining({
        userId: 'admin-1',
        type: NotificationType.AGENT_REGISTRATION_REQUEST,
      }),
    );
  });

  it('creates PENDING agent request, never creates User yet, and notifies active Admins via DB + FCM + Socket.IO', async () => {
    const prisma: any = {
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        findMany: jest.fn().mockResolvedValue([{ id: 'admin-1' }]),
        create: jest.fn(),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockImplementation(async ({ data }: any) => ({
          id: 'req-1',
          ...data,
          submittedAt: new Date('2026-12-12T16:00:00Z'),
          createdAt: new Date('2026-12-12T16:00:00Z'),
          updatedAt: new Date('2026-12-12T16:00:00Z'),
        })),
      },
      emailOtp: {
        findFirst: jest.fn().mockResolvedValue({
          id: 'otp-1',
          email: 'ramesh@example.com',
          purpose: OtpPurpose.AGENT_REGISTER,
          usedAt: new Date(),
        }),
      },
    };
    mockJwt.verifyAsync.mockResolvedValue({
      sub: 'ramesh@example.com',
      purpose: 'AGENT_REGISTER',
      otpId: 'otp-1',
    });

    const service = makeService(prisma);
    const created = await service.submitRequest({
      fullName: 'Ramesh Agent',
      email: 'ramesh@example.com',
      phone: '+919876543210',
      password: 'Password@123',
      confirmPassword: 'Password@123',
      applicationDetails: 'North Chennai EV van',
      verificationToken: 'signed-otp-proof',
    });

    expect(created.status).toBe(AgentRequestStatus.PENDING);
    expect(created.emailVerified).toBe(true);
    expect((created as any).passwordHash).toBeUndefined();
    expect(prisma.user.create).not.toHaveBeenCalled();
    expect(mockNotifications.notifyUser).toHaveBeenCalledWith(
      expect.objectContaining({
        userId: 'admin-1',
        type: NotificationType.AGENT_REGISTRATION_REQUEST,
      }),
    );
    expect(mockChatService.emitToUser).toHaveBeenCalledWith(
      'admin-1',
      'agent_request_created',
      expect.objectContaining({ id: 'req-1' }),
    );
  });

  it('approves PENDING request atomically, creates PICKUP_AGENT user, clears temporary hash, and rejects double approval', async () => {
    const hash = await bcrypt.hash('Password@123', 4);
    let currentStatus: AgentRequestStatus = AgentRequestStatus.PENDING;

    const tx: any = {
      agentRegistrationRequest: {
        findUnique: jest.fn(async () => ({
          id: 'req-1',
          fullName: 'Ramesh Agent',
          email: 'ramesh@example.com',
          phone: '+919876543210',
          passwordHash: hash,
          emailVerified: true,
          status: currentStatus,
        })),
        updateMany: jest.fn(async ({ where }: any) => {
          const allowed = where.status?.in ?? [where.status];
          if (!allowed.includes(currentStatus)) return { count: 0 };
          currentStatus = AgentRequestStatus.APPROVED;
          return { count: 1 };
        }),
        update: jest.fn(async ({ data }: any) => ({
          id: 'req-1',
          fullName: 'Ramesh Agent',
          email: 'ramesh@example.com',
          phone: '+919876543210',
          status: AgentRequestStatus.APPROVED,
          emailVerified: true,
          createdUserId: data.createdUserId,
          reviewedById: 'admin-1',
          submittedAt: new Date(),
          reviewedAt: new Date(),
          createdAt: new Date(),
          updatedAt: new Date(),
        })),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({
          id: 'agent-user-1',
          goScrapId: 'GS-100009',
          email: 'ramesh@example.com',
          fullName: 'Ramesh Agent',
          phone: '+919876543210',
          role: UserRole.PICKUP_AGENT,
          isActive: true,
          isEmailVerified: true,
          createdAt: new Date(),
        }),
      },
      auditLog: { create: jest.fn() },
    };

    const prisma: any = {
      $transaction: jest.fn(async (fn: any) => fn(tx)),
    };

    const service = makeService(prisma);
    const res = await service.approveRequest('admin-1', 'req-1');

    expect(res.agentUser.role).toBe(UserRole.PICKUP_AGENT);
    expect(res.agentUser.goScrapId).toBe('GS-100009');
    expect(tx.agentRegistrationRequest.update).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ passwordHash: null }),
      }),
    );

    await expect(service.approveRequest('admin-1', 'req-1')).rejects.toThrow(
      ConflictException,
    );
  });

  it('rejects PENDING request with required reason without creating a User', async () => {
    const tx: any = {
      agentRegistrationRequest: {
        findUnique: jest
          .fn()
          .mockResolvedValueOnce({
            id: 'req-2',
            email: 'rej@example.com',
            fullName: 'Rejected Applicant',
            status: AgentRequestStatus.PENDING,
          })
          .mockResolvedValueOnce(null),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        findUniqueOrThrow: jest.fn().mockResolvedValue({
          id: 'req-2',
          email: 'rej@example.com',
          fullName: 'Rejected Applicant',
          phone: '+919999999999',
          status: AgentRequestStatus.REJECTED,
          rejectionReason: 'Invalid documents',
          emailVerified: true,
          submittedAt: new Date(),
          reviewedAt: new Date(),
          createdAt: new Date(),
          updatedAt: new Date(),
        }),
      },
      auditLog: { create: jest.fn() },
      user: { create: jest.fn() },
    };
    const prisma: any = {
      $transaction: jest.fn(async (fn: any) => fn(tx)),
    };

    const service = makeService(prisma);
    const rejected = await service.rejectRequest(
      'admin-1',
      'req-2',
      'Invalid documents',
    );
    expect(rejected.status).toBe(AgentRequestStatus.REJECTED);
    expect(rejected.rejectionReason).toBe('Invalid documents');
    expect(tx.user.create).not.toHaveBeenCalled();

    await expect(
      service.rejectRequest('admin-1', 'missing-id', 'ok reason'),
    ).rejects.toBeInstanceOf(NotFoundException);
  });

  it('approves Phase 1 PENDING agent request (emailVerified=false) when REGISTRATION_OTP_REQUIRED=false', async () => {
    const hash = await bcrypt.hash('Password@123', 4);
    const tx: any = {
      agentRegistrationRequest: {
        findUnique: jest.fn(async () => ({
          id: 'req-p1',
          fullName: 'Phase 1 Agent',
          email: 'p1agent@example.com',
          phone: '+919876543210',
          passwordHash: hash,
          emailVerified: false,
          status: AgentRequestStatus.PENDING,
        })),
        updateMany: jest.fn(async () => ({ count: 1 })),
        update: jest.fn(async ({ data }: any) => ({
          id: 'req-p1',
          fullName: 'Phase 1 Agent',
          email: 'p1agent@example.com',
          phone: '+919876543210',
          emailVerified: false,
          status: AgentRequestStatus.APPROVED,
          createdUserId: data.createdUserId,
          reviewedById: 'admin-1',
          submittedAt: new Date(),
          createdAt: new Date(),
          updatedAt: new Date(),
        })),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn(async ({ data }: any) => ({
          id: 'agent-p1',
          goScrapId: 'GS-100012',
          ...data,
          createdAt: new Date(),
        })),
      },
      auditLog: { create: jest.fn() },
    };
    const prisma: any = { $transaction: jest.fn(async (cb: any) => cb(tx)) };
    const service = makeService(prisma);
    const res = await service.approveRequest('admin-1', 'req-p1');
    expect(res.agentUser.role).toBe(UserRole.PICKUP_AGENT);
    expect(res.agentUser.isEmailVerified).toBe(false);
    expect(mockNotifications.notifyUser).toHaveBeenCalledWith(
      expect.objectContaining({
        userId: 'agent-p1',
        title: 'Welcome to GoScrap!',
        body: 'Your GoScrap Agent account has been created successfully. Welcome to GoScrap! You can now log in and start receiving pickup assignments.',
      }),
    );
  });

  it('masks Aadhaar numbers and returns short-lived signed document URLs', async () => {
    const prisma: any = {
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        findMany: jest.fn().mockResolvedValue([]),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
        findUnique: jest.fn().mockResolvedValue({
          id: 'req-kyc',
          aadhaarMasked: 'XXXX-XXXX-9012',
          profilePhotoKey: 'agent-kyc/profile/p.jpg',
          aadhaarDocKey: 'agent-kyc/aadhaar/a.jpg',
          panDocKey: null,
          drivingLicenseDocKey: null,
        }),
        create: jest.fn().mockImplementation(async ({ data }: any) => ({
          id: 'req-kyc',
          ...data,
          submittedAt: new Date(),
          createdAt: new Date(),
          updatedAt: new Date(),
        })),
      },
    };
    const service = makeService(prisma);
    const created = await service.submitRequest({
      fullName: 'KYC Applicant',
      email: 'kyc@example.com',
      phone: '+919876543211',
      password: 'Password@123',
      aadhaarNumber: '1234 5678 9012',
      aadhaarDocKey: 'agent-kyc/aadhaar/a.jpg',
    });
    expect(created.aadhaarMasked).toBe('XXXX-XXXX-9012');
    expect((created as any).aadhaarNumber).toBeUndefined();

    const signed = await service.getSignedDocumentUrls('req-kyc');
    expect(signed.expiresInSeconds).toBe(300);
    expect(signed.aadhaarDocUrl).toContain('signed.example.com');
    expect(signed.panDocUrl).toBeNull();
  });
});
