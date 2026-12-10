import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { PickupImageCategory, PickupStatus } from '@prisma/client';
import { Type } from 'class-transformer';
import {
  IsArray,
  IsDateString,
  IsEnum,
  IsInt,
  IsNumber,
  IsOptional,
  IsString,
  IsUUID,
  Max,
  Min,
  MinLength,
  ValidateNested,
} from 'class-validator';

export class CreatePickupItemDto {
  @ApiProperty()
  @IsUUID()
  materialId: string;

  @ApiProperty({ example: 5 })
  @IsNumber()
  @Min(0.1)
  estimatedWeightKg: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  notes?: string;
}

export class CreatePickupDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  addressId?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  addressSnapshot?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  citySnapshot?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  pincodeSnapshot?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  slotId?: string;

  @ApiPropertyOptional({ example: 'Morning: 9am–12pm' })
  @IsOptional()
  @IsString()
  timeWindowLabel?: string;

  @ApiProperty({ example: '2026-12-12T09:00:00.000Z' })
  @IsDateString()
  scheduledDate: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  customerNotes?: string;

  @ApiProperty({ type: [CreatePickupItemDto] })
  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => CreatePickupItemDto)
  items: CreatePickupItemDto[];
}

export class CancelPickupDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  reason?: string;
}

export class AssignPickupDto {
  @ApiProperty()
  @IsUUID()
  agentId: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  note?: string;
}

export class VerifyPickupItemDto {
  @ApiProperty()
  @IsUUID()
  pickupItemId: string;

  @ApiProperty({ example: 6.2 })
  @IsNumber()
  @Min(0)
  verifiedWeightKg: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  notes?: string;
}

export class VerifyPickupDto {
  @ApiProperty({ type: [VerifyPickupItemDto] })
  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => VerifyPickupItemDto)
  items: VerifyPickupItemDto[];

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  agentNotes?: string;
}

export class CreateReviewDto {
  @ApiProperty({ minimum: 1, maximum: 5 })
  @IsInt()
  @Min(1)
  @Max(5)
  rating: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  comment?: string;
}

export class CreateComplaintDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  pickupId?: string;

  @ApiProperty()
  @IsString()
  @MinLength(3)
  subject: string;

  @ApiProperty()
  @IsString()
  @MinLength(5)
  description: string;
}

export class ResolveComplaintDto {
  @ApiProperty()
  @IsString()
  @MinLength(3)
  adminResolution: string;

  @ApiPropertyOptional({ enum: ['IN_REVIEW', 'RESOLVED', 'CLOSED'] })
  @IsOptional()
  @IsString()
  status?: 'IN_REVIEW' | 'RESOLVED' | 'CLOSED';
}

export class UploadPickupImageQueryDto {
  @ApiPropertyOptional({ enum: PickupImageCategory })
  @IsOptional()
  @IsEnum(PickupImageCategory)
  category?: PickupImageCategory;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  caption?: string;
}

export interface PickupFilterQuery {
  status?: PickupStatus;
}
