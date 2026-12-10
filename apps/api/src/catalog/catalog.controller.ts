import { Body, Controller, Get, Post, Query, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { UserRole } from '@prisma/client';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { Roles } from '../common/decorators/roles.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import { RolesGuard } from '../common/guards/roles.guard';
import {
  CreatePricingRuleDto,
  EstimateRequestDto,
  UpsertCategoryDto,
  UpsertMaterialDto,
  UpsertServiceAreaDto,
  UpsertSlotDto,
} from './catalog.dto';
import { CatalogService } from './catalog.service';

@ApiTags('catalog')
@Controller('catalog')
export class CatalogController {
  constructor(private readonly catalogService: CatalogService) {}

  @Get('categories')
  categories() {
    return this.catalogService.listCategories();
  }

  @Get('materials')
  materials(@Query('all') all?: string) {
    return this.catalogService.listMaterials(all === 'true');
  }

  @Get('slots')
  slots(@Query('all') all?: string) {
    return this.catalogService.listSlots(all === 'true');
  }

  @Get('service-areas')
  serviceAreas(@Query('all') all?: string) {
    return this.catalogService.listServiceAreas(all === 'true');
  }

  @Post('estimate')
  estimate(@Body() dto: EstimateRequestDto) {
    return this.catalogService.estimate(dto);
  }

  @ApiBearerAuth()
  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(UserRole.ADMIN)
  @Post('categories')
  upsertCategory(
    @CurrentUser() user: AuthUser,
    @Body() dto: UpsertCategoryDto,
  ) {
    return this.catalogService.upsertCategory(user.id, dto);
  }

  @ApiBearerAuth()
  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(UserRole.ADMIN)
  @Post('materials')
  upsertMaterial(
    @CurrentUser() user: AuthUser,
    @Body() dto: UpsertMaterialDto,
  ) {
    return this.catalogService.upsertMaterial(user.id, dto);
  }

  @ApiBearerAuth()
  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(UserRole.ADMIN)
  @Post('pricing-rules')
  createPricingRule(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreatePricingRuleDto,
  ) {
    return this.catalogService.createPricingRule(user.id, dto);
  }

  @ApiBearerAuth()
  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(UserRole.ADMIN)
  @Post('slots')
  upsertSlot(@CurrentUser() user: AuthUser, @Body() dto: UpsertSlotDto) {
    return this.catalogService.upsertSlot(user.id, dto);
  }

  @ApiBearerAuth()
  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(UserRole.ADMIN)
  @Post('service-areas')
  upsertServiceArea(
    @CurrentUser() user: AuthUser,
    @Body() dto: UpsertServiceAreaDto,
  ) {
    return this.catalogService.upsertServiceArea(user.id, dto);
  }
}
