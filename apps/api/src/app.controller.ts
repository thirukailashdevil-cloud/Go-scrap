import { Controller, Get, ServiceUnavailableException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { ApiTags } from '@nestjs/swagger';
import { PrismaService } from './prisma/prisma.service';

@ApiTags('health')
@Controller('health')
export class AppController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly config: ConfigService,
  ) {}

  @Get()
  getHealth() {
    return {
      status: 'ok',
      service: 'goscrap-api',
      timestamp: new Date().toISOString(),
    };
  }

  @Get('live')
  getLiveness() {
    return {
      status: 'ok',
      service: 'goscrap-api',
      timestamp: new Date().toISOString(),
    };
  }

  @Get('ready')
  async getReadiness() {
    try {
      await this.prisma.$queryRaw`SELECT 1`;
      return {
        status: 'ready',
        service: 'goscrap-api',
        database: 'connected',
        timestamp: new Date().toISOString(),
      };
    } catch {
      throw new ServiceUnavailableException({
        status: 'unavailable',
        service: 'goscrap-api',
        database: 'disconnected',
        timestamp: new Date().toISOString(),
      });
    }
  }

  @Get('app-version')
  getAppVersion() {
    const rawCode = Number(
      this.config.get<string>('ANDROID_LATEST_VERSION_CODE', '0'),
    );
    const latestVersionCode = Number.isFinite(rawCode) && rawCode > 0 ? Math.floor(rawCode) : 0;
    const latestVersionName = this.config.get<string>(
      'ANDROID_LATEST_VERSION_NAME',
      '1.0.5',
    );
    const configuredUrl = this.config.get<string>(
      'ANDROID_APK_URL',
      'https://scyqsltjogmpmdqvsnrr.supabase.co/storage/v1/object/public/goscrap-uploads/releases/GoScrap-online.apk',
    );
    const apkUrl = configuredUrl.startsWith('https://') ? configuredUrl : '';
    const forceUpdate =
      this.config.get<string>('ANDROID_FORCE_UPDATE', 'false').toLowerCase() === 'true';
    const releaseNotes = this.config.get<string>(
      'ANDROID_RELEASE_NOTES',
      'Bug fixes and notification improvements.',
    );
    const sha256 = this.config.get<string>('ANDROID_APK_SHA256', '').trim().toLowerCase();

    return {
      latestVersionCode,
      latestVersionName,
      apkUrl,
      forceUpdate,
      releaseNotes,
      ...(sha256 ? { sha256 } : {}),
    };
  }
}
