import {
  Injectable,
  Logger,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import * as nodemailer from 'nodemailer';

export interface SendOtpEmailParams {
  to: string;
  otp: string;
  purpose: 'REGISTER' | 'LOGIN';
  recipientName?: string;
  expiresMinutes: number;
}

@Injectable()
export class EmailService {
  private readonly logger = new Logger(EmailService.name);

  constructor(private readonly config: ConfigService) {}

  isConfigured(): boolean {
    const smtpHost = this.config.get<string>('SMTP_HOST', '').trim();
    const smtpUser = this.config.get<string>('SMTP_USER', '').trim();
    const smtpPass = this.config.get<string>('SMTP_PASS', '').trim();
    const resendKey = this.config.get<string>('RESEND_API_KEY', '').trim();
    return Boolean((smtpHost && smtpUser && smtpPass) || resendKey);
  }

  async sendOtpEmail(params: SendOtpEmailParams): Promise<void> {
    const smtpHost = this.config.get<string>('SMTP_HOST', '').trim();
    const smtpPort = Number(this.config.get<string>('SMTP_PORT', '465'));
    const smtpSecureRaw = this.config.get<string>('SMTP_SECURE', 'true');
    const smtpSecure =
      smtpSecureRaw.toLowerCase() === 'true' || smtpPort === 465;
    const smtpUser = this.config.get<string>('SMTP_USER', '').trim();
    const smtpPass = this.config.get<string>('SMTP_PASS', '').trim();
    const resendKey = this.config.get<string>('RESEND_API_KEY', '').trim();
    const fromAddress =
      this.config.get<string>('SMTP_FROM', '').trim() ||
      (smtpUser ? `GoScrap <${smtpUser}>` : 'GoScrap <no-reply@goscrap.in>');

    const actionLabel =
      params.purpose === 'REGISTER' ? 'complete registration' : 'sign in';
    const greeting = params.recipientName?.trim()
      ? `Hi ${params.recipientName.trim()},`
      : 'Hello,';
    const subject = `GoScrap Verification Code`;
    const text = [
      greeting,
      '',
      `Your 6-digit GoScrap verification code to ${actionLabel} is: ${params.otp}`,
      '',
      `This code expires in ${params.expiresMinutes} minutes and can only be used once.`,
      'If you did not request this code, please ignore this email.',
    ].join('\n');

    const html = `
      <div style="font-family: Arial, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 12px;">
        <h2 style="color: #15803d; margin-top: 0;">GoScrap Verification</h2>
        <p style="color: #1e293b;">${greeting}</p>
        <p style="color: #334155;">Use the one-time verification code below to ${actionLabel}:</p>
        <div style="font-size: 30px; font-weight: bold; letter-spacing: 6px; color: #166534; background: #f0fdf4; border: 1px solid #bbf7d0; border-radius: 8px; padding: 14px; text-align: center; margin: 20px 0;">
          ${params.otp}
        </div>
        <p style="color: #475569; font-size: 13px;">This code expires in <strong>${params.expiresMinutes} minutes</strong> and can only be used once. Never share it with anyone.</p>
      </div>
    `.trim();

    if (smtpHost && smtpUser && smtpPass) {
      const transporter = nodemailer.createTransport({
        host: smtpHost,
        port: smtpPort,
        secure: smtpSecure,
        auth: {
          user: smtpUser,
          pass: smtpPass,
        },
      });

      await transporter.sendMail({
        from: fromAddress,
        to: params.to,
        subject,
        text,
        html,
      });
      this.logger.log(`Sent ${params.purpose} OTP email via SMTP.`);
      return;
    }

    if (resendKey) {
      const response = await fetch('https://api.resend.com/emails', {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${resendKey}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          from: fromAddress,
          to: [params.to],
          subject,
          text,
          html,
        }),
      });
      if (!response.ok) {
        const errText = await response.text().catch(() => '');
        this.logger.error(`Transactional email delivery failed (${response.status})`);
        throw new ServiceUnavailableException(
          `Failed to deliver verification email (${response.status}): ${errText || response.statusText}`,
        );
      }
      this.logger.log(`Sent ${params.purpose} OTP email via transactional HTTP API.`);
      return;
    }

    this.logger.warn(
      'Email OTP requested without SMTP_* or RESEND_API_KEY configured.',
    );
    throw new ServiceUnavailableException(
      'Email OTP service is not configured on the server. Set SMTP_HOST, SMTP_USER, SMTP_PASS (or RESEND_API_KEY) in environment variables.',
    );
  }
}
