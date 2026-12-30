import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  HttpException,
  HttpStatus,
  Inject,
  Injectable,
  NotFoundException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { OtpPurpose, Prisma, User, UserRole } from '@prisma/client';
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
  LogoutDto,
  RefreshTokenDto,
  RegisterDto,
  SendOtpDto,
  UpdateFcmTokenDto,
  UpdateProfileDto,
  VerifyOtpDto,
} from './auth.dto';
import { EmailService } from './email.service';

function hashToken(raw: string): string {
  return createHash('sha256').update(raw).digest('hex');
}

export function normalizeEmail(raw: string): string {
  return (raw || '').trim().toLowerCase();
}

const ALREADY_REGISTERED_MSG =
  'This email address is already registered. Please log in to your existing account.';

function authError(
  status: HttpStatus,
  code: string,
  message: string,
): HttpException {
  const payload = { statusCode: status, code, message };
  switch (status) {
    case HttpStatus.BAD_REQUEST:
      return new BadRequestException(payload);
    case HttpStatus.UNAUTHORIZED:
      return new UnauthorizedException(payload);
    case HttpStatus.FORBIDDEN:
      return new ForbiddenException(payload);
    case HttpStatus.NOT_FOUND:
      return new NotFoundException(payload);
    case HttpStatus.CONFLICT:
      return new ConflictException(payload);
    default:
      return new HttpException(payload, status);
  }
}

