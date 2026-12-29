import {
  Injectable,
  Logger,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import * as nodemailer from 'nodemailer';
import { Resend } from 'resend';

export interface SendOtpEmailParams {
  to: string;
  otp: string;
  purpose: 'REGISTER' | 'LOGIN' | 'AGENT_REGISTER';
  recipientName?: string;
  expiresMinutes: number;
}

export interface SendAgentDecisionEmailParams {
  to: string;
  applicantName: string;
  approved: boolean;
  goScrapId?: string;
  reason?: string;
}

@Injectable()
export class EmailService {
  private readonly logger = new Logger(EmailService.name);

  constructor(private readonly config: ConfigService) {}

  isConfigured(): boolean {
    const resendKey = this.config.get<string>('RESEND_API_KEY', '').trim();
    const smtpHost = this.config.get<string>('SMTP_HOST', '').trim();
    const smtpUser = this.config.get<string>('SMTP_USER', '').trim();
    const smtpPass = this.config.get<string>('SMTP_PASS', '').trim();
    return Boolean(resendKey || (smtpHost && smtpUser && smtpPass));
  }

  private async sendEmail(params: {
    to: string;
    subject: string;
    text: string;
    html: string;
    logLabel: string;
  }): Promise<void> {
    const resendKey = this.config.get<string>('RESEND_API_KEY', '').trim();
    const smtpHost = this.config.get<string>('SMTP_HOST', '').trim();
    const smtpPort = Number(this.config.get<string>('SMTP_PORT', '465'));
    const smtpSecureRaw = this.config.get<string>('SMTP_SECURE', 'true');
    const smtpSecure =
      smtpSecureRaw.toLowerCase() === 'true' || smtpPort === 465;
    const smtpUser = this.config.get<string>('SMTP_USER', '').trim();
    const smtpPass = this.config.get<string>('SMTP_PASS', '').trim();
    const fromAddress =
      this.config.get<string>('EMAIL_FROM', '').trim() ||
      this.config.get<string>('SMTP_FROM', '').trim() ||
      (smtpUser
        ? `GoScrap <${smtpUser}>`
        : 'GoScrap <no-reply@mail.zovial.in>');

    // Prefer HTTPS Resend API (port 443; works on Render Free where SMTP ports 25/465/587 are blocked).
    if (resendKey) {
      const resend = new Resend(resendKey);
      const { data, error } = await resend.emails.send({
        from: fromAddress,
        to: [params.to],
        subject: params.subject,
        text: params.text,
        html: params.html,
      });
      if (error) {
        this.logger.error(
          `Resend email delivery failed for ${params.logLabel}: ${error.message || 'unknown error'}`,
        );
        throw new ServiceUnavailableException(
          `Failed to deliver verification email: ${error.message || 'Resend rejected the request'}`,
        );
      }
      this.logger.log(
        `Sent ${params.logLabel} email via Resend (messageId=${data?.id ?? 'unknown'}).`,
      );
      return;
    }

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

      const info = await transporter.sendMail({
        from: fromAddress,
        to: params.to,
        subject: params.subject,
        text: params.text,
        html: params.html,
      });
      this.logger.log(
        `Sent ${params.logLabel} email via SMTP (messageId=${info?.messageId ?? 'unknown'}).`,
      );
      return;
    }

    this.logger.warn(
      'Email OTP requested without RESEND_API_KEY or SMTP_* configured.',
    );
    throw new ServiceUnavailableException(
      'Email OTP service is not configured on the server. Set RESEND_API_KEY and EMAIL_FROM in environment variables.',
    );
  }

  async sendOtpEmail(params: SendOtpEmailParams): Promise<void> {
    const isLogin = params.purpose === 'LOGIN';
    const actionLabel =
      params.purpose === 'AGENT_REGISTER'
        ? 'Pickup Agent registration'
        : params.purpose === 'REGISTER'
          ? 'Customer registration'
          : 'account sign-in';
    const introText = isLogin
      ? 'We received a sign-in request for your GoScrap account.'
      : `Welcome to GoScrap! Thank you for registering with us for your ${actionLabel}.`;
    const greeting = params.recipientName?.trim()
      ? `Hello ${params.recipientName.trim()},`
      : 'Hello,';
    const subject = isLogin
      ? 'GoScrap – Your Sign-In OTP Code'
      : 'GoScrap – Your Email Verification Code';
    const text = [
      greeting,
      '',
      introText,
      '',
      'Your email verification code is:',
      params.otp,
      '',
      `This verification code expires in ${params.expiresMinutes} minutes.`,
      '',
      'Security information:',
      'Do not share this code with anyone.',
      'GoScrap support will never ask you for your OTP.',
      'If you did not request this code, please ignore this email.',
      '',
      'Thank you,',
      'GoScrap Team',
    ].join('\n');

    const html = `
<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8" /><meta name="viewport" content="width=device-width, initial-scale=1.0" /></head>
<body style="margin:0;padding:16px;background-color:#ffffff;font-family:Arial,Helvetica,sans-serif;color:#111827;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:520px;margin:0 auto;background-color:#ffffff;border:1px solid #e5e7eb;border-radius:12px;">
    <tr>
      <td style="padding:24px;">
        <p style="margin:0 0 4px 0;font-size:12px;font-weight:700;letter-spacing:1.2px;color:#15803d;text-transform:uppercase;">GO SCRAP</p>
        <h2 style="margin:0 0 16px 0;font-size:20px;line-height:1.3;color:#111827;">${isLogin ? 'Sign-In Verification Code' : 'Email Verification Code'}</h2>
        <p style="margin:0 0 10px 0;font-size:15px;line-height:1.5;color:#1f2937;">${greeting}</p>
        <p style="margin:0 0 14px 0;font-size:15px;line-height:1.5;color:#374151;">${introText}</p>
        <p style="margin:0 0 8px 0;font-size:14px;color:#374151;">Your email verification code is:</p>
        <div style="margin:14px 0 18px 0;padding:16px;background-color:#f0fdf4;border:1px solid #bbf7d0;border-radius:10px;text-align:center;">
          <span style="font-size:32px;font-weight:700;letter-spacing:8px;color:#166534;">${params.otp}</span>
        </div>
        <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#1f2937;">This verification code expires in <strong>${params.expiresMinutes} minutes</strong>.</p>
        <div style="padding:12px 14px;background-color:#f9fafb;border:1px solid #e5e7eb;border-radius:8px;">
          <p style="margin:0 0 6px 0;font-size:13px;font-weight:700;color:#111827;">Security information:</p>
          <p style="margin:0;font-size:13px;line-height:1.5;color:#4b5563;">Do not share this code with anyone. GoScrap support will never ask you for your OTP. If you did not request this code, please ignore this email.</p>
        </div>
        <p style="margin:18px 0 0 0;font-size:14px;line-height:1.5;color:#374151;">Thank you,<br /><strong>GoScrap Team</strong></p>
      </td>
    </tr>
  </table>
</body>
</html>`.trim();

    await this.sendEmail({
      to: params.to,
      subject,
      text,
      html,
      logLabel: `${params.purpose} OTP`,
    });
  }

  async sendAgentDecisionEmail(params: SendAgentDecisionEmailParams): Promise<void> {
    if (!this.isConfigured()) {
      return;
    }
    const greeting = `Hi ${params.applicantName.trim() || 'Applicant'},`;
    const subject = params.approved
      ? 'GoScrap Agent Application Approved'
      : 'GoScrap Agent Application Update';
    const text = params.approved
      ? [
          greeting,
          '',
          'Your GoScrap Pickup Agent registration request has been approved by the Administrator.',
          params.goScrapId ? `Your GoScrap ID: ${params.goScrapId}` : '',
          'You can now sign in to the GoScrap app using your registered email and password.',
        ]
          .filter(Boolean)
          .join('\n')
      : [
          greeting,
          '',
          'Your GoScrap Pickup Agent registration request was not approved.',
          params.reason ? `Reason: ${params.reason}` : '',
          'Please contact the administrator if you need further details.',
        ]
          .filter(Boolean)
          .join('\n');

    const html = `
      <div style="font-family: Arial, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 12px;">
        <h2 style="color: ${params.approved ? '#15803d' : '#b91c1c'}; margin-top: 0;">${subject}</h2>
        <p style="color: #1e293b;">${greeting}</p>
        <p style="color: #334155;">${
          params.approved
            ? 'Your GoScrap Pickup Agent account is now active. You can sign in using your registered email and password.'
            : `Your Pickup Agent registration request was not approved.${params.reason ? ` Reason: ${params.reason}` : ''}`
        }</p>
        ${params.approved && params.goScrapId ? `<p style="color: #166534; font-weight: bold;">GoScrap ID: ${params.goScrapId}</p>` : ''}
      </div>
    `.trim();

    await this.sendEmail({
      to: params.to,
      subject,
      text,
      html,
      logLabel: params.approved ? 'agent-approved' : 'agent-rejected',
    });
  }

  async sendPasswordResetEmail(params: {
    to: string;
    code: string;
    recipientName?: string;
    expiresMinutes: number;
  }): Promise<void> {
    const greeting = params.recipientName?.trim()
      ? `Hello ${params.recipientName.trim()},`
      : 'Hello,';
    const subject = 'GoScrap – Password Reset Verification Code';
    const text = [
      greeting,
      '',
      'We received a request to reset your GoScrap password.',
      '',
      'Your single-use password reset code is:',
      params.code,
      '',
      `This code expires in ${params.expiresMinutes} minutes.`,
      'If you did not request a password reset, you can safely ignore this email.',
      '',
      'GoScrap Security Team',
    ].join('\n');
    const html = `
      <div style="font-family: Arial, sans-serif; max-width: 500px; margin: 0 auto; padding: 24px; border: 1px solid #e2e8f0; border-radius: 12px;">
        <p style="font-size:12px;font-weight:700;letter-spacing:1.2px;color:#15803d;margin:0 0 8px 0;">GO SCRAP</p>
        <h2 style="color:#111827;margin:0 0 12px 0;">Password Reset Code</h2>
        <p style="color:#374151;">${greeting}</p>
        <p style="color:#374151;">Use this single-use code to set a new password:</p>
        <div style="margin:14px 0;padding:14px;background:#f0fdf4;border:1px solid #bbf7d0;border-radius:10px;text-align:center;">
          <span style="font-size:30px;font-weight:700;letter-spacing:8px;color:#166534;">${params.code}</span>
        </div>
        <p style="color:#4b5563;font-size:13px;">Expires in <strong>${params.expiresMinutes} minutes</strong>. Never share this code with anyone.</p>
      </div>
    `.trim();

    await this.sendEmail({
      to: params.to,
      subject,
      text,
      html,
      logLabel: 'password-reset',
    });
  }
}
