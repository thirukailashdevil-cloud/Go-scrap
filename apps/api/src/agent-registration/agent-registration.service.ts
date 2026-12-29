import { BadRequestException, ConflictException, Inject, Injectable, Logger, NotFoundException, UnauthorizedException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import {
  AgentRegistrationRequest,
  AgentRequestStatus,
  NotificationType,
  OtpPurpose,
  Prisma,
  UserRole,
} from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import { createHmac, timingSafeEqual } from 'crypto';
import { AuditService } from '../audit/audit.service';
import { EmailService } from '../auth/email.service';
import { ChatService } from '../chat/chat.service';
import { NotificationsService } from '../notifications/notifications.service';
import { PrismaService } from '../prisma/prisma.service';
import { STORAGE_SERVICE, StorageService } from '../storage/storage.interface';
import { CreateAgentRequestDto } from './agent-registration.dto';

function maskAadhaarNumber(raw?: string | null): string | null {
  const digits = (raw || '').replace(/\D/g, '');
  if (digits.length < 4) return null;
  return `XXXX-XXXX-${digits.slice(-4)}`;
}

const ALLOWED_DOC_MIMES = new Set([
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
  'image/heic',
  'application/pdf',
]);

function appendHistory(
  existing: any,
  entry: { action: string; actorId?: string | null; reason?: string | null; at?: string },
): Prisma.InputJsonValue {
  const list = Array.isArray(existing) ? [...existing] : [];
  list.push({
    action: entry.action,
    actorId: entry.actorId ?? null,
    reason: entry.reason ?? null,
    at: entry.at ?? new Date().toISOString(),
  });
  return list as Prisma.InputJsonValue;
}

export function sanitizeAgentRequest(
  req: AgentRegistrationRequest & {
    reviewedBy?: {
      id: string;
      fullName: string;
      username?: string | null;
      email?: string | null;
    } | null;
    createdUser?: {
      id: string;
      goScrapId: string;
      email: string;
      role: UserRole;
      isActive: boolean;
    } | null;
  },
) {
  return {
    id: req.id,
    fullName: req.fullName,
    email: req.email,
    phone: req.phone,
    addressLine1: req.addressLine1 ?? null,
    dateOfBirth: (req as any).dateOfBirth ?? null,
    currentAddress: (req as any).currentAddress ?? req.addressLine1 ?? null,
    aadhaarAddress: (req as any).aadhaarAddress ?? null,
    aadhaarMasked: (req as any).aadhaarMasked ?? null,
    city: req.city ?? null,
    state: req.state ?? null,
    pincode: req.pincode ?? null,
    vehicleInfo: req.vehicleInfo ?? null,
    governmentIdNumber: req.governmentIdNumber ?? null,
    hasProfilePhoto: Boolean((req as any).profilePhotoKey),
    hasAadhaarDoc: Boolean((req as any).aadhaarDocKey),
    hasPanDoc: Boolean((req as any).panDocKey),
    hasDrivingLicenseDoc: Boolean((req as any).drivingLicenseDocKey),
    approvalHistory: Array.isArray((req as any).approvalHistoryJson)
      ? (req as any).approvalHistoryJson
      : [],
    documentUrls: Array.isArray(req.documentUrlsJson)
      ? (req.documentUrlsJson as string[])
      : [],
    applicationDetails: req.applicationDetails,
    status: req.status,
    emailVerified: req.emailVerified,
    termsAcceptedAt: req.termsAcceptedAt ?? null,
    submittedAt: req.submittedAt,
    reviewedAt: req.reviewedAt,
    reviewedById: req.reviewedById,
    reviewedBy: req.reviewedBy ?? null,
    rejectionReason: req.rejectionReason,
    correctionNotes: req.correctionNotes ?? null,
    createdUserId: req.createdUserId,
    createdUser: req.createdUser ?? null,
    createdAt: req.createdAt,
    updatedAt: req.updatedAt,
  };
}

@Injectable()
export class AgentRegistrationService {
  private readonly logger = new Logger(AgentRegistrationService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly jwtService: JwtService,
    private readonly config: ConfigService,
    private readonly notifications: NotificationsService,
    private readonly audit: AuditService,
    private readonly emailService: EmailService,
    private readonly chatService: ChatService,
    @Inject(STORAGE_SERVICE) private readonly storage: StorageService,
  ) {}

  async uploadPrivateDocument(file: Express.Multer.File, rawDocType: string) {
    if (!file || !file.buffer || file.buffer.length === 0) {
      throw new BadRequestException('Uploaded document is empty.');
    }
    const sizeBytes = file.size ?? file.buffer.length;
    if (sizeBytes > 10 * 1024 * 1024) {
      throw new BadRequestException('Document exceeds 10 MB limit.');
    }
    const mime = (file.mimetype || '').split(';')[0].trim().toLowerCase();
    if (!ALLOWED_DOC_MIMES.has(mime)) {
      throw new BadRequestException(`Unsupported document type (${mime}). Upload JPG, PNG, WebP, or PDF.`);
    }
    const allowedFolders = new Set(['profile', 'aadhaar', 'pan', 'driving_license', 'other']);
    const folder = allowedFolders.has(rawDocType.toLowerCase()) ? rawDocType.toLowerCase() : 'other';
    const anyStorage = this.storage as any;
    if (typeof anyStorage.savePrivateFile === 'function') {
      const stored = await anyStorage.savePrivateFile(`agent-kyc/${folder}`, file);
      return {
        ok: true,
        docType: folder,
        storageKey: stored.storageKey,
        mimeType: stored.mimeType,
        sizeBytes: stored.sizeBytes,
      };
    }
    throw new BadRequestException('Private document storage driver is not configured.');
  }

  async getSignedDocumentUrls(requestId: string) {
    const req = await this.prisma.agentRegistrationRequest.findUnique({
      where: { id: requestId },
    });
    if (!req) {
      throw new NotFoundException('Agent registration request not found.');
    }
    const anyStorage = this.storage as any;
    const sign = async (key?: string | null): Promise<string | null> => {
      if (!key || typeof anyStorage.createSignedUrl !== 'function') return null;
      return anyStorage.createSignedUrl(key, 300); // 5-minute short-lived URL
    };
    const [profilePhotoUrl, aadhaarDocUrl, panDocUrl, drivingLicenseDocUrl] = await Promise.all([
      sign((req as any).profilePhotoKey),
      sign((req as any).aadhaarDocKey),
      sign((req as any).panDocKey),
      sign((req as any).drivingLicenseDocKey),
    ]);
    return {
      expiresInSeconds: 300,
      aadhaarMasked: (req as any).aadhaarMasked ?? null,
      profilePhotoUrl,
      aadhaarDocUrl,
      panDocUrl,
      drivingLicenseDocUrl,
    };
  }

  private hashOtp(email: string, otp: string): string {
    const secret = this.config.get<string>(
      'JWT_ACCESS_SECRET',
      'dev-access-secret',
    );
    return createHmac('sha256', secret)
      .update(`${email}:${OtpPurpose.AGENT_REGISTER}:${otp}`)
      .digest('hex');
  }

  private otpMatch(expectedHex: string, candidateHex: string): boolean {
    const a = Buffer.from(expectedHex, 'hex');
    const b = Buffer.from(candidateHex, 'hex');
    if (a.length === 0 || a.length !== b.length) return false;
    return timingSafeEqual(a, b);
  }

  private isRegistrationOtpRequired(): boolean {
    return (
      this.config
        .get<string>('REGISTRATION_OTP_REQUIRED', 'false')
        .trim()
        .toLowerCase() === 'true'
    );
  }

  private async verifyEmailOwnership(
    email: string,
    dto: CreateAgentRequestDto,
  ): Promise<boolean> {
    if (dto.verificationToken?.trim()) {
      let payload: any;
      try {
        payload = await this.jwtService.verifyAsync(
          dto.verificationToken.trim(),
          {
            secret: this.config.get<string>(
              'JWT_ACCESS_SECRET',
              'dev-access-secret',
            ),
          },
        );
      } catch {
        throw new UnauthorizedException(
          'Email OTP verification token is invalid or expired. Please verify OTP again.',
        );
      }
      if (
        payload?.purpose !== 'AGENT_REGISTER' ||
        String(payload?.sub || '').toLowerCase() !== email ||
        !payload?.otpId
      ) {
        throw new UnauthorizedException(
          'Email OTP verification proof does not match applicant email.',
        );
      }
      const otpRow = await this.prisma.emailOtp.findFirst({
        where: {
          id: String(payload.otpId),
          email,
          purpose: OtpPurpose.AGENT_REGISTER,
          usedAt: { not: null },
        },
      });
      if (!otpRow) {
        throw new UnauthorizedException(
          'Email OTP verification record not found.',
        );
      }
      return true;
    }

    if (dto.otp?.trim()) {
      const now = new Date();
      const record = await this.prisma.emailOtp.findFirst({
        where: {
          email,
          purpose: OtpPurpose.AGENT_REGISTER,
          usedAt: null,
        },
        orderBy: { createdAt: 'desc' },
      });
      if (!record) {
        throw new BadRequestException(
          'No active OTP found for this email. Request a verification code first.',
        );
      }
      if (record.expiresAt.getTime() <= now.getTime()) {
        throw new BadRequestException('Verification code has expired.');
      }
      if (record.attempts >= record.maxAttempts) {
        throw new UnauthorizedException(
          'Maximum verification attempts exceeded. Request a new OTP.',
        );
      }
      const candidateHash = this.hashOtp(email, dto.otp.trim());
      if (!this.otpMatch(record.otpHash, candidateHash)) {
        await this.prisma.emailOtp.update({
          where: { id: record.id },
          data: { attempts: { increment: 1 } },
        });
        throw new UnauthorizedException('Incorrect verification code.');
      }
      const claim = await this.prisma.emailOtp.updateMany({
        where: { id: record.id, usedAt: null, expiresAt: { gt: now } },
        data: { usedAt: now },
      });
      if (claim.count !== 1) {
        throw new BadRequestException('Verification code already used.');
      }
      return true;
    }

    if (!this.isRegistrationOtpRequired()) {
      return false;
    }

    throw new BadRequestException(
      'Email OTP verification is required before submitting an Agent application.',
    );
  }

  async submitRequest(dto: CreateAgentRequestDto) {
    const email = dto.email.trim().toLowerCase();
    const fullName = dto.fullName.trim();
    const phone = dto.phone.trim();

    if (fullName.length < 2) {
      throw new BadRequestException('Full name must be at least 2 characters.');
    }
    if (phone.replace(/\D/g, '').length < 7) {
      throw new BadRequestException('Enter a valid mobile number.');
    }
    if (
      dto.confirmPassword !== undefined &&
      dto.password !== dto.confirmPassword
    ) {
      throw new BadRequestException('Passwords do not match.');
    }

    const [existingUser, existingPhoneUser, existingPending] = await Promise.all([
      (this.prisma.user as any).findFirst
        ? this.prisma.user.findFirst({
            where: { email: { equals: email, mode: 'insensitive' } },
            select: { id: true },
          })
        : this.prisma.user.findUnique({ where: { email }, select: { id: true } }),
      (this.prisma.user as any).findFirst
        ? this.prisma.user.findFirst({
            where: { phone },
            select: { id: true },
          })
        : Promise.resolve(null),
      this.prisma.agentRegistrationRequest.findFirst({
        where: {
          email: { equals: email, mode: 'insensitive' },
          status: {
            in: [
              AgentRequestStatus.PENDING,
              AgentRequestStatus.SUBMITTED,
              AgentRequestStatus.UNDER_REVIEW,
            ],
          },
        },
        select: { id: true },
      }),
    ]);

    if (existingUser) {
      throw new ConflictException('Email is already registered.');
    }
    if (existingPhoneUser) {
      throw new ConflictException('Mobile number is already registered.');
    }
    if (existingPending) {
      throw new ConflictException(
        'An Agent registration request for this email is already pending Admin approval.',
      );
    }

    const emailVerified = await this.verifyEmailOwnership(email, dto);
    const passwordHash = await bcrypt.hash(dto.password, 10);
    const aadhaarMasked = maskAadhaarNumber(dto.aadhaarNumber);

    // Allow resubmission if an applicant's latest request was NEEDS_CORRECTION.
    const needsCorrectionRow = (this.prisma.agentRegistrationRequest as any).findFirst
      ? await this.prisma.agentRegistrationRequest.findFirst({
          where: { email, status: AgentRequestStatus.NEEDS_CORRECTION },
          orderBy: { submittedAt: 'desc' },
        })
      : null;

    let created: AgentRegistrationRequest;
    try {
      const commonData: any = {
        fullName,
        email,
        phone,
        passwordHash,
        dateOfBirth: dto.dateOfBirth?.trim() || null,
        addressLine1: dto.addressLine1?.trim() || dto.currentAddress?.trim() || null,
        currentAddress: dto.currentAddress?.trim() || dto.addressLine1?.trim() || null,
        aadhaarAddress: dto.aadhaarAddress?.trim() || null,
        ...(aadhaarMasked ? { aadhaarMasked } : {}),
        city: dto.city?.trim() || null,
        state: dto.state?.trim() || null,
        pincode: dto.pincode?.trim() || null,
        vehicleInfo: dto.vehicleInfo?.trim() || null,
        governmentIdNumber: dto.governmentIdNumber?.trim() || null,
        ...(dto.profilePhotoKey?.trim() ? { profilePhotoKey: dto.profilePhotoKey.trim() } : {}),
        ...(dto.aadhaarDocKey?.trim() ? { aadhaarDocKey: dto.aadhaarDocKey.trim() } : {}),
        ...(dto.panDocKey?.trim() ? { panDocKey: dto.panDocKey.trim() } : {}),
        ...(dto.drivingLicenseDocKey?.trim() ? { drivingLicenseDocKey: dto.drivingLicenseDocKey.trim() } : {}),
        ...(dto.fcmToken?.trim() ? { fcmToken: dto.fcmToken.trim() } : {}),
        documentUrlsJson:
          dto.documentUrls && dto.documentUrls.length > 0
            ? (dto.documentUrls.filter((u) => u.startsWith('https://')) as any)
            : undefined,
        applicationDetails: dto.applicationDetails?.trim() || null,
        status: AgentRequestStatus.PENDING,
        emailVerified,
        termsAcceptedAt: dto.termsAccepted ? new Date() : null,
        correctionNotes: null,
        rejectionReason: null,
      };
      if (needsCorrectionRow) {
        created = await this.prisma.agentRegistrationRequest.update({
          where: { id: needsCorrectionRow.id },
          data: {
            ...commonData,
            submittedAt: new Date(),
            approvalHistoryJson: appendHistory((needsCorrectionRow as any).approvalHistoryJson, {
              action: 'RESUBMITTED',
              reason: 'Applicant submitted corrections',
            }),
          },
        });
      } else {
        created = await this.prisma.agentRegistrationRequest.create({
          data: {
            ...commonData,
            approvalHistoryJson: appendHistory([], {
              action: 'SUBMITTED',
              reason: 'Initial application submitted',
            }),
          },
        });
      }
    } catch (err: any) {
      if (
        err instanceof Prisma.PrismaClientKnownRequestError &&
        err.code === 'P2002'
      ) {
        throw new ConflictException(
          'An Agent registration request for this email is already pending Admin approval.',
        );
      }
      throw err;
    }

    const sanitized = sanitizeAgentRequest(created);

    // Notify all active Admin users (DB notification first + FCM push + Socket.IO)
    const admins = await this.prisma.user.findMany({
      where: { role: UserRole.ADMIN, isActive: true },
      select: { id: true },
    });

    for (const admin of admins) {
      await this.notifications
        .notifyUser({
          userId: admin.id,
          type: NotificationType.AGENT_REGISTRATION_REQUEST,
          title: 'New Agent Registration Request',
          body: `${created.fullName} has submitted an Agent registration request. Review and approve or reject the application.`,
          data: {
            type: 'AGENT_REGISTRATION_REQUEST',
            requestId: created.id,
            screen: 'admin_agent_request_detail',
            createdAt: created.submittedAt.toISOString(),
          },
        })
        .catch((err) =>
          this.logger.warn(
            `Admin notification dispatch warning for ${admin.id}: ${err?.message || err}`,
          ),
        );

      this.chatService.emitToUser(admin.id, 'agent_request_created', sanitized);
    }

    return sanitized;
  }

  async getStatusByEmail(rawEmail: string) {
    const email = (rawEmail || '').trim().toLowerCase();
    if (!email || !email.includes('@')) {
      throw new BadRequestException('Provide a valid applicant email address.');
    }

    const latest = await this.prisma.agentRegistrationRequest.findFirst({
      where: { email },
      orderBy: { submittedAt: 'desc' },
      include: {
        createdUser: {
          select: { id: true, goScrapId: true, role: true, isActive: true },
        },
      },
    });

    if (!latest) {
      return {
        exists: false,
        status: 'NONE',
        message: 'No Agent registration request found for this email.',
      };
    }

    const message =
      latest.status === AgentRequestStatus.PENDING ||
      latest.status === AgentRequestStatus.SUBMITTED ||
      latest.status === AgentRequestStatus.UNDER_REVIEW
        ? 'Your Agent registration is awaiting Admin approval.'
        : latest.status === AgentRequestStatus.NEEDS_CORRECTION
          ? `Corrections requested: ${latest.correctionNotes || 'Please update your application details.'}`
          : latest.status === AgentRequestStatus.APPROVED
            ? 'Your Agent registration request is approved. You may sign in with your registered email or GoScrap ID and password.'
            : 'Your Agent registration request was not approved. Please contact the administrator.';

    return {
      exists: true,
      id: latest.id,
      status: latest.status,
      emailVerified: latest.emailVerified,
      submittedAt: latest.submittedAt,
      reviewedAt: latest.reviewedAt,
      rejectionReason: latest.rejectionReason,
      correctionNotes: latest.correctionNotes ?? null,
      goScrapId: latest.createdUser?.goScrapId ?? null,
      message,
    };
  }

  async listRequests(status?: AgentRequestStatus) {
    const rows = await this.prisma.agentRegistrationRequest.findMany({
      where: status ? { status } : undefined,
      orderBy: [{ submittedAt: 'desc' }],
      include: {
        reviewedBy: {
          select: { id: true, fullName: true, username: true },
        },
        createdUser: {
          select: {
            id: true,
            goScrapId: true,
            email: true,
            role: true,
            isActive: true,
          },
        },
      },
    });
    return rows.map(sanitizeAgentRequest);
  }

  async getRequestById(id: string) {
    const row = await this.prisma.agentRegistrationRequest.findUnique({
      where: { id },
      include: {
        reviewedBy: {
          select: { id: true, fullName: true, username: true },
        },
        createdUser: {
          select: {
            id: true,
            goScrapId: true,
            email: true,
            role: true,
            isActive: true,
          },
        },
      },
    });
    if (!row) {
      throw new NotFoundException('Agent registration request not found.');
    }
    return sanitizeAgentRequest(row);
  }

  async approveRequest(adminId: string, requestId: string) {
    const now = new Date();

    const { approvedRequest, agentUser } = await this.prisma.$transaction(
      async (tx) => {
        const current = await tx.agentRegistrationRequest.findUnique({
          where: { id: requestId },
        });
        if (!current) {
          throw new NotFoundException('Agent registration request not found.');
        }
        const approvableStatuses: AgentRequestStatus[] = [
          AgentRequestStatus.PENDING,
          AgentRequestStatus.SUBMITTED,
          AgentRequestStatus.UNDER_REVIEW,
        ];
        if (!approvableStatuses.includes(current.status)) {
          throw new ConflictException(
            `Agent registration request is already ${current.status}.`,
          );
        }
        if (this.isRegistrationOtpRequired() && !current.emailVerified) {
          throw new BadRequestException(
            'Applicant email is not verified and cannot be approved.',
          );
        }
        if (!current.passwordHash) {
          throw new BadRequestException(
            'Applicant credentials are missing from the request.',
          );
        }

        const existingUser = await tx.user.findUnique({
          where: { email: current.email },
          select: { id: true },
        });
        if (existingUser) {
          throw new ConflictException(
            'A user account with this email already exists.',
          );
        }

        // Atomic conditional claim prevents concurrent double-approval race
        const claimed = await tx.agentRegistrationRequest.updateMany({
          where: { id: requestId, status: { in: approvableStatuses } },
          data: {
            status: AgentRequestStatus.APPROVED,
            reviewedById: adminId,
            reviewedAt: now,
          },
        });
        if (claimed.count !== 1) {
          throw new ConflictException(
            'Agent registration request was already processed.',
          );
        }

        const createdAgent = await tx.user.create({
          data: {
            email: current.email,
            fullName: current.fullName,
            phone: current.phone,
            passwordHash: current.passwordHash,
            role: UserRole.PICKUP_AGENT,
            isEmailVerified: current.emailVerified,
            isActive: true,
          },
          select: {
            id: true,
            goScrapId: true,
            email: true,
            fullName: true,
            phone: true,
            role: true,
            isActive: true,
            isEmailVerified: true,
            createdAt: true,
          },
        });

        const updatedReq = await tx.agentRegistrationRequest.update({
          where: { id: requestId },
          data: {
            createdUserId: createdAgent.id,
            passwordHash: null, // Clear sensitive hash from pending request
            approvalHistoryJson: appendHistory((current as any).approvalHistoryJson, {
              action: 'APPROVED',
              actorId: adminId,
              reason: `Created agent account ${createdAgent.goScrapId}`,
            }),
          },
          include: {
            reviewedBy: {
              select: { id: true, fullName: true, username: true },
            },
            createdUser: {
              select: {
                id: true,
                goScrapId: true,
                email: true,
                role: true,
                isActive: true,
              },
            },
          },
        });

        await tx.auditLog.create({
          data: {
            actorId: adminId,
            action: 'APPROVE_AGENT_REGISTRATION',
            entityType: 'agent_registration_requests',
            entityId: requestId,
            metadataJson: {
              createdUserId: createdAgent.id,
              goScrapId: createdAgent.goScrapId,
              email: createdAgent.email,
            },
          },
        });

        return { approvedRequest: updatedReq, agentUser: createdAgent };
      },
    );

    // Exact required welcome notification upon Agent approval (DB + pre-first-login FCM + email fallback)
    const welcomeTitle = 'Welcome to GoScrap!';
    const welcomeBody =
      'Your GoScrap Agent account has been created successfully. Welcome to GoScrap! You can now log in and start receiving pickup assignments.';

    await this.notifications
      .notifyUser({
        userId: agentUser.id,
        type: NotificationType.SYSTEM,
        title: welcomeTitle,
        body: welcomeBody,
        data: {
          type: 'AGENT_APPROVED',
          goScrapId: agentUser.goScrapId,
        },
      })
      .catch(() => undefined);

    const applicantFcm = (approvedRequest as any).fcmToken as string | null | undefined;
    const anyNotif = this.notifications as any;
    if (applicantFcm && typeof anyNotif.sendDirectTokenPush === 'function') {
      await anyNotif
        .sendDirectTokenPush({
          token: applicantFcm,
          title: welcomeTitle,
          body: welcomeBody,
          data: {
            type: 'AGENT_APPROVED',
            goScrapId: agentUser.goScrapId,
          },
        })
        .catch((err: any) =>
          this.logger.warn(`Pre-login welcome FCM push failed: ${err?.message || err}`),
        );
    }

    await this.emailService
      .sendAgentDecisionEmail({
        to: agentUser.email,
        applicantName: agentUser.fullName,
        approved: true,
        goScrapId: agentUser.goScrapId,
      })
      .catch((err) =>
        this.logger.warn(
          `Approval email could not be sent (account still created): ${err?.message || err}`,
        ),
      );

    return {
      request: sanitizeAgentRequest(approvedRequest),
      agentUser,
    };
  }

  async rejectRequest(
    adminId: string,
    requestId: string,
    rejectionReason: string,
  ) {
    const cleanedReason = rejectionReason.trim();
    if (cleanedReason.length < 3) {
      throw new BadRequestException(
        'Rejection reason must be at least 3 characters.',
      );
    }

    const now = new Date();
    const rejected = await this.prisma.$transaction(async (tx) => {
      const current = await tx.agentRegistrationRequest.findUnique({
        where: { id: requestId },
      });
      if (!current) {
        throw new NotFoundException('Agent registration request not found.');
      }
      const rejectableStatuses: AgentRequestStatus[] = [
        AgentRequestStatus.PENDING,
        AgentRequestStatus.SUBMITTED,
        AgentRequestStatus.UNDER_REVIEW,
      ];
      if (!rejectableStatuses.includes(current.status)) {
        throw new ConflictException(
          `Agent registration request is already ${current.status}.`,
        );
      }

      const claimed = await tx.agentRegistrationRequest.updateMany({
        where: { id: requestId, status: { in: rejectableStatuses } },
        data: {
          status: AgentRequestStatus.REJECTED,
          reviewedById: adminId,
          reviewedAt: now,
          rejectionReason: cleanedReason,
          passwordHash: null, // Remove temporary password hash on rejection
          approvalHistoryJson: appendHistory((current as any).approvalHistoryJson, {
            action: 'REJECTED',
            actorId: adminId,
            reason: cleanedReason,
          }),
        },
      });
      if (claimed.count !== 1) {
        throw new ConflictException(
          'Agent registration request was already processed.',
        );
      }

      await tx.auditLog.create({
        data: {
          actorId: adminId,
          action: 'REJECT_AGENT_REGISTRATION',
          entityType: 'agent_registration_requests',
          entityId: requestId,
          metadataJson: { email: current.email, rejectionReason: cleanedReason },
        },
      });

      return tx.agentRegistrationRequest.findUniqueOrThrow({
        where: { id: requestId },
        include: {
          reviewedBy: {
            select: { id: true, fullName: true, username: true },
          },
          createdUser: {
            select: {
              id: true,
              goScrapId: true,
              email: true,
              role: true,
              isActive: true,
            },
          },
        },
      });
    });

      await this.emailService
        .sendAgentDecisionEmail({
          to: rejected.email,
          applicantName: rejected.fullName,
          approved: false,
          reason: cleanedReason,
        })
        .catch((err) =>
          this.logger.warn(
            `Rejection email could not be sent: ${err?.message || err}`,
          ),
        );

    return sanitizeAgentRequest(rejected);
  }

  async requestCorrection(
    adminId: string,
    requestId: string,
    correctionNotes: string,
  ) {
    const cleanedNotes = correctionNotes.trim();
    if (cleanedNotes.length < 3) {
      throw new BadRequestException(
        'Correction notes must be at least 3 characters.',
      );
    }

    const now = new Date();
    const updated = await this.prisma.$transaction(async (tx) => {
      const current = await tx.agentRegistrationRequest.findUnique({
        where: { id: requestId },
      });
      if (!current) {
        throw new NotFoundException('Agent registration request not found.');
      }
      if (
        current.status === AgentRequestStatus.APPROVED ||
        current.status === AgentRequestStatus.REJECTED
      ) {
        throw new ConflictException(
          `Cannot request corrections for a ${current.status} request.`,
        );
      }

      const row = await tx.agentRegistrationRequest.update({
        where: { id: requestId },
        data: {
          status: AgentRequestStatus.NEEDS_CORRECTION,
          correctionNotes: cleanedNotes,
          reviewedById: adminId,
          reviewedAt: now,
          approvalHistoryJson: appendHistory((current as any).approvalHistoryJson, {
            action: 'CORRECTION_REQUESTED',
            actorId: adminId,
            reason: cleanedNotes,
          }),
        },
        include: {
          reviewedBy: {
            select: { id: true, fullName: true, username: true },
          },
          createdUser: {
            select: {
              id: true,
              goScrapId: true,
              email: true,
              role: true,
              isActive: true,
            },
          },
        },
      });

      await tx.auditLog.create({
        data: {
          actorId: adminId,
          action: 'REQUEST_CORRECTION_AGENT_REGISTRATION',
          entityType: 'agent_registration_requests',
          entityId: requestId,
          metadataJson: { email: current.email, correctionNotes: cleanedNotes },
        },
      });

      return row;
    });

    await this.emailService
      .sendAgentDecisionEmail({
        to: updated.email,
        applicantName: updated.fullName,
        approved: false,
        reason: `Correction requested: ${cleanedNotes}`,
      })
      .catch((err) =>
        this.logger.warn(
          `Correction email could not be sent: ${err?.message || err}`,
        ),
      );

    return sanitizeAgentRequest(updated);
  }
}