@Injectable()
export class AuthService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly jwtService: JwtService,
    private readonly config: ConfigService,
    private readonly emailService: EmailService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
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

  private async findUserByEmailInsensitive(
    client: any,
    rawEmail: string,
  ): Promise<User | null> {
    const email = normalizeEmail(rawEmail);
    if (!email) return null;
    const exact = await client.user.findUnique({ where: { email } });
    if (exact) return exact;
    if (typeof client.user.findFirst === 'function') {
      return client.user.findFirst({
        where: { email: { equals: email, mode: 'insensitive' } },
      });
    }
    return null;
  }

  private async findLatestAgentRequest(client: any, rawEmail: string) {
    const email = normalizeEmail(rawEmail);
    if (!client.agentRegistrationRequest?.findFirst) return null;
    return client.agentRegistrationRequest.findFirst({
      where: { email: { equals: email, mode: 'insensitive' } },
      orderBy: { submittedAt: 'desc' },
      select: { status: true },
    });
  }

  async sendOtp(dto: SendOtpDto, requestIp?: string) {
    const email = normalizeEmail(dto.email);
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

    // Rate limit per (email, purpose) so a newly registered customer can immediately sign out and request a LOGIN OTP.
    const [recentEmailCount, recentIpCount, latestOtp] = await Promise.all([
      this.prisma.emailOtp.count({
        where: { email, purpose, createdAt: { gte: windowStart } },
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
      throw authError(
        HttpStatus.TOO_MANY_REQUESTS,
        'OTP_RATE_LIMITED',
        'Too many OTP requests for this email. Please try again in 15 minutes.',
      );
    }
    if (requestIp && recentIpCount >= 15) {
      throw authError(
        HttpStatus.TOO_MANY_REQUESTS,
        'OTP_RATE_LIMITED',
        'Too many OTP requests from this network. Please wait before trying again.',
      );
    }
    if (latestOtp && cooldownSeconds > 0) {
      const elapsedSec = Math.floor(
        (now.getTime() - latestOtp.createdAt.getTime()) / 1000,
      );
      if (elapsedSec < cooldownSeconds) {
        const waitSec = cooldownSeconds - elapsedSec;
        throw authError(
          HttpStatus.TOO_MANY_REQUESTS,
          'OTP_RATE_LIMITED',
          `Please wait ${waitSec}s before requesting a new verification code.`,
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
      const existing = await this.findUserByEmailInsensitive(this.prisma, email);
      if (existing) {
        throw authError(
          HttpStatus.CONFLICT,
          'EMAIL_ALREADY_REGISTERED',
          ALREADY_REGISTERED_MSG,
        );
      }
      const pendingAgent = (
        this.prisma as any
      ).agentRegistrationRequest?.findFirst
        ? await this.prisma.agentRegistrationRequest.findFirst({
            where: {
              email: { equals: email, mode: 'insensitive' },
              status: { in: ['PENDING', 'SUBMITTED', 'UNDER_REVIEW'] },
            },
            select: { id: true },
          })
        : null;
      if (pendingAgent) {
        throw authError(
          HttpStatus.CONFLICT,
          'AGENT_PENDING_APPROVAL',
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
      const existing = await this.findUserByEmailInsensitive(this.prisma, email);
      if (!existing) {
        const pendingOrRejected = await this.findLatestAgentRequest(this.prisma, email);
        if (
          pendingOrRejected?.status === 'PENDING' ||
          pendingOrRejected?.status === 'SUBMITTED' ||
          pendingOrRejected?.status === 'UNDER_REVIEW'
        ) {
          throw authError(
            HttpStatus.FORBIDDEN,
            'AGENT_PENDING_APPROVAL',
            'Your Agent registration is awaiting Admin approval.',
          );
        }
        if (pendingOrRejected?.status === 'NEEDS_CORRECTION') {
          throw authError(
            HttpStatus.FORBIDDEN,
            'AGENT_NEEDS_CORRECTION',
            'Your Agent registration needs corrections before approval.',
          );
        }
        if (pendingOrRejected?.status === 'REJECTED') {
          throw authError(
            HttpStatus.FORBIDDEN,
            'AGENT_REJECTED',
            'Your Agent registration request was not approved. Please contact the administrator.',
          );
        }
        throw authError(
          HttpStatus.NOT_FOUND,
          'ACCOUNT_NOT_FOUND',
          'No GoScrap account found for this email. Please create an account first.',
        );
      }
      if (!existing.isActive) {
        throw authError(
          HttpStatus.FORBIDDEN,
          'ACCOUNT_SUSPENDED',
          'Your account has been suspended. Please contact GoScrap Support.',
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
    const email = normalizeEmail(dto.email);
    const purpose = dto.purpose;
    const now = new Date();

    const record = await this.prisma.emailOtp.findFirst({
      where: { email, purpose, usedAt: null },
      orderBy: { createdAt: 'desc' },
    });

    if (!record) {
      throw authError(
        HttpStatus.BAD_REQUEST,
        'OTP_NOT_FOUND',
        'No active verification code found. Please request a new OTP.',
      );
    }
    if (record.expiresAt.getTime() <= now.getTime()) {
      throw authError(
        HttpStatus.BAD_REQUEST,
        'OTP_EXPIRED',
        'Verification code has expired. Please request a new OTP.',
      );
    }
    if (record.attempts >= record.maxAttempts) {
      throw authError(
        HttpStatus.TOO_MANY_REQUESTS,
        'OTP_RATE_LIMITED',
        'Maximum verification attempts exceeded. Please request a new OTP.',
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
        throw authError(
          HttpStatus.UNAUTHORIZED,
          'OTP_RATE_LIMITED',
          'Too many incorrect attempts. Please request a new OTP.',
        );
      }
      throw authError(
        HttpStatus.UNAUTHORIZED,
        'OTP_INVALID',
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
        const existing = await this.findUserByEmailInsensitive(tx, email);
        if (existing) {
          throw authError(
            HttpStatus.CONFLICT,
            'EMAIL_ALREADY_REGISTERED',
            ALREADY_REGISTERED_MSG,
          );
        }
        const pendingAgent = (tx as any).agentRegistrationRequest?.findFirst
          ? await tx.agentRegistrationRequest.findFirst({
              where: {
                email: { equals: email, mode: 'insensitive' },
                status: { in: ['PENDING', 'SUBMITTED', 'UNDER_REVIEW'] },
              },
              select: { id: true },
            })
          : null;
        if (pendingAgent) {
          throw authError(
            HttpStatus.CONFLICT,
            'AGENT_PENDING_APPROVAL',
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

      const existing = await this.findUserByEmailInsensitive(tx, email);
      if (!existing) {
        throw authError(
          HttpStatus.NOT_FOUND,
          'ACCOUNT_NOT_FOUND',
          'No GoScrap account found for this email. Please create an account first.',
        );
      }
      if (!existing.isActive) {
        throw authError(
          HttpStatus.FORBIDDEN,
          'ACCOUNT_SUSPENDED',
          'Your account has been suspended. Please contact GoScrap Support.',
        );
      }
      return tx.user.update({
        where: { id: existing.id },
        data: {
          email,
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
      this.findUserByEmailInsensitive(this.prisma, email),
      cleanedPhone && (this.prisma.user as any).findFirst
        ? this.prisma.user.findFirst({
            where: { phone: cleanedPhone },
            select: { id: true },
          })
        : Promise.resolve(null),
      (this.prisma as any).agentRegistrationRequest?.findFirst
        ? this.prisma.agentRegistrationRequest.findFirst({
            where: {
              email: { equals: email, mode: 'insensitive' },
              status: { in: ['PENDING', 'SUBMITTED', 'UNDER_REVIEW'] },
            },
            select: { id: true },
          })
        : Promise.resolve(null),
    ]);

    if (existingUser) {
      throw authError(
        HttpStatus.CONFLICT,
        'EMAIL_ALREADY_REGISTERED',
        ALREADY_REGISTERED_MSG,
      );
    }
    if (existingPhone) {
      throw authError(
        HttpStatus.CONFLICT,
        'PHONE_ALREADY_REGISTERED',
        'Mobile number is already registered',
      );
    }
    if (pendingAgent) {
      throw authError(
        HttpStatus.CONFLICT,
        'AGENT_PENDING_APPROVAL',
        'An Agent registration request for this email is already pending Admin approval',
      );
    }

    const passwordHash = await bcrypt.hash(dto.password, 10);
    const now = new Date();
    let user: User;
    try {
      user = await this.prisma.user.create({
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
    } catch (err: any) {
      if (
        err instanceof Prisma.PrismaClientKnownRequestError &&
        err.code === 'P2002'
      ) {
        const target = String((err.meta as any)?.target ?? '').toLowerCase();
        if (target.includes('phone')) {
          throw authError(
            HttpStatus.CONFLICT,
            'PHONE_ALREADY_REGISTERED',
            'Mobile number is already registered',
          );
        }
        throw authError(
          HttpStatus.CONFLICT,
          'EMAIL_ALREADY_REGISTERED',
          ALREADY_REGISTERED_MSG,
        );
      }
      throw err;
    }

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
    const email = normalizeEmail(rawIdentifier);
    const user = isGoScrapId
      ? await this.prisma.user.findUnique({
          where: { goScrapId: rawIdentifier.toUpperCase() },
        })
      : await this.findUserByEmailInsensitive(this.prisma, email);
    if (!user && !isGoScrapId) {
      const pendingOrRejected = await this.findLatestAgentRequest(this.prisma, email);
      if (
        pendingOrRejected?.status === 'PENDING' ||
        pendingOrRejected?.status === 'SUBMITTED' ||
        pendingOrRejected?.status === 'UNDER_REVIEW'
      ) {
        throw authError(
          HttpStatus.FORBIDDEN,
          'AGENT_PENDING_APPROVAL',
          'Your Agent registration is awaiting Admin approval.',
        );
      }
      if (pendingOrRejected?.status === 'NEEDS_CORRECTION') {
        throw authError(
          HttpStatus.FORBIDDEN,
          'AGENT_NEEDS_CORRECTION',
          'Your Agent registration needs corrections before approval.',
        );
      }
      if (pendingOrRejected?.status === 'REJECTED') {
        throw authError(
          HttpStatus.FORBIDDEN,
          'AGENT_REJECTED',
          'Your Agent registration request was not approved. Please contact the administrator.',
        );
      }
    }

    if (!user) {
      throw authError(
        HttpStatus.UNAUTHORIZED,
        'INVALID_CREDENTIALS',
        'Invalid email or password',
      );
    }
    if (!user.isActive) {
      throw authError(
        HttpStatus.FORBIDDEN,
        'ACCOUNT_SUSPENDED',
        'Your account has been suspended. Please contact GoScrap Support.',
      );
    }
    if (!user.passwordHash) {
      throw authError(
        HttpStatus.UNAUTHORIZED,
        'INVALID_CREDENTIALS',
        'This account uses Email OTP sign-in. Please sign in with Email OTP or reset your password.',
      );
    }

    const valid = await bcrypt.compare(dto.password, user.passwordHash);
    if (!valid) {
      throw authError(
        HttpStatus.UNAUTHORIZED,
        'INVALID_CREDENTIALS',
        'Invalid email or password',
      );
    }

    if (this.isRegistrationOtpRequired() && !user.isEmailVerified) {
      throw authError(
        HttpStatus.FORBIDDEN,
        'EMAIL_NOT_VERIFIED',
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

  async forgotPassword(rawEmail: string) {
    const email = normalizeEmail(rawEmail);
    const user = await this.findUserByEmailInsensitive(this.prisma, email);
    // Always return a generic OK message to avoid leaking account existence.
    if (!user || !user.isActive) {
      return {
        ok: true,
        message: 'If an active account matches that email, a password reset code has been sent.',
      };
    }

    const now = new Date();
    const expiresMinutes = 10;
    const expiresAt = new Date(now.getTime() + expiresMinutes * 60 * 1000);
    const plainCode = String(randomInt(100000, 1000000));
    const secret = this.config.get<string>('JWT_ACCESS_SECRET', 'dev-access-secret');
    const codeHash = createHmac('sha256', secret)
      .update(`${email}:RESET:${plainCode}`)
      .digest('hex');

    await this.prisma.passwordResetToken.updateMany({
      where: { userId: user.id, usedAt: null },
      data: { usedAt: now },
    });

    const record = await this.prisma.passwordResetToken.create({
      data: {
        userId: user.id,
        email,
        codeHash,
        expiresAt,
      },
    });

    try {
      await this.emailService.sendPasswordResetEmail({
        to: email,
        code: plainCode,
        recipientName: user.fullName,
        expiresMinutes,
      });
    } catch (err) {
      await this.prisma.passwordResetToken.delete({ where: { id: record.id } }).catch(() => undefined);
      throw err;
    }

    return {
      ok: true,
      message: `A 6-digit password reset code has been sent to ${email}.`,
    };
  }

  async resetPassword(
    rawEmail: string,
    rawCode: string,
    newPassword: string,
    confirmPassword?: string,
  ) {
    const email = normalizeEmail(rawEmail);
    const code = (rawCode || '').trim();
    if (!newPassword || newPassword.length < 6) {
      throw new BadRequestException('New password must be at least 6 characters.');
    }
    if (confirmPassword !== undefined && newPassword !== confirmPassword) {
      throw new BadRequestException('Passwords do not match.');
    }

    const now = new Date();
    const record = await this.prisma.passwordResetToken.findFirst({
      where: { email, usedAt: null },
      orderBy: { createdAt: 'desc' },
    });
    if (!record) {
      throw new BadRequestException('No active reset code found. Request a new code.');
    }
    if (record.expiresAt.getTime() <= now.getTime()) {
      throw new BadRequestException('Reset code has expired. Request a new code.');
    }
    if (record.attempts >= record.maxAttempts) {
      throw new HttpException('Maximum reset attempts exceeded. Request a new code.', HttpStatus.TOO_MANY_REQUESTS);
    }

    const secret = this.config.get<string>('JWT_ACCESS_SECRET', 'dev-access-secret');
    const candidateHash = createHmac('sha256', secret)
      .update(`${email}:RESET:${code}`)
      .digest('hex');

    if (!this.otpMatch(record.codeHash, candidateHash)) {
      await this.prisma.passwordResetToken.update({
        where: { id: record.id },
        data: { attempts: { increment: 1 } },
      });
      throw new UnauthorizedException('Incorrect password reset code.');
    }

    const passwordHash = await bcrypt.hash(newPassword, 10);
    await this.prisma.$transaction(async (tx) => {
      const claim = await tx.passwordResetToken.updateMany({
        where: { id: record.id, usedAt: null, expiresAt: { gt: now } },
        data: { usedAt: now },
      });
      if (claim.count !== 1) {
        throw new BadRequestException('Reset code was already used.');
      }
      await tx.user.update({
        where: { id: record.userId },
        data: { passwordHash, mustReauth: false },
      });
      // Invalidate all existing sessions after password change.
      await tx.refreshToken.updateMany({
        where: { userId: record.userId, revokedAt: null },
        data: { revokedAt: now },
      });
    });

    return {
      ok: true,
      message: 'Password updated successfully. Please sign in with your new password.',
    };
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
