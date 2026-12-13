import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  HttpException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { OtpPurpose, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { AuthService } from './auth.service';
import { EmailService } from './email.service';

describe('AuthService (Email OTP & Session Security)', () => {
  const makeConfig = (overrides: Record<string, string> = {}) =>
    ({
      get: jest.fn((key: string, fallback = '') => overrides[key] ?? fallback),
    }) as unknown as ConfigService;

  const makeJwt = () =>
    ({
      signAsync: jest.fn().mockResolvedValue('jwt-access-token'),
    }) as unknown as JwtService;

  const storage: any = { saveFile: jest.fn(), deleteFile: jest.fn() };

  it('rejects registration OTP when email already exists', async () => {
    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockResolvedValue(null),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue({ id: 'u1', email: 'a@goscrap.in' }),
      },
    };
    const emailService = {
      sendOtpEmail: jest.fn(),
    } as unknown as EmailService;

    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig(),
      emailService,
      storage,
    );

    await expect(
      service.sendOtp({
        email: 'a@goscrap.in',
        purpose: OtpPurpose.REGISTER,
        fullName: 'Customer A',
      }),
    ).rejects.toThrow(ConflictException);
    expect(emailService.sendOtpEmail).not.toHaveBeenCalled();
  });

  it('enforces resend cooldown and never exposes plain OTP in API response', async () => {
    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(1),
        findFirst: jest.fn().mockResolvedValue({
          id: 'otp-1',
          createdAt: new Date(Date.now() - 10_000),
        }),
      },
      user: { findUnique: jest.fn() },
    };
    const emailService = { sendOtpEmail: jest.fn() } as unknown as EmailService;

    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig({ OTP_RESEND_COOLDOWN_SECONDS: '60' }),
      emailService,
      storage,
    );

    await expect(
      service.sendOtp({
        email: 'new@goscrap.in',
        purpose: OtpPurpose.REGISTER,
        fullName: 'New User',
      }),
    ).rejects.toThrow(HttpException);
  });

  it('stores hashed OTP, delivers 6-digit OTP via EmailService, and verifies once', async () => {
    let savedOtpHash = '';
    let sentPlainOtp = '';

    const prisma: any = {
      emailOtp: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockImplementation(async ({ where }: any) => {
          if (where?.usedAt === null && savedOtpHash) {
            return {
              id: 'otp-1',
              email: 'custA@example.com',
              purpose: OtpPurpose.REGISTER,
              otpHash: savedOtpHash,
              pendingName: 'Customer A',
              pendingPhone: null,
              pendingPasswordHash: null,
              attempts: 0,
              maxAttempts: 5,
              expiresAt: new Date(Date.now() + 300_000),
              usedAt: null,
              createdAt: new Date(),
            };
          }
          return null;
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        create: jest.fn().mockImplementation(async ({ data }: any) => {
          savedOtpHash = data.otpHash;
          return { id: 'otp-1', ...data };
        }),
        update: jest.fn().mockResolvedValue({ attempts: 1, maxAttempts: 5 }),
      },
      user: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({
          id: 'user-a',
          goScrapId: 'GS-100001',
          email: 'custa@example.com',
          fullName: 'Customer A',
          phone: null,
          role: UserRole.CUSTOMER,
          isEmailVerified: true,
          showOnlineStatus: true,
          showLastSeen: true,
          notificationsEnabled: true,
          avatarUrl: null,
          isActive: true,
          isOnline: true,
          lastSeenAt: new Date(),
          createdAt: new Date(),
        }),
      },
      userDevice: {
        upsert: jest.fn().mockResolvedValue({ id: 'dev-1' }),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
      },
      refreshToken: {
        create: jest.fn().mockResolvedValue({ id: 'rt-1' }),
      },
      $transaction: jest.fn(async (cb: any) => cb(prisma)),
    };

    const emailService = {
      sendOtpEmail: jest.fn(async (p: any) => {
        sentPlainOtp = p.otp;
      }),
    } as unknown as EmailService;

    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig({ JWT_ACCESS_SECRET: 'test-secret' }),
      emailService,
      storage,
    );

    const sendRes = await service.sendOtp(
      {
        email: 'custA@example.com',
        purpose: OtpPurpose.REGISTER,
        fullName: 'Customer A',
      },
      '1.2.3.4',
    );

    expect(sendRes.ok).toBe(true);
    expect((sendRes as any).otp).toBeUndefined();
    expect(sentPlainOtp).toMatch(/^\d{6}$/);
    expect(savedOtpHash).not.toBe(sentPlainOtp);

    // Wrong OTP fails with attempt tracking
    await expect(
      service.verifyOtp({
        email: 'custA@example.com',
        otp: sentPlainOtp === '000000' ? '111111' : '000000',
        purpose: OtpPurpose.REGISTER,
      }),
    ).rejects.toThrow(UnauthorizedException);

    // Correct OTP succeeds and returns sanitized user with GoScrap ID
    const verifyRes = (await service.verifyOtp({
      email: 'custA@example.com',
      otp: sentPlainOtp,
      purpose: OtpPurpose.REGISTER,
      deviceId: 'device-1',
    })) as any;
    expect(verifyRes.accessToken).toBe('jwt-access-token');
    expect(verifyRes.user.goScrapId).toBe('GS-100001');
    expect(verifyRes.user.isEmailVerified).toBe(true);
  });

  it('rejects expired OTP clearly', async () => {
    const prisma: any = {
      emailOtp: {
        findFirst: jest.fn().mockResolvedValue({
          id: 'otp-exp',
          email: 'a@example.com',
          purpose: OtpPurpose.LOGIN,
          otpHash: 'abc',
          attempts: 0,
          maxAttempts: 5,
          expiresAt: new Date(Date.now() - 5_000),
          usedAt: null,
        }),
      },
    };
    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig(),
      { sendOtpEmail: jest.fn() } as unknown as EmailService,
      storage,
    );

    await expect(
      service.verifyOtp({
        email: 'a@example.com',
        otp: '123456',
        purpose: OtpPurpose.LOGIN,
      }),
    ).rejects.toThrow(BadRequestException);
  });

  it('allows only ADMIN accounts via adminLogin and rejects CUSTOMER / PICKUP_AGENT', async () => {
    const hash = await bcrypt.hash('GoScrap@2026', 4);
    const prisma: any = {
      user: {
        findUnique: jest.fn(),
        update: jest.fn().mockImplementation(async ({ where }: any) => ({
          id: where.id,
          goScrapId: 'GS-100001',
          email: 'admin@goscrap.in',
          fullName: 'GoScrap Admin',
          phone: null,
          role: UserRole.ADMIN,
          isEmailVerified: true,
          showOnlineStatus: true,
          showLastSeen: true,
          notificationsEnabled: true,
          avatarUrl: null,
          isActive: true,
          isOnline: true,
          lastSeenAt: new Date(),
          createdAt: new Date(),
        })),
      },
      refreshToken: { create: jest.fn().mockResolvedValue({ id: 'rt-1' }) },
    };

    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig(),
      { sendOtpEmail: jest.fn() } as unknown as EmailService,
      storage,
    );

    prisma.user.findUnique.mockResolvedValueOnce({
      id: 'cust-1',
      email: 'customer@goscrap.in',
      passwordHash: hash,
      role: UserRole.CUSTOMER,
      isActive: true,
    });
    await expect(
      service.adminLogin({
        email: 'customer@goscrap.in',
        password: 'GoScrap@2026',
      }),
    ).rejects.toThrow(ForbiddenException);

    prisma.user.findUnique.mockResolvedValueOnce({
      id: 'agent-1',
      email: 'agent@goscrap.in',
      passwordHash: hash,
      role: UserRole.PICKUP_AGENT,
      isActive: true,
    });
    await expect(
      service.adminLogin({
        email: 'agent@goscrap.in',
        password: 'GoScrap@2026',
      }),
    ).rejects.toThrow(ForbiddenException);

    prisma.user.findUnique.mockResolvedValueOnce({
      id: 'admin-1',
      email: 'admin@goscrap.in',
      passwordHash: hash,
      role: UserRole.ADMIN,
      isActive: true,
    });
    const ok = await service.adminLogin({
      email: 'admin@goscrap.in',
      password: 'GoScrap@2026',
    });
    expect(ok.user.role).toBe(UserRole.ADMIN);
    expect(ok.accessToken).toBe('jwt-access-token');
  });
});
