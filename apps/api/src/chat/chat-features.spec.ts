import { BadRequestException } from '@nestjs/common';
import { ChatMessageType } from '@prisma/client';
import { ChatService } from './chat.service';
import { isPrivateOrReservedIp, LinkPreviewService } from './link-preview.service';

describe('LinkPreviewService SSRF guards', () => {
  const service = new LinkPreviewService();

  it('blocks loopback, private, link-local, metadata, IPv6 local, and IPv4-mapped private IPs', () => {
    expect(isPrivateOrReservedIp('127.0.0.1')).toBe(true);
    expect(isPrivateOrReservedIp('10.0.0.5')).toBe(true);
    expect(isPrivateOrReservedIp('172.16.0.1')).toBe(true);
    expect(isPrivateOrReservedIp('192.168.1.10')).toBe(true);
    expect(isPrivateOrReservedIp('169.254.169.254')).toBe(true);
    expect(isPrivateOrReservedIp('100.64.0.1')).toBe(true);
    expect(isPrivateOrReservedIp('0.0.0.0')).toBe(true);
    expect(isPrivateOrReservedIp('::1')).toBe(true);
    expect(isPrivateOrReservedIp('fc00::1')).toBe(true);
    expect(isPrivateOrReservedIp('fe80::1')).toBe(true);
    expect(isPrivateOrReservedIp('::ffff:127.0.0.1')).toBe(true);
    expect(isPrivateOrReservedIp('8.8.8.8')).toBe(false);
    expect(isPrivateOrReservedIp('93.184.216.34')).toBe(false);
  });

  it('rejects non-http(s) schemes, localhost, credentials, and non-standard ports', async () => {
    await expect(service.validateSafePublicUrl('javascript:alert(1)')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('file:///etc/passwd')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('http://localhost/admin')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('http://127.0.0.1/internal')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('http://169.254.169.254/latest/meta-data/')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('https://user:pass@example.com/')).rejects.toThrow(BadRequestException);
    await expect(service.validateSafePublicUrl('https://example.com:8443/')).rejects.toThrow(BadRequestException);
  });
});

describe('ChatService (WebRTC ICE config & Stickers)', () => {
  const prevEnv = { ...process.env };

  afterEach(() => {
    process.env = { ...prevEnv };
  });

  it('returns public STUN defaults with hasTurnServer=false when TURN env vars are absent', () => {
    delete process.env.WEBRTC_TURN_URL;
    delete process.env.WEBRTC_TURN_USERNAME;
    delete process.env.WEBRTC_TURN_CREDENTIAL;
    const service = new ChatService({} as any, {} as any, {} as any);
    const cfg = service.getCallIceConfig();
    expect(cfg.hasTurnServer).toBe(false);
    expect(cfg.iceServers.length).toBeGreaterThan(0);
  });

  it('includes TURN server when WEBRTC_TURN_* env vars are set', () => {
    process.env.WEBRTC_TURN_URL = 'turn:turn.example.com:3478';
    process.env.WEBRTC_TURN_USERNAME = 'goscrap';
    process.env.WEBRTC_TURN_CREDENTIAL = 'secret-cred';
    const service = new ChatService({} as any, {} as any, {} as any);
    const cfg = service.getCallIceConfig();
    expect(cfg.hasTurnServer).toBe(true);
    expect(cfg.iceServers).toHaveLength(2);
    expect(cfg.iceServers[1]).toEqual({
      urls: ['turn:turn.example.com:3478'],
      username: 'goscrap',
      credential: 'secret-cred',
    });
  });

  it('returns real DB sticker messages from getConversationMedia(STICKERS)', async () => {
    const now = new Date('2026-12-25T17:00:00.000Z');
    const prisma: any = {
      chatParticipant: {
        findUnique: jest.fn().mockResolvedValue({ conversationId: 'conv-1', userId: 'u1' }),
      },
      chatMessage: {
        findMany: jest.fn().mockResolvedValue([
          {
            id: 'm-st-1',
            body: 'eco_recycle',
            messageType: ChatMessageType.STICKER,
            senderId: 'u1',
            createdAt: now,
            sender: { id: 'u1', fullName: 'Alice' },
          },
        ]),
      },
    };
    const service = new ChatService(prisma, {} as any, {} as any);
    const res = await service.getConversationMedia('u1', 'conv-1', 'STICKERS', undefined, 'https://go-scrap.onrender.com');
    expect(res.category).toBe('STICKERS');
    expect(res.items).toHaveLength(1);
    const first = res.items[0] as any;
    expect(first.fileName).toBe('RECYCLE');
    expect(first.url).toBe('https://go-scrap.onrender.com/api/v1/chat/stickers/asset/eco_recycle.png');
  });
});
