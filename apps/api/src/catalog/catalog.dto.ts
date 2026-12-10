import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Type } from 'class-transformer';
import {
  IsArray,
  IsBoolean,
  IsInt,
  IsNumber,
  IsOptional,
  IsString,
  IsUUID,
  Min,
  ValidateNested,
} from 'class-validator';

export class EstimateItemDto {
  @ApiProperty()
  @IsUUID()
  materialId: string;

  @ApiProperty({ example: 5 })
  @IsNumber()
  @Min(0.1)
  estimatedWeightKg: number;
}

export class EstimateRequestDto {
  @ApiProperty({ type: [EstimateItemDto] })
  @IsArray()
  @ValidateNested({ each: true })
  @Type(() => EstimateItemDto)
  items: EstimateItemDto[];

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  pincode?: string;
}

export class UpsertCategoryDto {
  @ApiProperty()
  @IsString()
  code: string;

  @ApiProperty()
  @IsString()
  name: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  description?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsInt()
  sortOrder?: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  isActive?: boolean;
}

export class UpsertMaterialDto {
  @ApiProperty()
  @IsUUID()
  categoryId: string;

  @ApiProperty()
  @IsString()
  code: string;

  @ApiProperty()
  @IsString()
  name: string;

  @ApiPropertyOptional({ default: 'KG' })
  @IsOptional()
  @IsString()
  unit?: string;

  @ApiProperty()
  @IsString()
  shortNote: string;

  @ApiProperty()
  @IsString()
  preparationDetail: string;

  @ApiProperty()
  @IsNumber()
  @Min(0)
  baseRatePerUnit: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsNumber()
  @Min(0)
  minWeightKg?: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  isActive?: boolean;
}

export class CreatePricingRuleDto {
  @ApiProperty()
  @IsUUID()
  materialId: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsUUID()
  serviceAreaId?: string;

  @ApiPropertyOptional({ default: 0 })
  @IsOptional()
  @IsNumber()
  @Min(0)
  minQuantity?: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsNumber()
  maxQuantity?: number;

  @ApiProperty()
  @IsNumber()
  @Min(0)
  ratePerUnit: number;
}

export class UpsertSlotDto {
  @ApiProperty()
  @IsString()
  code: string;

  @ApiProperty()
  @IsString()
  label: string;

  @ApiProperty()
  @IsInt()
  startHour: number;

  @ApiProperty()
  @IsInt()
  endHour: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsInt()
  maxCapacity?: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  isActive?: boolean;
}

export class UpsertServiceAreaDto {
  @ApiProperty()
  @IsString()
  name: string;

  @ApiProperty()
  @IsString()
  city: string;

  @ApiProperty()
  @IsString()
  pincode: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  isActive?: boolean;
}
