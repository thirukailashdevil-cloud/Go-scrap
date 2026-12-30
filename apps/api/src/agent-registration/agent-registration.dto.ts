import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { AgentRequestStatus } from '@prisma/client';
import { Transform } from 'class-transformer';
import {
  IsArray,
  IsBoolean,
  IsEmail,
  IsEnum,
  IsOptional,
  IsString,
  Matches,
  MinLength,
} from 'class-validator';

export class CreateAgentRequestDto {
  @ApiProperty({ example: 'Karthik Applicant' })
  @Transform(({ value }) => (typeof value === 'string' ? value.trim() : value))
  @IsString()
  @MinLength(2)
  fullName: string;

  @ApiProperty({ example: 'applicant@example.com' })
  @Transform(({ value }) => (typeof value === 'string' ? value.trim().toLowerCase() : value))
  @IsEmail()
  email: string;

  @ApiProperty({ example: '+919876543210' })
  @IsString()
  @MinLength(7)
  phone: string;

  @ApiProperty({ minLength: 6 })
  @IsString()
  @MinLength(6)
  password: string;

  @ApiPropertyOptional({ minLength: 6 })
  @IsOptional()
  @IsString()
  @MinLength(6)
  confirmPassword?: string;

  @ApiPropertyOptional({ example: '12 Anna Salai' })
  @IsOptional()
  @IsString()
  addressLine1?: string;

  @ApiPropertyOptional({ example: 'Chennai' })
  @IsOptional()
  @IsString()
  city?: string;

  @ApiPropertyOptional({ example: 'Tamil Nadu' })
  @IsOptional()
  @IsString()
  state?: string;

  @ApiPropertyOptional({ example: '600001' })
  @IsOptional()
  @IsString()
  pincode?: string;

  @ApiPropertyOptional({ example: 'Two-wheeler / TN-09-AB-1234' })
  @IsOptional()
  @IsString()
  vehicleInfo?: string;

  @ApiPropertyOptional({ example: 'DL-TN09-XXXX' })
  @IsOptional()
  @IsString()
  governmentIdNumber?: string;

  @ApiPropertyOptional({ example: '1995-08-15' })
  @IsOptional()
  @IsString()
  dateOfBirth?: string;

  @ApiPropertyOptional({ example: '12 Anna Salai, Chennai' })
  @IsOptional()
  @IsString()
  currentAddress?: string;

  @ApiPropertyOptional({ example: '12 Anna Salai, Chennai (as per Aadhaar)' })
  @IsOptional()
  @IsString()
  aadhaarAddress?: string;

  @ApiPropertyOptional({ description: 'Raw Aadhaar last 4 or full digits — masked immediately, never stored raw.' })
  @IsOptional()
  @IsString()
  aadhaarNumber?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  profilePhotoKey?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  aadhaarDocKey?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  panDocKey?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  drivingLicenseDocKey?: string;

  @ApiPropertyOptional({ description: 'Applicant device FCM token for pre-first-login approval welcome push.' })
  @IsOptional()
  @IsString()
  fcmToken?: string;

  @ApiPropertyOptional({ type: [String] })
  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  documentUrls?: string[];

  @ApiPropertyOptional({ example: true })
  @IsOptional()
  @IsBoolean()
  termsAccepted?: boolean;

  @ApiPropertyOptional({ example: 'Two-wheeler pickup / North Chennai / 2 yrs' })
  @IsOptional()
  @IsString()
  applicationDetails?: string;

  @ApiPropertyOptional({ description: 'Signed token returned by POST /auth/verify-otp with AGENT_REGISTER' })
  @IsOptional()
  @IsString()
  verificationToken?: string;

  @ApiPropertyOptional({ example: '123456' })
  @IsOptional()
  @IsString()
  @Matches(/^\d{6}$/, { message: 'OTP must be a 6-digit numeric code' })
  otp?: string;
}

export class RejectAgentRequestDto {
  @ApiProperty({ example: 'Incomplete service zone details' })
  @IsString()
  @MinLength(3)
  rejectionReason: string;
}

export class RequestCorrectionDto {
  @ApiProperty({ example: 'Please upload a clearer vehicle RC / ID photo.' })
  @IsString()
  @MinLength(3)
  correctionNotes: string;
}

export class AgentRequestQueryDto {
  @ApiPropertyOptional({ enum: AgentRequestStatus })
  @IsOptional()
  @IsEnum(AgentRequestStatus)
  status?: AgentRequestStatus;
}
