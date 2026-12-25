import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { AgentRequestStatus } from '@prisma/client';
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
  @IsString()
  @MinLength(2)
  fullName: string;

  @ApiProperty({ example: 'applicant@example.com' })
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
