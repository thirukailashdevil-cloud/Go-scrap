import { ServiceUnavailableException, UnauthorizedException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { OtpChannel, OtpPurpose, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { AuthService } from './auth.service';
import { maskEmailAddress, maskPhoneNumber, normalizePhoneE164, SmsService } from './sms.service';

describe('Multi-channel OTP Challenges (MSG91 SMS + Resend Email 2-Step Login)', () => {
  it('normalizes and masks Indian mobile numbers and emails safely', () => {
    expect(normalizePhoneE164('9876543210')).toBe('+919876543210');
    expect(normalizePhoneE164('+91 98765-43210')).toBe('+919876543210');
    expect(maskPhoneNumber('+919876543210')).toBe('+91******3210');
    expect(maskEmailAddress('thirukailash@gmail.com')).toBe('th******@gmail.com');
  });

  it('refuses to fake SMS delivery when MSG91 credentials are missing', async () => {
    const config: any = { get: jest.fn().mockReturnValue('') };
    const sms = new SmsService(config as ConfigService);
    expect(sms.isConfigured()).toBe(false);
    await expect(
      sms.sendOtp({ phone: '9876543210', expiryMinutes: 5 }),
    ).rejects.toThrow(ServiceUnavailableException);
  });

  it('runs initiateLogin -> sendOtpChallenge(PHONE) -> verifyOtpChallenge and marks ONLY phone verified', async () => {
    const passwordHash = await bcrypt.hash('Secret@123', 4);
    const user = {
      id: 'user-1',
      goScrapId: 'GS-100001',
      email: 'user@example.com',
      phone: '9876543210',
      fullName: 'Test User',
      role: UserRole.CUSTOMER,
      passwordHash,
      isActive: true,
      isEmailVerified: false,
      isPhoneVerified: false,
    };

    let storedChallenge: any = null;
    const prisma: any = {
      user: {
        findUnique: jest.fn().mockResolvedValue(user),
        update: jest.fn().mockImplementation(({ data }) =>
          Promise.resolve({ ...user, ...data }),
        ),
      },
      otpChallenge: {
        count: jest.fn().mockResolvedValue(0),
        findFirst: jest.fn().mockResolvedValue(null),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        create: jest.fn().mockImplementation(({ data }) => {
          storedChallenge = {
            id: 'chal-1',
            ...data,
            attempts: 0,
            usedAt: null,
            verifiedAt: null,
          };
          return Promise.resolve(storedChallenge);
        }),
        findUnique: jest.fn().mockImplementation(() => Promise.resolve(storedChallenge)),
        update: jest.fn().mockImplementation(({ data }) => {
          if (data.attempts?.increment) storedChallenge.attempts += data.attempts.increment;
          return Promise.resolve(storedChallenge);
        }),
      },
      refreshToken: {
        create: jest.fn().mockResolvedValue({}),
      },
    };

    const jwt = new JwtService({ secret: 'test-secret' });
    const config: any = {
      get: jest.fn((key: string, fallback = '') => {
        if (key === 'JWT_ACCESS_SECRET') return 'test-secret';
        if (key === 'OTP_EXPIRY_MINUTES') return '5';
        if (key === 'OTP_RESEND_COOLDOWN_SECONDS') return '60';
        return fallback;
      }),
    };
    const emailService: any = { isConfigured: jest.fn().mockReturnValue(true) };
    const smsService: any = {
      isConfigured: jest.fn().mockReturnValue(true),
      sendOtp: jest.fn().mockResolvedValue({ requestId: 'msg91-req-1' }),
      verifyOtp: jest.fn().mockResolvedValueOnce(false).mockResolvedValueOnce(true),
    };

    const service = new AuthService(
      prisma,
      jwt,
      config as ConfigService,
      emailService,
      {} as any,
      smsService,
    );

    const init = await service.initiateLogin({
      identifier: 'GS-100001',
      password: 'Secret@123',
    });
    expect(init.maskedPhone).toBe('+91******3210');
    expect(init.maskedEmail).toBe('us***@example.com');
    expect(init.challengeToken).toBeTruthy();

    const sent = await service.sendOtpChallenge({
      channel: OtpChannel.PHONE,
      purpose: OtpPurpose.LOGIN,
      challengeToken: init.challengeToken,
    });
    expect(sent.ok).toBe(true);
    expect(sent.maskedDestination).toBe('+91******3210');
    expect(smsService.sendOtp).toHaveBeenCalledWith({
      phone: '+919876543210',
      expiryMinutes: 5,
    });
    // Ensure plaintext OTP is NEVER returned or stored
    expect((sent as any).otp).toBeUndefined();
    expect(storedChallenge.otpHash).toBeNull();
    expect(storedChallenge.providerRequestId).toBe('msg91-req-1');

    // Wrong OTP rejected and attempt incremented
    await expect(
      service.verifyOtpChallenge({ challengeId: sent.challengeId, otp: '000000' }),
    ).rejects.toThrow(UnauthorizedException);
    expect(storedChallenge.attempts).toBe(1);

    // Correct OTP succeeds and marks ONLY phone verified
    const auth = await service.verifyOtpChallenge({
      challengeId: sent.challengeId,
      otp: '123456',
    });
    expect((auth as any).accessToken).toBeTruthy();
    expect(prisma.user.update).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ isPhoneVerified: true }),
      }),
    );
    expect(prisma.user.update.mock.calls[0][0].data.isEmailVerified).toBeUndefined();
  });
});
