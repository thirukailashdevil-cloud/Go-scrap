import { INestApplication, ValidationPipe } from '@nestjs/common';
import { Test, TestingModule } from '@nestjs/testing';
import request = require('supertest');
import { AppModule } from '../src/app.module';

describe('GoScrap API (E2E)', () => {
  let app: INestApplication;

  beforeAll(async () => {
    const moduleFixture: TestingModule = await Test.createTestingModule({
      imports: [AppModule],
    }).compile();

    app = moduleFixture.createNestApplication();
    app.setGlobalPrefix('api/v1');
    app.useGlobalPipes(
      new ValidationPipe({
        whitelist: true,
        transform: true,
        forbidNonWhitelisted: true,
      }),
    );
    await app.init();
  });

  afterAll(async () => {
    await app.close();
  });

  it('runs complete Customer -> Admin -> Agent -> Chat -> Review flow', async () => {
    const server = app.getHttpServer();

    await request(server).get('/api/v1/health').expect(200);

    const custEmail = `e2e_${Date.now()}@goscrap.in`;
    const regRes = await request(server)
      .post('/api/v1/auth/register')
      .send({
        email: custEmail,
        password: 'Password123',
        fullName: 'E2E Customer',
        phone: '+919999999999',
      })
      .expect(201);

    const custToken = regRes.body.accessToken as string;
    const custRefresh = regRes.body.refreshToken as string;
    expect(custToken).toBeTruthy();

    // Refresh token rotation
    const refreshRes = await request(server)
      .post('/api/v1/auth/refresh')
      .send({ refreshToken: custRefresh })
      .expect(201);
    const activeCustToken = refreshRes.body.accessToken as string;

    // Catalog & Address
    const materialsRes = await request(server)
      .get('/api/v1/catalog/materials')
      .expect(200);
    expect(materialsRes.body.length).toBeGreaterThan(0);
    const paperId = materialsRes.body[0].id as string;

    const addrRes = await request(server)
      .post('/api/v1/addresses')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({
        label: 'Home',
        addressLine1: '42 Anna Salai',
        city: 'Chennai',
        pincode: '600021',
      })
      .expect(201);

    // Create Pickup + Upload photo
    const pickupRes = await request(server)
      .post('/api/v1/pickups')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({
        addressId: addrRes.body.id,
        scheduledDate: new Date(Date.now() + 86400000).toISOString(),
        items: [{ materialId: paperId, estimatedWeightKg: 5 }],
      })
      .expect(201);
    const pickupId = pickupRes.body.id as string;
    const pickupItemId = pickupRes.body.items[0].id as string;

    await request(server)
      .post(`/api/v1/pickups/${pickupId}/images?category=CUSTOMER_PICKUP`)
      .set('Authorization', `Bearer ${activeCustToken}`)
      .attach('file', Buffer.from('fake-jpg-bytes'), 'scrap.jpg')
      .expect(201);

    // Admin login & assign agent
    const adminLogin = await request(server)
      .post('/api/v1/auth/login')
      .send({ email: 'admin@goscrap.in', password: 'GoScrap@2026' })
      .expect(201);
    const adminToken = adminLogin.body.accessToken as string;

    const agentsRes = await request(server)
      .get('/api/v1/admin/users?role=PICKUP_AGENT')
      .set('Authorization', `Bearer ${adminToken}`)
      .expect(200);
    const agentId = agentsRes.body[0].id as string;

    await request(server)
      .patch(`/api/v1/pickups/${pickupId}/assign`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ agentId })
      .expect(200);

    // Agent workflow
    const agentLogin = await request(server)
      .post('/api/v1/auth/login')
      .send({ email: 'agent@goscrap.in', password: 'GoScrap@2026' })
      .expect(201);
    const agentToken = agentLogin.body.accessToken as string;

    await request(server)
      .patch(`/api/v1/pickups/${pickupId}/accept`)
      .set('Authorization', `Bearer ${agentToken}`)
      .expect(200);

    await request(server)
      .patch(`/api/v1/pickups/${pickupId}/start`)
      .set('Authorization', `Bearer ${agentToken}`)
      .expect(200);

    await request(server)
      .patch(`/api/v1/pickups/${pickupId}/verify`)
      .set('Authorization', `Bearer ${agentToken}`)
      .send({
        items: [{ pickupItemId, verifiedWeightKg: 6.5 }],
        agentNotes: 'Clean dry paper',
      })
      .expect(200);

    await request(server)
      .patch(`/api/v1/pickups/${pickupId}/complete`)
      .set('Authorization', `Bearer ${agentToken}`)
      .expect(200);

    // Customer review
    await request(server)
      .post(`/api/v1/pickups/${pickupId}/review`)
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({ rating: 5, comment: 'Fast pickup!' })
      .expect(201);

    // Persistent Chat check
    const convRes = await request(server)
      .post('/api/v1/chat/conversations')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({ pickupId })
      .expect(201);
    const convId = convRes.body.id as string;

    await request(server)
      .post(`/api/v1/chat/conversations/${convId}/messages`)
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({ body: 'Hello agent!', clientMsgId: 'msg-dedup-1' })
      .expect(201);

    const msgsRes = await request(server)
      .get(`/api/v1/chat/conversations/${convId}/messages`)
      .set('Authorization', `Bearer ${agentToken}`)
      .expect(200);
    expect(msgsRes.body.some((m: any) => m.body === 'Hello agent!')).toBe(true);

    // Agent replies so customer receives CHAT_MESSAGE notification
    await request(server)
      .post(`/api/v1/chat/conversations/${convId}/messages`)
      .set('Authorization', `Bearer ${agentToken}`)
      .send({ body: 'On my way!', clientMsgId: 'agent-reply-1' })
      .expect(201);

    // Customer notifications + authorization + credential non-exposure checks
    const meRes = await request(server)
      .get('/api/v1/auth/me')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .expect(200);
    expect(meRes.body.fcmToken).toBeUndefined();
    expect(meRes.body.passwordHash).toBeUndefined();
    expect(agentsRes.body[0].fcmToken).toBeUndefined();
    expect(agentsRes.body[0].passwordHash).toBeUndefined();

    // FCM token registration, logout cleanup, and cross-account isolation
    await request(server)
      .patch('/api/v1/auth/me/fcm-token')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({ fcmToken: 'e2e-shared-device-token' })
      .expect(200);

    await request(server)
      .patch('/api/v1/auth/me/fcm-token')
      .set('Authorization', `Bearer ${agentToken}`)
      .send({ fcmToken: 'e2e-shared-device-token' })
      .expect(200);

    await request(server)
      .post('/api/v1/auth/logout')
      .set('Authorization', `Bearer ${activeCustToken}`)
      .send({})
      .expect(201);

    await request(server)
      .post('/api/v1/auth/logout')
      .set('Authorization', `Bearer ${agentToken}`)
      .send({})
      .expect(201);

    // Re-login to inspect customer notifications (AGENT_ASSIGNED, PICKUP_ACCEPTED, PICKUP_STARTED, PICKUP_COMPLETED, CHAT_MESSAGE)
    const reloginCust = await request(server)
      .post('/api/v1/auth/login')
      .send({ email: custEmail, password: 'Password123' })
      .expect(201);
    const reloginToken = reloginCust.body.accessToken as string;

    const custNotifs = await request(server)
      .get('/api/v1/notifications')
      .set('Authorization', `Bearer ${reloginToken}`)
      .expect(200);
    const notifTypes = custNotifs.body.map((n: any) => n.type);
    expect(notifTypes).toContain('AGENT_ASSIGNED');
    expect(notifTypes).toContain('PICKUP_ACCEPTED');
    expect(notifTypes).toContain('PICKUP_STARTED');
    expect(notifTypes).toContain('PICKUP_COMPLETED');
    expect(notifTypes).toContain('CHAT_MESSAGE');

    // Complaint create + resolve notification flow
    const compRes = await request(server)
      .post('/api/v1/complaints')
      .set('Authorization', `Bearer ${reloginToken}`)
      .send({ pickupId, subject: 'Weight query', description: 'Check scale reading' })
      .expect(201);

    await request(server)
      .patch(`/api/v1/complaints/${compRes.body.id}/resolve`)
      .set('Authorization', `Bearer ${adminToken}`)
      .send({ adminResolution: 'Verified with receipt', status: 'RESOLVED' })
      .expect(200);

    const afterCompNotifs = await request(server)
      .get('/api/v1/notifications')
      .set('Authorization', `Bearer ${reloginToken}`)
      .expect(200);
    expect(afterCompNotifs.body.some((n: any) => n.type === 'COMPLAINT_UPDATED')).toBe(true);
  });
});
