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
    ).rejects.toMatchObject({
      status: 409,
      response: expect.objectContaining({
        code: 'EMAIL_ALREADY_REGISTERED',
        message: 'This email address is already registered. Please log in to your existing account.',
      }),
    });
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
    ).rejects.toMatchObject({
      status: 400,
      response: expect.objectContaining({ code: 'OTP_EXPIRED' }),
    });
  });

  it('recognizes existing customer across logout, restart, and mixed-case email without creating duplicates', async () => {
    const users: any[] = [];
    const otps: any[] = [];
    let lastSentOtp = '';
    const refreshTokens: any[] = [];

    const findUserByWhere = (where: any) => {
      if (where?.id) return users.find((u) => u.id === where.id) ?? null;
      if (where?.email && typeof where.email === 'string') {
        return users.find((u) => u.email === where.email) ?? null;
      }
      if (where?.email?.equals) {
        return (
          users.find(
            (u) => u.email.toLowerCase() === where.email.equals.toLowerCase(),
          ) ?? null
        );
      }
      return null;
    };

    const prisma: any = {
      user: {
        findUnique: jest.fn(async ({ where }: any) => findUserByWhere(where)),
        findFirst: jest.fn(async ({ where }: any) => findUserByWhere(where)),
        create: jest.fn(async ({ data }: any) => {
          const u = {
            id: `user-${users.length + 1}`,
            goScrapId: `GS-10000${users.length + 1}`,
            isActive: true,
            showOnlineStatus: true,
            showLastSeen: true,
            notificationsEnabled: true,
            avatarUrl: null,
            createdAt: new Date(),
            ...data,
          };
          users.push(u);
          return u;
        }),
        update: jest.fn(async ({ where, data }: any) => {
          const u = findUserByWhere(where);
          Object.assign(u, data);
          return u;
        }),
      },
      emailOtp: {
        count: jest.fn(async ({ where }: any) =>
          otps.filter(
            (o) =>
              o.email === where.email &&
              (!where.purpose || o.purpose === where.purpose) &&
              o.createdAt >= where.createdAt.gte,
          ).length,
        ),
        findFirst: jest.fn(async ({ where }: any) => {
          const matched = otps
            .filter(
              (o) =>
                o.email === where.email &&
                o.purpose === where.purpose &&
                (where.usedAt === undefined || o.usedAt === where.usedAt),
            )
            .sort((a, b) => b.createdAt.getTime() - a.createdAt.getTime());
          return matched[0] ?? null;
        }),
        updateMany: jest.fn(async ({ where, data }: any) => {
          let count = 0;
          for (const o of otps) {
            const idOk = !where.id || o.id === where.id;
            const emailOk = !where.email || o.email === where.email;
            const purpOk = !where.purpose || o.purpose === where.purpose;
            const unusedOk = where.usedAt !== null || o.usedAt === null;
            const expOk = !where.expiresAt?.gt || o.expiresAt > where.expiresAt.gt;
            if (idOk && emailOk && purpOk && unusedOk && expOk) {
              Object.assign(o, data);
              count++;
            }
          }
          return { count };
        }),
        create: jest.fn(async ({ data }: any) => {
          const row = {
            id: `otp-${otps.length + 1}`,
            attempts: 0,
            usedAt: null,
            createdAt: new Date(),
            ...data,
          };
          otps.push(row);
          return row;
        }),
        deleteMany: jest.fn().mockResolvedValue({ count: 0 }),
        delete: jest.fn().mockResolvedValue({}),
        update: jest.fn(async ({ where, data }: any) => {
          const o = otps.find((x) => x.id === where.id);
          if (data.attempts?.increment) o.attempts += data.attempts.increment;
          return o;
        }),
      },
      agentRegistrationRequest: {
        findFirst: jest.fn().mockResolvedValue(null),
      },
      userDevice: {
        upsert: jest.fn().mockResolvedValue({ id: 'dev-1' }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        count: jest.fn().mockResolvedValue(0),
      },
      refreshToken: {
        create: jest.fn(async ({ data }: any) => {
          refreshTokens.push(data);
          return data;
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
      },
      $transaction: jest.fn(async (cb: any) => cb(prisma)),
    };

    const emailService = {
      sendOtpEmail: jest.fn(async (p: any) => {
        lastSentOtp = p.otp;
      }),
    } as unknown as EmailService;

    const service = new AuthService(
      prisma,
      makeJwt(),
      makeConfig({ JWT_ACCESS_SECRET: 'test-secret', OTP_RESEND_COOLDOWN_SECONDS: '0' }),
      emailService,
      storage,
    );

    // TEST 1 & TEST 4: Register with mixed case email
    await service.sendOtp({
      email: '  Customer@Gmail.com  ',
      purpose: OtpPurpose.REGISTER,
      fullName: 'Priya Customer',
    });
    const regOut: any = await service.verifyOtp({
      email: 'Customer@Gmail.com',
      otp: lastSentOtp,
      purpose: OtpPurpose.REGISTER,
    });
    expect(users).toHaveLength(1);
    expect(regOut.user.email).toBe('customer@gmail.com');
    const originalUserId = regOut.user.id;

    // Sign out must NOT delete or deactivate user or clear email verification
    await service.logout(originalUserId);
    expect(users).toHaveLength(1);
    expect(users[0].isActive).toBe(true);
    expect(users[0].isEmailVerified).toBe(true);

    // TEST 3: Duplicate registration blocked with structured code
    await expect(
      service.sendOtp({
        email: 'customer@gmail.com',
        purpose: OtpPurpose.REGISTER,
        fullName: 'Priya Again',
      }),
    ).rejects.toMatchObject({
      status: 409,
      response: expect.objectContaining({
        code: 'EMAIL_ALREADY_REGISTERED',
        message: 'This email address is already registered. Please log in to your existing account.',
      }),
    });

    // TEST 2 & TEST 4: Repeated login with lowercase email recognizes SAME user
    await service.sendOtp({ email: 'customer@gmail.com', purpose: OtpPurpose.LOGIN });
    const loginOtp = lastSentOtp;
    const loginOut: any = await service.verifyOtp({
      email: 'CUSTOMER@gmail.com',
      otp: loginOtp,
      purpose: OtpPurpose.LOGIN,
    });
    expect(loginOut.user.id).toBe(originalUserId);
    expect(users).toHaveLength(1);

    // TEST 5: Reused OTP must fail with OTP_NOT_FOUND
    await expect(
      service.verifyOtp({
        email: 'customer@gmail.com',
        otp: loginOtp,
        purpose: OtpPurpose.LOGIN,
      }),
    ).rejects.toMatchObject({
      status: 400,
      response: expect.objectContaining({ code: 'OTP_NOT_FOUND' }),
    });

    // Legacy mixed-case row in DB should still be matched on LOGIN and normalized
    users[0].email = 'Customer@Gmail.com';
    await service.sendOtp({ email: 'customer@gmail.com', purpose: OtpPurpose.LOGIN });
    const legacyLogin: any = await service.verifyOtp({
      email: 'customer@gmail.com',
      otp: lastSentOtp,
      purpose: OtpPurpose.LOGIN,
    });
    expect(legacyLogin.user.id).toBe(originalUserId);
    expect(users[0].email).toBe('customer@gmail.com');

    // Suspended account returns ACCOUNT_SUSPENDED (403), NEVER tells customer to register again
    users[0].isActive = false;
    await expect(
      service.sendOtp({ email: 'customer@gmail.com', purpose: OtpPurpose.LOGIN }),
    ).rejects.toMatchObject({
      status: 403,
      response: expect.objectContaining({ code: 'ACCOUNT_SUSPENDED' }),
    });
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
