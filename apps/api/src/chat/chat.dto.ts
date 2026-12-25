import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { ChatConversationType, ChatMessageType } from '@prisma/client';
import {
  IsArray,
  IsBoolean,
  IsDateString,
  IsEnum,
  IsOptional,
  IsString,
  IsUUID,
  MinLength,
} from 'class-validator';

export class CreateConversationDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  pickupId?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  recipientUserId?: string;

  @ApiPropertyOptional({ example: 'GS-100002' })
  @IsOptional()
  @IsString()
  goScrapId?: string;

  @ApiPropertyOptional({ enum: ChatConversationType })
  @IsOptional()
  @IsEnum(ChatConversationType)
  type?: ChatConversationType;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  title?: string;
}

export class CreateDirectConversationDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  recipientUserId?: string;

  @ApiPropertyOptional({ example: 'GS-100002' })
  @IsOptional()
  @IsString()
  goScrapId?: string;
}

export class SendMessageDto {
  @ApiProperty()
  @IsString()
  @MinLength(1)
  body: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  clientMsgId?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  replyToId?: string;

  @ApiPropertyOptional({ enum: ChatMessageType })
  @IsOptional()
  @IsEnum(ChatMessageType)
  messageType?: ChatMessageType;
}

export class MuteConversationDto {
  @ApiProperty({ example: true })
  @IsBoolean()
  isMuted: boolean;

  @ApiPropertyOptional({
    description: 'Optional ISO-8601 expiry time for temporary mute; null means indefinite while isMuted=true.',
    nullable: true,
  })
  @IsOptional()
  @IsDateString()
  mutedUntil?: string | null;
}

export class PinConversationDto {
  @ApiProperty({ example: true })
  @IsBoolean()
  isPinned: boolean;
}

export class ArchiveConversationDto {
  @ApiProperty({ example: true })
  @IsBoolean()
  isArchived: boolean;
}

export class EditMessageDto {
  @ApiProperty()
  @IsString()
  @MinLength(1)
  body: string;
}

export class ToggleReactionDto {
  @ApiProperty({ example: '👍' })
  @IsString()
  @MinLength(1)
  emoji: string;
}

export class ForwardMessageDto {
  @ApiProperty()
  @IsUUID()
  targetConversationId: string;
}

export class FavouriteConversationDto {
  @ApiProperty({ example: true })
  @IsBoolean()
  isFavourite: boolean;
}

export class UpdateConversationPreferencesDto {
  @ApiPropertyOptional({ enum: ['DEFAULT', 'YES', 'NO'] })
  @IsOptional()
  @IsEnum(['DEFAULT', 'YES', 'NO'])
  mediaVisibility?: 'DEFAULT' | 'YES' | 'NO';

  @ApiPropertyOptional({ example: 'MINT' })
  @IsOptional()
  @IsString()
  wallpaperKey?: string;

  @ApiPropertyOptional({ nullable: true })
  @IsOptional()
  @IsString()
  messageTone?: string | null;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  messageVibrate?: boolean;

  @ApiPropertyOptional({ nullable: true })
  @IsOptional()
  @IsString()
  callTone?: string | null;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  callVibrate?: boolean;
}

export class CreateCustomFilterDto {
  @ApiProperty({ example: 'Priority Clients' })
  @IsString()
  @MinLength(1)
  name: string;

  @ApiPropertyOptional({ type: [String] })
  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  conversationIds?: string[];
}

export class RegisterDeviceTokenDto {
  @ApiProperty()
  @IsString()
  @MinLength(8)
  fcmToken: string;

  @ApiProperty({ example: 'android-device-uuid' })
  @IsString()
  @MinLength(4)
  deviceId: string;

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

  @ApiPropertyOptional({ example: true })
  @IsOptional()
  @IsBoolean()
  supportsDataNotifications?: boolean;
}

export class UnregisterDeviceTokenDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  deviceId?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  fcmToken?: string;
}
