import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsOptional, IsString, MinLength } from 'class-validator';

export class RegisterNotificationDeviceDto {
  @ApiProperty({ description: 'Firebase Cloud Messaging registration token' })
  @IsString()
  @MinLength(8)
  fcmToken: string;

  @ApiPropertyOptional({ example: 'android-device-uuid' })
  @IsOptional()
  @IsString()
  deviceId?: string;

  @ApiPropertyOptional({ example: 'Motorola Edge 70 Fusion' })
  @IsOptional()
  @IsString()
  deviceName?: string;

  @ApiPropertyOptional({ example: 'android' })
  @IsOptional()
  @IsString()
  platform?: string;

  @ApiPropertyOptional({ example: '1.0.4' })
  @IsOptional()
  @IsString()
  appVersion?: string;

  @ApiPropertyOptional({
    description:
      'When true, server delivers data-only high-priority FCM payloads so the Android app renders grouped MessagingStyle notifications without OS duplicates.',
    example: true,
  })
  @IsOptional()
  @IsBoolean()
  supportsDataNotifications?: boolean;
}

export class UnregisterNotificationDeviceDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  deviceId?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  fcmToken?: string;
}
