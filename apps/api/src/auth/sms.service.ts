import {
  Injectable,
  Logger,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';

export function normalizePhoneE164(raw: string): string {
  const cleaned = (raw || '').trim().replace(/[\s\-()]/g, '');
  if (!cleaned) return '';
  if (cleaned.startsWith('+')) {
    const digits = cleaned.slice(1).replace(/\D/g, '');
    return digits.length >= 10 && digits.length <= 15 ? `+${digits}` : '';
  }
  const digits = cleaned.replace(/\D/g, '');
  if (digits.length === 10) {
    return `+91${digits}`;
  }
  if (digits.length >= 11 && digits.length <= 15) {
    return `+${digits}`;
  }
  return '';
}

export function maskPhoneNumber(e164: string): string {
  if (!e164 || e164.length < 6) return '***';
  const last4 = e164.slice(-4);
  const prefix = e164.startsWith('+91') ? '+91' : e164.slice(0, 3);
  return `${prefix}${'*'.repeat(Math.max(4, e164.length - prefix.length - 4))}${last4}`;
}

export function maskEmailAddress(email: string): string {
  const [local, domain] = (email || '').trim().split('@');
  if (!local || !domain) return '***';
  const head = local.length <= 2 ? local[0] : local.slice(0, 2);
  return `${head}${'*'.repeat(Math.max(3, Math.min(6, local.length - head.length)))}@${domain}`;
}

@Injectable()
export class SmsService {
  private readonly logger = new Logger(SmsService.name);

  constructor(private readonly config: ConfigService) {}

  isConfigured(): boolean {
    const authKey = this.config.get<string>('MSG91_AUTHKEY', '').trim();
    const templateId = this.config.get<string>('MSG91_OTP_TEMPLATE_ID', '').trim();
    return Boolean(authKey && templateId);
  }

  private toMsg91Mobile(rawPhone: string): string {
    const e164 = normalizePhoneE164(rawPhone);
    if (!e164) {
      throw new ServiceUnavailableException('Invalid registered mobile number format.');
    }
    return e164.replace(/^\+/, '');
  }

  async sendOtp(params: {
    phone: string;
    expiryMinutes: number;
  }): Promise<{ requestId: string | null }> {
    const authKey = this.config.get<string>('MSG91_AUTHKEY', '').trim();
    const templateId = this.config.get<string>('MSG91_OTP_TEMPLATE_ID', '').trim();

    if (!authKey || !templateId) {
      this.logger.warn(
        'SMS OTP requested without MSG91_AUTHKEY or MSG91_OTP_TEMPLATE_ID configured.',
      );
      throw new ServiceUnavailableException(
        'SMS OTP service is not configured on the server. Set MSG91_AUTHKEY and MSG91_OTP_TEMPLATE_ID in Render environment variables.',
      );
    }

    const mobile = this.toMsg91Mobile(params.phone);
    try {
      const response = await fetch('https://control.msg91.com/api/v5/otp', {
        method: 'POST',
        headers: {
          authkey: authKey,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          template_id: templateId,
          mobile,
          otp_expiry: Math.max(1, Math.round(params.expiryMinutes)),
          otp_length: 6,
        }),
      });

      const body = (await response.json().catch(() => ({}))) as {
        type?: string;
        message?: string;
        request_id?: string;
      };

      if (!response.ok || body.type !== 'success') {
        this.logger.error(
          `MSG91 send OTP failed (status=${response.status}): ${body.message || 'unknown error'}`,
        );
        throw new ServiceUnavailableException(
          'Unable to send OTP. Please try again later.',
        );
      }

      this.logger.log(
        `Sent SMS OTP via MSG91 (requestId=${body.request_id || 'unknown'}).`,
      );
      return { requestId: body.request_id ?? null };
    } catch (err: any) {
      if (err instanceof ServiceUnavailableException) throw err;
      this.logger.error(`MSG91 send OTP network error: ${err?.message || err}`);
      throw new ServiceUnavailableException(
        'Unable to send OTP. Please try again later.',
      );
    }
  }

  async verifyOtp(params: { phone: string; otp: string }): Promise<boolean> {
    const authKey = this.config.get<string>('MSG91_AUTHKEY', '').trim();
    if (!authKey) {
      throw new ServiceUnavailableException(
        'SMS OTP verification is not configured on the server.',
      );
    }

    const mobile = this.toMsg91Mobile(params.phone);
    const url = new URL('https://control.msg91.com/api/v5/otp/verify');
    url.searchParams.set('otp', params.otp.trim());
    url.searchParams.set('mobile', mobile);

    try {
      const response = await fetch(url.toString(), {
        method: 'GET',
        headers: { authkey: authKey },
      });

      const body = (await response.json().catch(() => ({}))) as {
        type?: string;
        message?: string;
      };

      if (response.ok && body.type === 'success') {
        return true;
      }

      this.logger.warn(
        `MSG91 verify OTP rejected (status=${response.status}): ${body.message || 'mismatch'}`,
      );
      return false;
    } catch (err: any) {
      this.logger.error(`MSG91 verify OTP network error: ${err?.message || err}`);
      throw new ServiceUnavailableException(
        'Unable to verify SMS OTP right now. Please try again.',
      );
    }
  }
}
