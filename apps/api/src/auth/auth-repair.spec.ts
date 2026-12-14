import { BadRequestException, ForbiddenException } from '@nestjs/common';
import { OtpPurpose, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { AuthService } from './auth.service';
import { EmailService } from './email.service';

jest.setTimeout(15000);

describe('AuthService Repair Regressions (OTP, Pending Agent, Username Admin)', () => {
  const mockJwt = {
    signAsync: jest.fn().mockResolvedValue('jwt-token'),
  } as any;
  const mockConfig = {
    get: jest.fn((_: string, fallback: string) => fallback),
  } as any;
  const mockStorage = {} as any;

  it('register() creates active CUSTOMER directly with isEmailVerified=false when REGISTRATION_OTP_REQUIRED=false', async () => {
    const prisma: any = {
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockImplementation(async ({ data }: any) => ({
          id: 'cust-p1',
          goScrapId: 'GS-100010',
          ...data,
          createdAt: new Date(),
        })),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
      },
      refreshToken: { create: jest.fn() },
    };
    const emailService = {
      sendOtpEmail: jest.fn(),
    } as unknown as EmailService;

    const service = new AuthService(
      prisma,
      mockJwt,
      mockConfig,
      emailService,
      mockStorage,
    );

    const res: any = await service.register({
      email: 'phase1@goscrap.in',
      fullName: 'Phase One Customer',
      phone: '+919876543210',
      password: 'Password@123',
      confirmPassword: 'Password@123',
    });

    expect(res.requiresOtpVerification).toBe(false);
    expect(res.accessToken).toBe('jwt-token');
    expect(res.user.role).toBe(UserRole.CUSTOMER);
    expect(res.user.isEmailVerified).toBe(false);
    expect(emailService.sendOtpEmail).not.toHaveBeenCalled();
  });

  it('register() validates confirmPassword and delegates to OTP when REGISTRATION_OTP_REQUIRED=true', async () => {
    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockResolvedValue(null),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
        create: jest.fn().mockResolvedValue({ id: 'otp-1' }),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn(),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
      },
    };
    const emailService = {
      sendOtpEmail: jest.fn().mockResolvedValue(undefined),
    } as unknown as EmailService;

    const otpRequiredConfig = {
      get: jest.fn((key: string, fallback: string) =>
        key === 'REGISTRATION_OTP_REQUIRED' ? 'true' : fallback,
      ),
    } as any;

    const service = new AuthService(
      prisma,
      mockJwt,
      otpRequiredConfig,
      emailService,
      mockStorage,
    );

    await expect(
      service.register({
        email: 'new@goscrap.in',
        fullName: 'New Cust',
        phone: '+919876543210',
        password: 'Password@123',
        confirmPassword: 'Mismatch@123',
      }),
    ).rejects.toThrow(BadRequestException);

    const res = await service.register(
      {
        email: 'new@goscrap.in',
        fullName: 'New Cust',
        phone: '+919876543210',
        password: 'Password@123',
        confirmPassword: 'Password@123',
      },
      '10.0.0.1',
    );

    expect(res.requiresOtpVerification).toBe(true);
    expect(prisma.user.create).not.toHaveBeenCalled();
    expect(emailService.sendOtpEmail).toHaveBeenCalledWith(
      expect.objectContaining({ purpose: OtpPurpose.REGISTER }),
    );
  });

  it('login() returns explicit approval/rejection messages for pending or rejected Agents and blocks unverified customers', async () => {
    const prisma: any = {
      user: { findUnique: jest.fn().mockResolvedValue(null) },
      agentRegistrationRequest: { findFirst: jest.fn() },
    };
    const service = new AuthService(
      prisma,
      mockJwt,
      mockConfig,
      {} as EmailService,
      mockStorage,
    );

    prisma.agentRegistrationRequest.findFirst.mockResolvedValueOnce({
      status: 'PENDING',
    });
    await expect(
      service.login({ email: 'pending@goscrap.in', password: 'Password@123' }),
    ).rejects.toThrow('Your Agent registration is awaiting Admin approval.');

    prisma.agentRegistrationRequest.findFirst.mockResolvedValueOnce({
      status: 'REJECTED',
    });
    await expect(
      service.login({ email: 'rejected@goscrap.in', password: 'Password@123' }),
    ).rejects.toThrow(
      'Your Agent registration request was not approved. Please contact the administrator.',
    );

    const otpRequiredConfig = {
      get: jest.fn((key: string, fallback: string) =>
        key === 'REGISTRATION_OTP_REQUIRED' ? 'true' : fallback,
      ),
    } as any;
    const otpService = new AuthService(
      prisma,
      mockJwt,
      otpRequiredConfig,
      {} as EmailService,
      mockStorage,
    );

    const hash = await bcrypt.hash('Password@123', 4);
    prisma.user.findUnique.mockResolvedValueOnce({
      id: 'u-unverified',
      email: 'u@goscrap.in',
      passwordHash: hash,
      role: UserRole.CUSTOMER,
      isActive: true,
      isEmailVerified: false,
    });
    await expect(
      otpService.login({ email: 'u@goscrap.in', password: 'Password@123' }),
    ).rejects.toThrow(ForbiddenException);

    // In Phase 1 (REGISTRATION_OTP_REQUIRED=false), unverified customer can log in
    prisma.user.findUnique.mockResolvedValueOnce({
      id: 'u-phase1',
      email: 'p1@goscrap.in',
      fullName: 'Phase 1',
      goScrapId: 'GS-100011',
      passwordHash: hash,
      role: UserRole.CUSTOMER,
      isActive: true,
      isEmailVerified: false,
    });
    prisma.user.update = jest.fn().mockResolvedValue({
      id: 'u-phase1',
      email: 'p1@goscrap.in',
      fullName: 'Phase 1',
      goScrapId: 'GS-100011',
      role: UserRole.CUSTOMER,
      isActive: true,
      isEmailVerified: false,
    });
    prisma.refreshToken = { create: jest.fn() };
    const p1Res = await service.login({ email: 'p1@goscrap.in', password: 'Password@123' });
    expect(p1Res.accessToken).toBe('jwt-token');
    expect(p1Res.user.isEmailVerified).toBe(false);
  });

  it('adminLogin() authenticates ADMIN by username (Nithu) and issues JWT', async () => {
    const hash = await bcrypt.hash('OwnerSuppliedTestPass!', 4);
    const prisma: any = {
      user: {
        findFirst: jest.fn().mockResolvedValue({
          id: 'adm-1',
          goScrapId: 'GS-100001',
          username: 'Nithu',
          email: 'admin@goscrap.in',
          fullName: 'GoScrap Admin',
          passwordHash: hash,
          role: UserRole.ADMIN,
          isActive: true,
          isEmailVerified: true,
        }),
        update: jest.fn().mockResolvedValue({
          id: 'adm-1',
          goScrapId: 'GS-100001',
          username: 'Nithu',
          email: 'admin@goscrap.in',
          fullName: 'GoScrap Admin',
          role: UserRole.ADMIN,
          isActive: true,
          isEmailVerified: true,
        }),
      },
      refreshToken: { create: jest.fn() },
    };

    const service = new AuthService(
      prisma,
      mockJwt,
      mockConfig,
      {} as EmailService,
      mockStorage,
    );
    const out = await service.adminLogin({
      username: 'Nithu',
      password: 'OwnerSuppliedTestPass!',
    });

    expect(out.accessToken).toBe('jwt-token');
    expect(out.user.role).toBe(UserRole.ADMIN);
  });

  it('sendOtp() rejects invalid mobile numbers on REGISTER and AuthController.resendOtp delegates cleanly', async () => {
    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockResolvedValue(null),
      },
      user: { findUnique: jest.fn().mockResolvedValue(null) },
      agentRegistrationRequest: { findFirst: jest.fn().mockResolvedValue(null) },
    };
    const emailService = {
      sendOtpEmail: jest.fn(),
    } as unknown as EmailService;

    const otpRequiredConfig = {
      get: jest.fn((key: string, fallback: string) =>
        key === 'REGISTRATION_OTP_REQUIRED' ? 'true' : fallback,
      ),
    } as any;

    const service = new AuthService(
      prisma,
      mockJwt,
      otpRequiredConfig,
      emailService,
      mockStorage,
    );

    await expect(
      service.sendOtp({
        email: 'badphone@goscrap.in',
        purpose: OtpPurpose.REGISTER,
        fullName: 'Bad Phone User',
        phone: '123',
      }),
    ).rejects.toThrow(BadRequestException);
    expect(emailService.sendOtpEmail).not.toHaveBeenCalled();

    const { AuthController } = await import('./auth.controller');
    const mockAuthService = { sendOtp: jest.fn().mockResolvedValue({ ok: true }) };
    const controller = new AuthController(mockAuthService as any);
    const dto = { email: 'cust@goscrap.in', purpose: OtpPurpose.REGISTER, fullName: 'Cust' };
    await controller.resendOtp(dto, { headers: {}, ip: '127.0.0.1' } as any);
    expect(mockAuthService.sendOtp).toHaveBeenCalledWith(dto, '127.0.0.1');
  });

  it('sendOtp() uses OTP_EXPIRY_MINUTES and OTP_MAX_ATTEMPTS env configuration', async () => {
    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockResolvedValue(null),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
        create: jest.fn().mockResolvedValue({ id: 'otp-env' }),
      },
      user: { findUnique: jest.fn().mockResolvedValue(null) },
      agentRegistrationRequest: { findFirst: jest.fn().mockResolvedValue(null) },
    };
    const emailService = {
      sendOtpEmail: jest.fn().mockResolvedValue(undefined),
    } as unknown as EmailService;
    const envConfig = {
      get: jest.fn((key: string, fallback: string) => {
        if (key === 'OTP_EXPIRY_MINUTES') return '5';
        if (key === 'OTP_MAX_ATTEMPTS') return '5';
        return fallback;
      }),
    } as any;

    const service = new AuthService(
      prisma,
      mockJwt,
      envConfig,
      emailService,
      mockStorage,
    );
    const res = await service.sendOtp({
      email: 'envcheck@goscrap.in',
      purpose: OtpPurpose.REGISTER,
      fullName: 'Env User',
      phone: '+919876543210',
    });

    expect(res.expiresInSeconds).toBe(300);
    expect(prisma.emailOtp.create).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ maxAttempts: 5 }),
      }),
    );
  });
});
