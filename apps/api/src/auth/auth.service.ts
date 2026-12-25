import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  HttpException,
  HttpStatus,
  Inject,
  Injectable,
  NotFoundException,
  Optional,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { OtpChannel, OtpPurpose, User, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import {
  createHash,
  createHmac,
  randomBytes,
  randomInt,
  timingSafeEqual,
} from 'crypto';
import {
  deactivateUserFcmDevice,
  upsertUserFcmDevice,
} from '../notifications/device-token.helper';
import { PrismaService } from '../prisma/prisma.service';
import { STORAGE_SERVICE, StorageService } from '../storage/storage.interface';
import { sanitizeSelfUser } from '../users/users.service';
import {
  AdminLoginDto,
  LoginDto,
  LoginInitiateDto,
  LogoutDto,
  RefreshTokenDto,
  RegisterDto,
  SendOtpChallengeDto,
  SendOtpDto,
  UpdateFcmTokenDto,
  UpdateProfileDto,
  VerifyOtpChallengeDto,
  VerifyOtpDto,
} from './auth.dto';
import { EmailService } from './email.service';
import {
  maskEmailAddress,
  maskPhoneNumber,
  normalizePhoneE164,
  SmsService,
} from './sms.service';

function hashToken(raw: string): string {
  return createHash('sha256').update(raw).digest('hex');
}

@Injectable()
export class AuthService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jwtService: JwtService,
    private readonly config: ConfigService,
    private readonly emailService: EmailService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
    @Optional() private readonly smsService?: SmsService,
  ) {}

  private isRegistrationOtpRequired(): boolean {
    return (
      this.config
        .get<string>('REGISTRATION_OTP_REQUIRED', 'false')
        .trim()
        .toLowerCase() === 'true'
    );
  }

  getAuthConfig() {
    return {
      registrationOtpRequired: this.isRegistrationOtpRequired(),
    };
  }

  private hashOtp(email: string, purpose: OtpPurpose, otp: string): string {
    const secret = this.config.get<string>(
      'JWT_ACCESS_SECRET',
      'dev-access-secret',
    );
    return createHmac('sha256', secret)
      .update(`${email}:${purpose}:${otp}`)
      .digest('hex');
  }

  private otpMatch(expectedHash: string, candidateHash: string): boolean {
    const a = Buffer.from(expectedHash, 'hex');
    const b = Buffer.from(candidateHash, 'hex');
    if (a.length === 0 || a.length !== b.length) return false;
    return timingSafeEqual(a, b);
  }

  async sendOtp(dto: SendOtpDto, requestIp?: string) {
    const email = dto.email.trim().toLowerCase();
    const purpose = dto.purpose;
    const expiryMinutesRaw = this.config.get<string>('OTP_EXPIRY_MINUTES', '').trim();
    const parsedMinutes = Number(expiryMinutesRaw);
    const parsedTtl = Number(this.config.get<string>('OTP_TTL_SECONDS', '300'));
    const ttlSeconds =
      expiryMinutesRaw && Number.isFinite(parsedMinutes) && parsedMinutes > 0
        ? Math.round(parsedMinutes * 60)
        : Number.isFinite(parsedTtl) && parsedTtl > 0
          ? parsedTtl
          : 300;
    const cooldownRaw = Number(
      this.config.get<string>('OTP_RESEND_COOLDOWN_SECONDS', '60'),
    );
    const cooldownSeconds =
      Number.isFinite(cooldownRaw) && cooldownRaw >= 0 ? cooldownRaw : 60;
    const maxAttemptsRaw = Number(
      this.config.get<string>('OTP_MAX_ATTEMPTS', '5'),
    );
    const maxAttempts =
      Number.isFinite(maxAttemptsRaw) && maxAttemptsRaw >= 1
        ? Math.round(maxAttemptsRaw)
        : 5;
    const now = new Date();
    const windowStart = new Date(now.getTime() - 15 * 60 * 1000);

    // Email rate limit (max 5 per 15 min) & IP rate limit (max 15 per 15 min)
    const [recentEmailCount, recentIpCount, latestOtp] = await Promise.all([
      this.prisma.emailOtp.count({
        where: { email, createdAt: { gte: windowStart } },
      }),
      requestIp
        ? this.prisma.emailOtp.count({
            where: { requestIp, createdAt: { gte: windowStart } },
          })
        : Promise.resolve(0),
      this.prisma.emailOtp.findFirst({
        where: { email, purpose },
        orderBy: { createdAt: 'desc' },
      }),
    ]);

    if (recentEmailCount >= 5) {
      throw new HttpException(
        'Too many OTP requests for this email. Please try again in 15 minutes.',
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    if (requestIp && recentIpCount >= 15) {
      throw new HttpException(
        'Too many OTP requests from this network. Please wait before trying again.',
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    if (latestOtp && cooldownSeconds > 0) {
      const elapsedSec = Math.floor(
        (now.getTime() - latestOtp.createdAt.getTime()) / 1000,
      );
      if (elapsedSec < cooldownSeconds) {
        const waitSec = cooldownSeconds - elapsedSec;
        throw new HttpException(
          `Please wait ${waitSec}s before requesting a new verification code.`,
          HttpStatus.TOO_MANY_REQUESTS,
        );
      }
    }

    if (
      dto.password &&
      dto.confirmPassword !== undefined &&
      dto.password !== dto.confirmPassword
    ) {
      throw new BadRequestException('Passwords do not match');
    }

    let recipientName = dto.fullName?.trim();
    if (
      purpose === OtpPurpose.REGISTER ||
      purpose === OtpPurpose.AGENT_REGISTER
    ) {
      const existing = await this.prisma.user.findUnique({ where: { email } });
      if (existing) {
        throw new ConflictException('Email is already registered');
      }
      const pendingAgent = (
        this.prisma as any
      ).agentRegistrationRequest?.findFirst
        ? await this.prisma.agentRegistrationRequest.findFirst({
            where: { email, status: 'PENDING' },
            select: { id: true },
          })
        : null;
      if (pendingAgent) {
        throw new ConflictException(
          'An Agent registration request for this email is already pending Admin approval',
        );
      }
      if (!recipientName || recipientName.length < 2) {
        throw new BadRequestException(
          purpose === OtpPurpose.AGENT_REGISTER
            ? 'Full name is required to apply as a Pickup Agent'
            : 'Full name is required to register a GoScrap account',
        );
      }
      if (
        dto.phone !== undefined &&
        dto.phone.trim().length > 0 &&
        dto.phone.replace(/\D/g, '').length < 7
      ) {
        throw new BadRequestException('Enter a valid mobile number');
      }
      if (
        purpose === OtpPurpose.AGENT_REGISTER &&
        (!dto.password || dto.password.length < 6)
      ) {
        throw new BadRequestException(
          'Password (min 6 characters) is required for Agent registration',
        );
      }
    } else {
      const existing = await this.prisma.user.findUnique({ where: { email } });
      if (!existing) {
        const pendingOrRejected = (
          this.prisma as any
        ).agentRegistrationRequest?.findFirst
          ? await this.prisma.agentRegistrationRequest.findFirst({
              where: { email },
              orderBy: { submittedAt: 'desc' },
              select: { status: true },
            })
          : null;
        if (pendingOrRejected?.status === 'PENDING') {
          throw new ForbiddenException(
            'Your Agent registration is awaiting Admin approval.',
          );
        }
        if (pendingOrRejected?.status === 'REJECTED') {
          throw new ForbiddenException(
            'Your Agent registration request was not approved. Please contact the administrator.',
          );
        }
      }
      if (!existing || !existing.isActive) {
        throw new NotFoundException(
          'No active GoScrap account found for this email. Please register first.',
        );
      }
      recipientName = existing.fullName;
    }

    const plainOtp = String(randomInt(100000, 1000000));
    const otpHash = this.hashOtp(email, purpose, plainOtp);
    const pendingPasswordHash = dto.password
      ? await bcrypt.hash(dto.password, 10)
      : null;
    const expiresAt = new Date(now.getTime() + ttlSeconds * 1000);

    await this.prisma.emailOtp.updateMany({
      where: { email, purpose, usedAt: null },
      data: { usedAt: now },
    });

    // Safe background cleanup of stale OTP rows expired >24h ago (preserves active 15m rate-limit counts).
    if ((this.prisma.emailOtp as any).deleteMany) {
      const staleCutoff = new Date(now.getTime() - 24 * 60 * 60 * 1000);
      await this.prisma.emailOtp
        .deleteMany({ where: { expiresAt: { lt: staleCutoff } } })
        .catch(() => undefined);
    }

    const record = await this.prisma.emailOtp.create({
      data: {
        email,
        purpose,
        otpHash,
        maxAttempts,
        pendingName: recipientName ?? null,
        pendingPhone: dto.phone?.trim() || null,
        pendingPasswordHash,
        requestIp: requestIp || null,
        expiresAt,
      },
    });

    try {
      await this.emailService.sendOtpEmail({
        to: email,
        otp: plainOtp,
        purpose,
        recipientName,
        expiresMinutes: Math.max(1, Math.round(ttlSeconds / 60)),
      });
    } catch (err) {
      await this.prisma.emailOtp
        .delete({ where: { id: record.id } })
        .catch(() => undefined);
      throw err;
    }

    return {
      ok: true,
      message: `A 6-digit verification code has been sent to ${email}.`,
      expiresInSeconds: ttlSeconds,
      resendCooldownSeconds: cooldownSeconds,
    };
  }

  async verifyOtp(dto: VerifyOtpDto) {
    const email = dto.email.trim().toLowerCase();
    const purpose = dto.purpose;
    const now = new Date();

    const record = await this.prisma.emailOtp.findFirst({
      where: { email, purpose, usedAt: null },
      orderBy: { createdAt: 'desc' },
    });

    if (!record) {
      throw new BadRequestException(
        'No active verification code found. Please request a new OTP.',
      );
    }
    if (record.expiresAt.getTime() <= now.getTime()) {
      throw new BadRequestException(
        'Verification code has expired. Please request a new OTP.',
      );
    }
    if (record.attempts >= record.maxAttempts) {
      throw new HttpException(
        'Maximum verification attempts exceeded. Please request a new OTP.',
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }

    const candidateHash = this.hashOtp(email, purpose, dto.otp.trim());
    if (!this.otpMatch(record.otpHash, candidateHash)) {
      const updated = await this.prisma.emailOtp.update({
        where: { id: record.id },
        data: { attempts: { increment: 1 } },
      });
      const remaining = Math.max(0, updated.maxAttempts - updated.attempts);
      if (remaining === 0) {
        throw new UnauthorizedException(
          'Too many incorrect attempts. Please request a new OTP.',
        );
      }
      throw new UnauthorizedException(
        `Incorrect verification code. ${remaining} attempt(s) remaining.`,
      );
    }

    if (
      dto.password &&
      dto.confirmPassword !== undefined &&
      dto.password !== dto.confirmPassword
    ) {
      throw new BadRequestException('Passwords do not match');
    }

    if (purpose === OtpPurpose.AGENT_REGISTER) {
      const claimed = await this.prisma.emailOtp.updateMany({
        where: {
          id: record.id,
          usedAt: null,
          expiresAt: { gt: now },
        },
        data: { usedAt: now },
      });
      if (claimed.count !== 1) {
        throw new BadRequestException(
          'Verification code was already used or expired.',
        );
      }
      const verificationToken = await this.jwtService.signAsync(
        {
          sub: email,
          purpose: 'AGENT_REGISTER',
          otpId: record.id,
        },
        {
          secret: this.config.get<string>(
            'JWT_ACCESS_SECRET',
            'dev-access-secret',
          ),
          expiresIn: '15m',
        },
      );
      return {
        ok: true,
        requiresApproval: true,
        email,
        verificationToken,
      };
    }

    const user = await this.prisma.$transaction(async (tx) => {
      const claim = await tx.emailOtp.updateMany({
        where: {
          id: record.id,
          usedAt: null,
          expiresAt: { gt: now },
        },
        data: { usedAt: now },
      });
      if (claim.count !== 1) {
        throw new BadRequestException(
          'Verification code was already used or expired.',
        );
      }

      if (purpose === OtpPurpose.REGISTER) {
        const existing = await tx.user.findUnique({ where: { email } });
        if (existing) {
          throw new ConflictException('Email is already registered');
        }
        const pendingAgent = (tx as any).agentRegistrationRequest?.findFirst
          ? await tx.agentRegistrationRequest.findFirst({
              where: { email, status: 'PENDING' },
              select: { id: true },
            })
          : null;
        if (pendingAgent) {
          throw new ConflictException(
            'An Agent registration request for this email is already pending Admin approval',
          );
        }
        const resolvedName = (
          dto.fullName?.trim() ||
          record.pendingName?.trim() ||
          ''
        ).trim();
        if (resolvedName.length < 2) {
          throw new BadRequestException('Full name is required');
        }
        const passwordHash = dto.password
          ? await bcrypt.hash(dto.password, 10)
          : record.pendingPasswordHash;

        return tx.user.create({
          data: {
            email,
            fullName: resolvedName,
            phone: dto.phone?.trim() || record.pendingPhone || null,
            passwordHash,
            role: UserRole.CUSTOMER,
            isEmailVerified: true,
            isOnline: true,
            lastSeenAt: now,
          },
        });
      }

      const existing = await tx.user.findUnique({ where: { email } });
      if (!existing || !existing.isActive) {
        throw new UnauthorizedException('Account not found or inactive');
      }
      return tx.user.update({
        where: { id: existing.id },
        data: {
          isEmailVerified: true,
          isOnline: true,
          lastSeenAt: now,
        },
      });
    });

    await this.upsertDeviceIfProvided(user.id, {
      deviceId: dto.deviceId,
      deviceName: dto.deviceName || dto.deviceInfo,
      platform: dto.platform,
      fcmToken: dto.fcmToken,
    });

    return this.issueTokens(user, dto.deviceInfo, dto.deviceId);
  }

  async register(dto: RegisterDto, requestIp?: string) {
    const email = dto.email.trim().toLowerCase();
    const fullName = dto.fullName.trim();
    if (fullName.length < 2) {
      throw new BadRequestException('Full name must be at least 2 characters');
    }
    if (
      dto.phone !== undefined &&
      dto.phone.trim().length > 0 &&
      dto.phone.replace(/\D/g, '').length < 7
    ) {
      throw new BadRequestException('Enter a valid mobile number');
    }
    if (
      dto.confirmPassword !== undefined &&
      dto.password !== dto.confirmPassword
    ) {
      throw new BadRequestException('Passwords do not match');
    }

    if (this.isRegistrationOtpRequired()) {
      const otpResult = await this.sendOtp(
        {
          email,
          purpose: OtpPurpose.REGISTER,
          fullName,
          phone: dto.phone,
          password: dto.password,
          confirmPassword: dto.confirmPassword,
        },
        requestIp,
      );

      return {
        ...otpResult,
        requiresOtpVerification: true,
      };
    }

    const cleanedPhone = dto.phone?.trim() || null;
    const [existingUser, existingPhone, pendingAgent] = await Promise.all([
      this.prisma.user.findUnique({ where: { email } }),
      cleanedPhone && (this.prisma.user as any).findFirst
        ? this.prisma.user.findFirst({
            where: { phone: cleanedPhone },
            select: { id: true },
          })
        : Promise.resolve(null),
      (this.prisma as any).agentRegistrationRequest?.findFirst
        ? this.prisma.agentRegistrationRequest.findFirst({
            where: { email, status: 'PENDING' },
            select: { id: true },
          })
        : Promise.resolve(null),
    ]);

    if (existingUser) {
      throw new ConflictException('Email is already registered');
    }
    if (existingPhone) {
      throw new ConflictException('Mobile number is already registered');
    }
    if (pendingAgent) {
      throw new ConflictException(
        'An Agent registration request for this email is already pending Admin approval',
      );
    }

    const passwordHash = await bcrypt.hash(dto.password, 10);
    const now = new Date();
    const user = await this.prisma.user.create({
      data: {
        email,
        fullName,
        phone: cleanedPhone,
        passwordHash,
        role: UserRole.CUSTOMER,
        // Truthful status: OTP is disabled in Phase 1, so email is NOT marked verified.
        isEmailVerified: false,
        termsAcceptedAt: dto.termsAccepted ? now : null,
        isActive: true,
        isOnline: true,
        lastSeenAt: now,
        ...(dto.addressLine1?.trim() && dto.city?.trim() && dto.pincode?.trim()
          ? {
              addresses: {
                create: {
                  label: 'Home',
                  addressLine1: dto.addressLine1.trim(),
                  city: dto.city.trim(),
                  state: dto.state?.trim() || 'Tamil Nadu',
                  pincode: dto.pincode.trim(),
                  isDefault: true,
                },
              },
            }
          : {}),
      },
    });

    await this.upsertDeviceIfProvided(user.id, {
      deviceId: dto.deviceId,
      deviceName: dto.deviceName || dto.deviceInfo,
      fcmToken: dto.fcmToken,
    });

    const tokens = await this.issueTokens(user, dto.deviceInfo, dto.deviceId);
    return {
      ...tokens,
      requiresOtpVerification: false,
    };
  }

  async login(dto: LoginDto) {
    const rawIdentifier = dto.email.trim();
    const isGoScrapId = /^GS-\d+$/i.test(rawIdentifier);
    const email = rawIdentifier.toLowerCase();
    const user = isGoScrapId
      ? await this.prisma.user.findUnique({
          where: { goScrapId: rawIdentifier.toUpperCase() },
        })
      : await this.prisma.user.findUnique({ where: { email } });
    if (!user && !isGoScrapId) {
      const pendingOrRejected = (
        this.prisma as any
      ).agentRegistrationRequest?.findFirst
        ? await this.prisma.agentRegistrationRequest.findFirst({
            where: { email },
            orderBy: { submittedAt: 'desc' },
            select: { status: true },
          })
        : null;
      if (pendingOrRejected?.status === 'PENDING') {
        throw new ForbiddenException(
          'Your Agent registration is awaiting Admin approval.',
        );
      }
      if (pendingOrRejected?.status === 'REJECTED') {
        throw new ForbiddenException(
          'Your Agent registration request was not approved. Please contact the administrator.',
        );
      }
    }

    if (!user || !user.isActive || !user.passwordHash) {
      throw new UnauthorizedException('Invalid email or password');
    }

    const valid = await bcrypt.compare(dto.password, user.passwordHash);
    if (!valid) {
      throw new UnauthorizedException('Invalid email or password');
    }

    if (this.isRegistrationOtpRequired() && !user.isEmailVerified) {
      throw new ForbiddenException(
        'Please verify your email OTP before signing in.',
      );
    }

    if (user.role === UserRole.ADMIN) {
      throw new ForbiddenException(
        'Use the Administrator portal to sign in.',
      );
    }

    const updated = await this.prisma.user.update({
      where: { id: user.id },
      data: { isOnline: true, lastSeenAt: new Date() },
    });

    await this.upsertDeviceIfProvided(updated.id, {
      deviceId: dto.deviceId,
      deviceName: dto.deviceName || dto.deviceInfo,
      fcmToken: dto.fcmToken,
    });

    return this.issueTokens(updated, dto.deviceInfo, dto.deviceId);
  }

  /**
   * Step 1 of 2-step OTP login: validates GoScrap ID or email + password and
   * returns masked registered destinations plus a short-lived challengeToken.
   */
  async initiateLogin(dto: LoginInitiateDto) {
    const rawIdentifier = dto.identifier.trim();
    const isGoScrapId = /^GS-\d+$/i.test(rawIdentifier);
    const user = isGoScrapId
      ? await this.prisma.user.findUnique({
          where: { goScrapId: rawIdentifier.toUpperCase() },
        })
      : await this.prisma.user.findUnique({
          where: { email: rawIdentifier.toLowerCase() },
        });

    if (!user && !isGoScrapId) {
      const pendingOrRejected = (
        this.prisma as any
      ).agentRegistrationRequest?.findFirst
        ? await this.prisma.agentRegistrationRequest.findFirst({
            where: { email: rawIdentifier.toLowerCase() },
            orderBy: { submittedAt: 'desc' },
            select: { status: true },
          })
        : null;
      if (pendingOrRejected?.status === 'PENDING') {
        throw new ForbiddenException(
          'Your Agent registration is awaiting Admin approval.',
        );
      }
      if (pendingOrRejected?.status === 'REJECTED') {
        throw new ForbiddenException(
          'Your Agent registration request was not approved. Please contact the administrator.',
        );
      }
    }

    if (!user || !user.isActive || !user.passwordHash) {
      throw new UnauthorizedException('Invalid credentials');
    }

    const valid = await bcrypt.compare(dto.password, user.passwordHash);
    if (!valid) {
      throw new UnauthorizedException('Invalid credentials');
    }

    if (user.role === UserRole.ADMIN) {
      throw new ForbiddenException(
        'Use the Administrator portal to sign in.',
      );
    }

    const challengeToken = await this.jwtService.signAsync(
      { sub: user.id, purpose: 'LOGIN_MFA' },
      {
        secret: this.config.get<string>(
          'JWT_ACCESS_SECRET',
          'dev-access-secret',
        ),
        expiresIn: '10m',
      },
    );

    const normalizedPhone = user.phone ? normalizePhoneE164(user.phone) : '';
    return {
      challengeToken,
      goScrapId: user.goScrapId,
      hasPhone: Boolean(normalizedPhone),
      maskedPhone: normalizedPhone ? maskPhoneNumber(normalizedPhone) : null,
      hasEmail: Boolean(user.email),
      maskedEmail: user.email ? maskEmailAddress(user.email) : null,
      smsConfigured: this.smsService?.isConfigured() ?? false,
      emailConfigured: this.emailService.isConfigured(),
    };
  }

  /**
   * Step 2 of 2-step OTP login (and multi-channel registration OTP):
   * retrieves destination strictly from DB for LOGIN (no arbitrary overrides)
   * and sends a REAL SMS via MSG91 or REAL email via Resend.
   */
  async sendOtpChallenge(dto: SendOtpChallengeDto, requestIp?: string) {
    const expiryMinutesRaw = this.config
      .get<string>('OTP_EXPIRY_MINUTES', '5')
      .trim();
    const expiryMinutes = Math.max(1, Number(expiryMinutesRaw) || 5);
    const cooldownSeconds = Math.max(
      0,
      Number(this.config.get<string>('OTP_RESEND_COOLDOWN_SECONDS', '60')) || 60,
    );
    const maxAttempts = Math.max(
      1,
      Number(this.config.get<string>('OTP_MAX_ATTEMPTS', '5')) || 5,
    );

    let userId: string | null = null;
    let destination = '';
    let recipientName: string | undefined;

    if (dto.purpose === OtpPurpose.LOGIN) {
      if (!dto.challengeToken?.trim()) {
        throw new UnauthorizedException(
          'Login verification session missing. Please sign in again.',
        );
      }
      let payload: any;
      try {
        payload = await this.jwtService.verifyAsync(dto.challengeToken.trim(), {
          secret: this.config.get<string>(
            'JWT_ACCESS_SECRET',
            'dev-access-secret',
          ),
        });
      } catch {
        throw new UnauthorizedException(
          'Login verification session expired. Please enter your credentials again.',
        );
      }
      if (payload?.purpose !== 'LOGIN_MFA' || !payload?.sub) {
        throw new UnauthorizedException('Invalid verification session.');
      }
      const user = await this.prisma.user.findUnique({
        where: { id: String(payload.sub) },
      });
      if (!user || !user.isActive) {
        throw new UnauthorizedException('Account is inactive or unavailable.');
      }
      userId = user.id;
      recipientName = user.fullName;

      if (dto.channel === OtpChannel.PHONE) {
        const normalized = normalizePhoneE164(user.phone || '');
        if (!normalized) {
          throw new BadRequestException(
            'No valid registered mobile number found on this account. Use Email OTP instead.',
          );
        }
        destination = normalized;
      } else {
        destination = user.email.trim().toLowerCase();
      }
    } else {
      if (dto.channel === OtpChannel.PHONE) {
        const normalized = normalizePhoneE164(dto.phone || '');
        if (!normalized) {
          throw new BadRequestException('Enter a valid mobile number.');
        }
        destination = normalized;
      } else {
        const email = (dto.email || '').trim().toLowerCase();
        if (!email || !email.includes('@')) {
          throw new BadRequestException('Enter a valid email address.');
        }
        destination = email;
      }
    }

    const now = new Date();
    const windowStart = new Date(now.getTime() - 15 * 60 * 1000);
    const [recentDestCount, recentIpCount, latestChallenge] = await Promise.all([
      this.prisma.otpChallenge.count({
        where: {
          destination,
          channel: dto.channel,
          createdAt: { gte: windowStart },
        },
      }),
      requestIp
        ? this.prisma.otpChallenge.count({
            where: { requestIp, createdAt: { gte: windowStart } },
          })
        : Promise.resolve(0),
      this.prisma.otpChallenge.findFirst({
        where: { destination, channel: dto.channel, purpose: dto.purpose },
        orderBy: { createdAt: 'desc' },
      }),
    ]);

    if (recentDestCount >= 5) {
      throw new HttpException(
        'Too many OTP requests. Please try again in 15 minutes.',
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    if (requestIp && recentIpCount >= 15) {
      throw new HttpException(
        'Too many OTP requests from this network. Please wait before trying again.',
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    if (latestChallenge && cooldownSeconds > 0) {
      const elapsedSec = Math.floor(
        (now.getTime() - latestChallenge.createdAt.getTime()) / 1000,
      );
      if (elapsedSec < cooldownSeconds) {
        throw new HttpException(
          `Please wait ${cooldownSeconds - elapsedSec}s before requesting a new verification code.`,
          HttpStatus.TOO_MANY_REQUESTS,
        );
      }
    }

    // Invalidate prior unused challenges for the same destination, channel & purpose
    await this.prisma.otpChallenge.updateMany({
      where: {
        destination,
        channel: dto.channel,
        purpose: dto.purpose,
        usedAt: null,
      },
      data: { usedAt: now },
    });

    const maskedDestination =
      dto.channel === OtpChannel.PHONE
        ? maskPhoneNumber(destination)
        : maskEmailAddress(destination);
    const expiresAt = new Date(now.getTime() + expiryMinutes * 60 * 1000);

    let providerName = 'RESEND';
    let providerRequestId: string | null = null;
    let otpHash: string | null = null;

    if (dto.channel === OtpChannel.PHONE) {
      if (!this.smsService) {
        throw new HttpException(
          'SMS OTP service is not configured on the server.',
          HttpStatus.SERVICE_UNAVAILABLE,
        );
      }
      providerName = 'MSG91';
      const sent = await this.smsService.sendOtp({
        phone: destination,
        expiryMinutes,
      });
      providerRequestId = sent.requestId;
    } else {
      const plainOtp = String(randomInt(100000, 1000000));
      otpHash = this.hashOtp(destination, dto.purpose, plainOtp);
      const sent = await this.emailService.sendOtpEmail({
        to: destination,
        otp: plainOtp,
        purpose: dto.purpose,
        recipientName,
        expiresMinutes: expiryMinutes,
      });
      providerRequestId = sent.messageId;
    }

    const challenge = await this.prisma.otpChallenge.create({
      data: {
        userId,
        purpose: dto.purpose,
        channel: dto.channel,
        destination,
        maskedDestination,
        otpHash,
        providerName,
        providerRequestId,
        deliveryStatus: 'SENT',
        maxAttempts,
        expiresAt,
        requestIp: requestIp || null,
      },
    });

    return {
      ok: true,
      challengeId: challenge.id,
      channel: challenge.channel,
      maskedDestination: challenge.maskedDestination,
      expiresInSeconds: expiryMinutes * 60,
      resendCooldownSeconds: cooldownSeconds,
      message:
        dto.channel === OtpChannel.PHONE
          ? 'OTP sent successfully to your registered mobile number.'
          : 'Verification code sent to your registered email address.',
    };
  }

  /**
   * Verifies a real SMS (MSG91) or Email (HMAC-SHA256) OTP challenge atomically
   * and marks ONLY the verified channel flag on the user account.
   */
  async verifyOtpChallenge(dto: VerifyOtpChallengeDto) {
    const now = new Date();
    const challenge = await this.prisma.otpChallenge.findUnique({
      where: { id: dto.challengeId },
    });

    if (!challenge || challenge.usedAt) {
      throw new BadRequestException(
        'OTP expired. Request a new verification code.',
      );
    }
    if (challenge.expiresAt.getTime() <= now.getTime()) {
      throw new BadRequestException(
        'OTP expired. Request a new verification code.',
      );
    }
    if (challenge.attempts >= challenge.maxAttempts) {
      throw new UnauthorizedException(
        'Maximum verification attempts exceeded. Request a new OTP.',
      );
    }

    let valid = false;
    if (challenge.channel === OtpChannel.PHONE) {
      if (!this.smsService) {
        throw new HttpException(
          'SMS OTP service is not configured on the server.',
          HttpStatus.SERVICE_UNAVAILABLE,
        );
      }
      valid = await this.smsService.verifyOtp({
        phone: challenge.destination,
        otp: dto.otp.trim(),
      });
    } else {
      const candidateHash = this.hashOtp(
        challenge.destination,
        challenge.purpose,
        dto.otp.trim(),
      );
      valid = Boolean(
        challenge.otpHash && this.otpMatch(challenge.otpHash, candidateHash),
      );
    }

    if (!valid) {
      await this.prisma.otpChallenge.update({
        where: { id: challenge.id },
        data: { attempts: { increment: 1 } },
      });
      throw new UnauthorizedException('Incorrect OTP. Please try again.');
    }

    const claimed = await this.prisma.otpChallenge.updateMany({
      where: {
        id: challenge.id,
        usedAt: null,
        expiresAt: { gt: now },
      },
      data: {
        usedAt: now,
        verifiedAt: now,
        deliveryStatus: 'VERIFIED',
      },
    });
    if (claimed.count !== 1) {
      throw new BadRequestException(
        'OTP expired. Request a new verification code.',
      );
    }

    if (challenge.purpose === OtpPurpose.LOGIN) {
      if (!challenge.userId) {
        throw new UnauthorizedException('Verification session is invalid.');
      }
      const user = await this.prisma.user.update({
        where: { id: challenge.userId },
        data: {
          isOnline: true,
          lastSeenAt: now,
          ...(challenge.channel === OtpChannel.PHONE
            ? { isPhoneVerified: true }
            : { isEmailVerified: true }),
        },
      });
      await this.upsertDeviceIfProvided(user.id, {
        deviceId: dto.deviceId,
        deviceName: dto.deviceName || dto.deviceInfo,
        fcmToken: dto.fcmToken,
      });
      return this.issueTokens(user, dto.deviceInfo, dto.deviceId);
    }

    const verificationToken = await this.jwtService.signAsync(
      {
        sub: challenge.destination,
        channel: challenge.channel,
        purpose: challenge.purpose,
        challengeId: challenge.id,
      },
      {
        secret: this.config.get<string>(
          'JWT_ACCESS_SECRET',
          'dev-access-secret',
        ),
        expiresIn: '15m',
      },
    );

    return {
      ok: true,
      channel: challenge.channel,
      maskedDestination: challenge.maskedDestination,
      verificationToken,
    };
  }

  async adminLogin(dto: AdminLoginDto) {
    const rawIdentifier = (dto.username || dto.email || '').trim();
    if (!rawIdentifier) {
      throw new UnauthorizedException(
        'Enter administrator username and password.',
      );
    }

    const lowered = rawIdentifier.toLowerCase();
    let user: User | null = null;
    if ((this.prisma.user as any).findFirst) {
      user = await this.prisma.user.findFirst({
        where: {
          OR: [
            { username: { equals: rawIdentifier, mode: 'insensitive' } },
            { email: lowered },
          ],
        },
      });
    } else {
      user = await this.prisma.user.findUnique({ where: { email: lowered } });
    }

    if (!user || !user.isActive || !user.passwordHash) {
      throw new UnauthorizedException('Invalid administrator credentials');
    }

    const valid = await bcrypt.compare(dto.password, user.passwordHash);
    if (!valid) {
      throw new UnauthorizedException('Invalid administrator credentials');
    }

    if (user.role !== UserRole.ADMIN) {
      throw new ForbiddenException(
        'Administrator privileges are required for this portal',
      );
    }

    const updated = await this.prisma.user.update({
      where: { id: user.id },
      data: { isOnline: true, lastSeenAt: new Date() },
    });

    await this.upsertDeviceIfProvided(updated.id, {
      deviceId: dto.deviceId,
      deviceName: dto.deviceName || dto.deviceInfo,
      fcmToken: dto.fcmToken,
    });

    return this.issueTokens(updated, dto.deviceInfo, dto.deviceId);
  }

  async refresh(dto: RefreshTokenDto) {
    const tokenHash = hashToken(dto.refreshToken);
    const stored = await this.prisma.refreshToken.findFirst({
      where: {
        tokenHash,
        revokedAt: null,
        expiresAt: { gt: new Date() },
      },
      include: { user: true },
    });

    if (!stored || !stored.user.isActive) {
      throw new UnauthorizedException('Refresh token is invalid or expired');
    }

    await this.prisma.refreshToken.update({
      where: { id: stored.id },
      data: { revokedAt: new Date() },
    });

    return this.issueTokens(
      stored.user,
      stored.deviceInfo ?? undefined,
      dto.deviceId ?? stored.deviceKey ?? undefined,
    );
  }

  async logout(userId: string, body?: LogoutDto) {
    const now = new Date();
    if (body?.refreshToken) {
      await this.prisma.refreshToken.updateMany({
        where: { userId, tokenHash: hashToken(body.refreshToken), revokedAt: null },
        data: { revokedAt: now },
      });
    } else if (body?.deviceId) {
      await this.prisma.refreshToken.updateMany({
        where: { userId, deviceKey: body.deviceId.trim(), revokedAt: null },
        data: { revokedAt: now },
      });
    } else {
      await this.prisma.refreshToken.updateMany({
        where: { userId, revokedAt: null },
        data: { revokedAt: now },
      });
    }

    if (body?.deviceId) {
      await this.prisma.userDevice.updateMany({
        where: { userId, deviceKey: body.deviceId.trim() },
        data: { isActive: false, fcmToken: null },
      });
    } else if (body?.fcmToken) {
      await this.prisma.userDevice.updateMany({
        where: { userId, fcmToken: body.fcmToken.trim() },
        data: { isActive: false, fcmToken: null },
      });
    } else {
      await this.prisma.userDevice.updateMany({
        where: { userId },
        data: { isActive: false, fcmToken: null },
      });
    }

    const activeDevices = await this.prisma.userDevice.count({
      where: { userId, isActive: true },
    });

    await this.prisma.user.update({
      where: { id: userId },
      data: {
        ...(activeDevices === 0 ? { isOnline: false, fcmToken: null } : {}),
        lastSeenAt: now,
      },
    });

    return { ok: true };
  }

  async logoutAll(userId: string) {
    const now = new Date();
    await Promise.all([
      this.prisma.refreshToken.updateMany({
        where: { userId, revokedAt: null },
        data: { revokedAt: now },
      }),
      this.prisma.userDevice.updateMany({
        where: { userId },
        data: { isActive: false, fcmToken: null },
      }),
      this.prisma.user.update({
        where: { id: userId },
        data: { isOnline: false, lastSeenAt: now, fcmToken: null },
      }),
    ]);
    return { ok: true };
  }

  async me(userId: string) {
    const user = await this.prisma.user.findUniqueOrThrow({
      where: { id: userId },
    });
    return sanitizeSelfUser(user);
  }

  async updateProfile(userId: string, dto: UpdateProfileDto) {
    const user = await this.prisma.user.update({
      where: { id: userId },
      data: {
        ...(dto.fullName !== undefined ? { fullName: dto.fullName.trim() } : {}),
        ...(dto.phone !== undefined ? { phone: dto.phone.trim() || null } : {}),
      },
    });
    return sanitizeSelfUser(user);
  }

  async uploadAvatar(userId: string, file: Express.Multer.File) {
    const existing = await this.prisma.user.findUniqueOrThrow({
      where: { id: userId },
      select: { avatarKey: true },
    });

    const stored = await this.storage.saveFile('profiles', file);
    const updated = await this.prisma.user.update({
      where: { id: userId },
      data: {
        avatarKey: stored.storageKey,
        avatarUrl: stored.url,
      },
    });

    if (existing.avatarKey) {
      await this.storage.deleteFile(existing.avatarKey);
    }

    return sanitizeSelfUser(updated);
  }

  async updateFcmToken(userId: string, dto: UpdateFcmTokenDto) {
    return upsertUserFcmDevice(this.prisma, userId, dto);
  }

  async deactivateDevice(userId: string, deviceId?: string, fcmToken?: string) {
    return deactivateUserFcmDevice(this.prisma, userId, deviceId, fcmToken);
  }

  private async upsertDeviceIfProvided(
    userId: string,
    params: {
      deviceId?: string;
      deviceName?: string;
      platform?: string;
      fcmToken?: string;
    },
  ) {
    const token = params.fcmToken?.trim();
    const deviceKey = params.deviceId?.trim();
    if (!deviceKey && !token) return;

    if (token) {
      await this.updateFcmToken(userId, {
        fcmToken: token,
        deviceId: deviceKey,
        deviceName: params.deviceName,
        platform: params.platform,
      });
      return;
    }

    if (deviceKey) {
      await this.prisma.userDevice.upsert({
        where: { userId_deviceKey: { userId, deviceKey } },
        update: {
          deviceName: params.deviceName?.trim() || undefined,
          platform: params.platform?.trim() || 'android',
          isActive: true,
          lastActiveAt: new Date(),
        },
        create: {
          userId,
          deviceKey,
          deviceName: params.deviceName?.trim() || null,
          platform: params.platform?.trim() || 'android',
          isActive: true,
        },
      });
    }
  }

  private async issueTokens(user: User, deviceInfo?: string, deviceId?: string) {
    const payload = {
      sub: user.id,
      email: user.email,
      role: user.role,
    };

    const accessToken = await this.jwtService.signAsync(payload);
    const rawRefresh = randomBytes(48).toString('hex');
    const refreshDays = 30;
    const expiresAt = new Date(Date.now() + refreshDays * 24 * 60 * 60 * 1000);

    await this.prisma.refreshToken.create({
      data: {
        userId: user.id,
        tokenHash: hashToken(rawRefresh),
        deviceKey: deviceId?.trim() || null,
        deviceInfo: deviceInfo ?? null,
        expiresAt,
      },
    });

    return {
      accessToken,
      refreshToken: rawRefresh,
      expiresIn: this.config.get<string>('JWT_ACCESS_TTL', '15m'),
      user: sanitizeSelfUser(user),
    };
  }
}
