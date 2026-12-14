import { INestApplication, ValidationPipe } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtModule, JwtService } from '@nestjs/jwt';
import { PassportModule } from '@nestjs/passport';
import { Test } from '@nestjs/testing';
import { UserRole } from '@prisma/client';
import * as request from 'supertest';
import { AgentRegistrationController } from '../agent-registration/agent-registration.controller';
import { AgentRegistrationService } from '../agent-registration/agent-registration.service';
import { upsertUserFcmDevice } from '../notifications/device-token.helper';
import { NotificationsController } from '../notifications/notifications.controller';
import { NotificationsService } from '../notifications/notifications.service';
import { PrismaService } from '../prisma/prisma.service';
import { AuthController } from './auth.controller';
import { AuthService } from './auth.service';
import { JwtStrategy } from './jwt.strategy';

describe('HTTP API Route & Strict DTO Contracts (/api/v1)', () => {
  let app: INestApplication;
  let jwtService: JwtService;

  const mockAuthService = {
    isRegistrationOtpRequired: jest.fn().mockReturnValue(false),
    sendOtp: jest.fn(),
    verifyOtp: jest.fn(),
    register: jest.fn().mockResolvedValue({
      requiresOtpVerification: false,
      accessToken: 'cust-jwt',
      refreshToken: 'cust-refresh',
      expiresIn: '15m',
      user: {
        id: 'cust-1',
        goScrapId: 'GS-100010',
        email: 'cust.new@goscrap.in',
        role: UserRole.CUSTOMER,
        fullName: 'Customer One',
      },
    }),
    login: jest.fn().mockResolvedValue({
      accessToken: 'login-jwt',
      refreshToken: 'login-refresh',
      expiresIn: '15m',
      user: {
        id: 'cust-1',
        goScrapId: 'GS-100010',
        email: 'cust.new@goscrap.in',
        role: UserRole.CUSTOMER,
        fullName: 'Customer One',
      },
    }),
    adminLogin: jest.fn().mockResolvedValue({
      accessToken: 'admin-jwt',
      refreshToken: 'admin-refresh',
      expiresIn: '15m',
      user: {
        id: 'admin-1',
        goScrapId: 'GS-100001',
        username: 'Nithu',
        email: 'admin@goscrap.in',
        role: UserRole.ADMIN,
        fullName: 'GoScrap Admin',
      },
    }),
  };

  const mockAgentRegService = {
    submitRequest: jest.fn().mockResolvedValue({
      id: 'req-1',
      fullName: 'Applicant Agent',
      email: 'agent.app@goscrap.in',
      phone: '+919876543210',
      status: 'PENDING',
      emailVerified: false,
      submittedAt: new Date().toISOString(),
    }),
    getStatusByEmail: jest.fn(),
  };

  const mockNotificationsService = {
    listForUser: jest.fn().mockResolvedValue([]),
    markAllRead: jest.fn().mockResolvedValue({ ok: true }),
    markRead: jest.fn().mockResolvedValue({ ok: true }),
    registerDevice: jest.fn().mockResolvedValue({ ok: true }),
    deactivateDevice: jest.fn().mockResolvedValue({ ok: true }),
  };

  const mockPrisma = {
    user: {
      findUnique: jest.fn().mockImplementation(({ where }) => {
        if (where?.id === 'cust-1') {
          return Promise.resolve({
            id: 'cust-1',
            email: 'cust.new@goscrap.in',
            role: UserRole.CUSTOMER,
            fullName: 'Customer One',
            isActive: true,
          });
        }
        return Promise.resolve(null);
      }),
    },
  };

  beforeAll(async () => {
    const moduleRef = await Test.createTestingModule({
      imports: [
        PassportModule.register({ defaultStrategy: 'jwt' }),
        JwtModule.register({
          secret: 'test-access-secret',
          signOptions: { expiresIn: '15m' },
        }),
      ],
      controllers: [
        AuthController,
        AgentRegistrationController,
        NotificationsController,
      ],
      providers: [
        JwtStrategy,
        {
          provide: ConfigService,
          useValue: {
            get: (key: string, fallback?: string) =>
              key === 'JWT_ACCESS_SECRET' ? 'test-access-secret' : fallback,
          },
        },
        { provide: PrismaService, useValue: mockPrisma },
        { provide: AuthService, useValue: mockAuthService },
        { provide: AgentRegistrationService, useValue: mockAgentRegService },
        { provide: NotificationsService, useValue: mockNotificationsService },
      ],
    }).compile();

    app = moduleRef.createNestApplication();
    app.setGlobalPrefix('api/v1');
    app.useGlobalPipes(
      new ValidationPipe({
        whitelist: true,
        transform: true,
        forbidNonWhitelisted: true,
      }),
    );
    await app.init();
    jwtService = moduleRef.get(JwtService);
  });

  afterAll(async () => {
    await app.close();
  });

  beforeEach(() => {
    jest.clearAllMocks();
  });

  it('accepts strict Android Customer registration payload on POST /api/v1/auth/register', async () => {
    const res = await request(app.getHttpServer())
      .post('/api/v1/auth/register')
      .send({
        email: 'cust.new@goscrap.in',
        password: 'Password@123',
        fullName: 'Customer One',
        phone: '+919876543210',
        deviceInfo: 'Motorola Edge 70 Fusion',
      })
      .expect(201);

    expect(res.body.accessToken).toBe('cust-jwt');
    expect(mockAuthService.register).toHaveBeenCalledWith(
      {
        email: 'cust.new@goscrap.in',
        password: 'Password@123',
        fullName: 'Customer One',
        phone: '+919876543210',
        deviceInfo: 'Motorola Edge 70 Fusion',
      },
      expect.any(String),
    );
  });

  it('rejects unknown properties under global forbidNonWhitelisted pipe', async () => {
    const res = await request(app.getHttpServer())
      .post('/api/v1/auth/register')
      .send({
        email: 'cust.new@goscrap.in',
        password: 'Password@123',
        fullName: 'Customer One',
        unexpectedExtraField: 'should-fail',
      })
      .expect(400);

    expect(JSON.stringify(res.body.message)).toContain(
      'property unexpectedExtraField should not exist',
    );
  });

  it('serves POST /api/v1/auth/admin/login with username + password', async () => {
    const res = await request(app.getHttpServer())
      .post('/api/v1/auth/admin/login')
      .send({
        username: 'Nithu',
        password: 'ValidPassword123!',
        deviceInfo: 'Motorola Edge 70 Fusion',
        deviceId: 'dev-uuid-1234',
        deviceName: 'Motorola Edge 70 Fusion',
        fcmToken: 'fcm_token_sample_123456',
      })
      .expect(201);

    expect(res.body.user.role).toBe(UserRole.ADMIN);
    expect(mockAuthService.adminLogin).toHaveBeenCalled();
  });

  it('serves POST /api/v1/agent-registration/request for clean Android payload', async () => {
    const res = await request(app.getHttpServer())
      .post('/api/v1/agent-registration/request')
      .send({
        fullName: 'Applicant Agent',
        email: 'agent.app@goscrap.in',
        phone: '+919876543210',
        password: 'Password@123',
        applicationDetails: 'North zone pickup van',
      })
      .expect(201);

    expect(res.body.status).toBe('PENDING');
    expect(mockAgentRegService.submitRequest).toHaveBeenCalledWith({
      fullName: 'Applicant Agent',
      email: 'agent.app@goscrap.in',
      phone: '+919876543210',
      password: 'Password@123',
      applicationDetails: 'North zone pickup van',
    });
  });

  it('requires JWT on POST /api/v1/notifications/devices/register and registers device when authenticated', async () => {
    await request(app.getHttpServer())
      .post('/api/v1/notifications/devices/register')
      .send({
        fcmToken: 'fcm_token_sample_123456',
        deviceId: 'android-device-uuid-1',
      })
      .expect(401);

    const token = await jwtService.signAsync({
      sub: 'cust-1',
      email: 'cust.new@goscrap.in',
      role: UserRole.CUSTOMER,
    });

    const res = await request(app.getHttpServer())
      .post('/api/v1/notifications/devices/register')
      .set('Authorization', `Bearer ${token}`)
      .send({
        fcmToken: 'fcm_token_sample_123456',
        deviceId: 'android-device-uuid-1',
        deviceName: 'Motorola Edge 70 Fusion',
        platform: 'android',
      })
      .expect(201);

    expect(res.body).toEqual({ ok: true });
    expect(mockNotificationsService.registerDevice).toHaveBeenCalledWith(
      'cust-1',
      {
        fcmToken: 'fcm_token_sample_123456',
        deviceId: 'android-device-uuid-1',
        deviceName: 'Motorola Edge 70 Fusion',
        platform: 'android',
      },
    );
  });

  it('upsertUserFcmDevice clears previous owner token and avoids duplicate active records', async () => {
    const prisma: any = {
      user: {
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        update: jest.fn().mockResolvedValue({ id: 'cust-2' }),
      },
      userDevice: {
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        upsert: jest.fn().mockResolvedValue({ id: 'dev-1' }),
      },
    };

    const result = await upsertUserFcmDevice(prisma, 'cust-2', {
      fcmToken: 'shared-device-fcm-token',
      deviceId: 'android-uuid-99',
      deviceName: 'Moto Edge',
      platform: 'android',
    });

    expect(result).toEqual({ ok: true });
    expect(prisma.user.updateMany).toHaveBeenCalledWith({
      where: { fcmToken: 'shared-device-fcm-token', id: { not: 'cust-2' } },
      data: { fcmToken: null },
    });
    expect(prisma.userDevice.updateMany).toHaveBeenCalledWith({
      where: {
        fcmToken: 'shared-device-fcm-token',
        userId: { not: 'cust-2' },
      },
      data: { isActive: false, fcmToken: null },
    });
    expect(prisma.userDevice.upsert).toHaveBeenCalled();
  });
});
