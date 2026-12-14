import { ServiceUnavailableException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { EmailService } from './email.service';

const mockSend = jest.fn();

jest.mock('resend', () => ({
  Resend: jest.fn().mockImplementation(() => ({
    emails: { send: mockSend },
  })),
}));

describe('EmailService (Resend HTTPS SDK)', () => {
  beforeEach(() => {
    mockSend.mockReset();
  });

  const makeConfig = (values: Record<string, string>) =>
    ({
      get: jest.fn((key: string, fallback = '') => values[key] ?? fallback),
    }) as unknown as ConfigService;

  it('sends OTP email via Resend SDK using EMAIL_FROM and logs messageId without exposing OTP', async () => {
    mockSend.mockResolvedValueOnce({ data: { id: 're_msg_123' }, error: null });
    const service = new EmailService(
      makeConfig({
        RESEND_API_KEY: 're_test_key',
        EMAIL_FROM: 'GoScrap <no-reply@mail.example.com>',
      }),
    );

    const logSpy = jest.spyOn((service as any).logger, 'log').mockImplementation();

    await service.sendOtpEmail({
      to: 'customer@example.com',
      otp: '948271',
      purpose: 'REGISTER',
      recipientName: 'Ananya',
      expiresMinutes: 5,
    });

    expect(mockSend).toHaveBeenCalledWith(
      expect.objectContaining({
        from: 'GoScrap <no-reply@mail.example.com>',
        to: ['customer@example.com'],
        subject: 'GoScrap – Your Email Verification Code',
        text: expect.stringContaining('GoScrap support will never ask you for your OTP.'),
        html: expect.stringContaining('#ffffff'),
      }),
    );
    expect(logSpy).toHaveBeenCalledWith(
      expect.stringContaining('messageId=re_msg_123'),
    );
    const logged = logSpy.mock.calls.flat().join(' ');
    expect(logged).not.toContain('948271');
    expect(logged).not.toContain('re_test_key');
  });

  it('defaults sender to GoScrap <no-reply@mail.zovial.in> when EMAIL_FROM is unset', async () => {
    mockSend.mockResolvedValueOnce({ data: { id: 're_msg_456' }, error: null });
    const service = new EmailService(
      makeConfig({ RESEND_API_KEY: 're_test_key' }),
    );
    await service.sendOtpEmail({
      to: 'agent@example.com',
      otp: '654321',
      purpose: 'AGENT_REGISTER',
      expiresMinutes: 5,
    });
    expect(mockSend).toHaveBeenCalledWith(
      expect.objectContaining({
        from: 'GoScrap <no-reply@mail.zovial.in>',
        subject: 'GoScrap – Your Email Verification Code',
      }),
    );
  });

  it('throws ServiceUnavailableException when Resend returns an API error', async () => {
    mockSend.mockResolvedValueOnce({
      data: null,
      error: { message: 'Domain not verified' },
    });
    const service = new EmailService(
      makeConfig({
        RESEND_API_KEY: 're_test_key',
        EMAIL_FROM: 'GoScrap <no-reply@mail.example.com>',
      }),
    );

    await expect(
      service.sendOtpEmail({
        to: 'customer@example.com',
        otp: '112233',
        purpose: 'AGENT_REGISTER',
        expiresMinutes: 5,
      }),
    ).rejects.toThrow(ServiceUnavailableException);
  });

  it('throws ServiceUnavailableException when RESEND_API_KEY and SMTP credentials are absent', async () => {
    const service = new EmailService(makeConfig({}));

    expect(service.isConfigured()).toBe(false);
    await expect(
      service.sendOtpEmail({
        to: 'customer@example.com',
        otp: '112233',
        purpose: 'REGISTER',
        expiresMinutes: 5,
      }),
    ).rejects.toThrow(ServiceUnavailableException);
  });
});
