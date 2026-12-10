import { BadRequestException, Injectable } from '@nestjs/common';
import { AuditService } from '../audit/audit.service';
import { PrismaService } from '../prisma/prisma.service';
import {
  CreatePricingRuleDto,
  EstimateRequestDto,
  UpsertCategoryDto,
  UpsertMaterialDto,
  UpsertServiceAreaDto,
  UpsertSlotDto,
} from './catalog.dto';

@Injectable()
export class CatalogService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly audit: AuditService,
  ) {}

  listCategories() {
    return this.prisma.materialCategory.findMany({
      where: { isActive: true },
      orderBy: { sortOrder: 'asc' },
      include: {
        materials: {
          where: { isActive: true },
          orderBy: { name: 'asc' },
        },
      },
    });
  }

  listMaterials(includeInactive = false) {
    return this.prisma.material.findMany({
      where: includeInactive ? undefined : { isActive: true },
      include: { category: true, pricingRules: { where: { isActive: true } } },
      orderBy: { name: 'asc' },
    });
  }

  listSlots(includeInactive = false) {
    return this.prisma.pickupSlot.findMany({
      where: includeInactive ? undefined : { isActive: true },
      orderBy: { startHour: 'asc' },
    });
  }

  listServiceAreas(includeInactive = false) {
    return this.prisma.serviceArea.findMany({
      where: includeInactive ? undefined : { isActive: true },
      orderBy: { name: 'asc' },
    });
  }

  async resolveRate(
    materialId: string,
    quantity: number,
    serviceAreaId?: string | null,
  ): Promise<number> {
    const material = await this.prisma.material.findUnique({
      where: { id: materialId },
    });
    if (!material) {
      throw new BadRequestException(`Material ${materialId} not found`);
    }

    const now = new Date();
    const rules = await this.prisma.pricingRule.findMany({
      where: {
        materialId,
        isActive: true,
        effectiveFrom: { lte: now },
        OR: [{ effectiveTo: null }, { effectiveTo: { gte: now } }],
      },
      orderBy: { minQuantity: 'desc' },
    });

    const areaMatch = rules.find(
      (r) =>
        r.serviceAreaId === serviceAreaId &&
        quantity >= r.minQuantity &&
        (r.maxQuantity === null || quantity <= r.maxQuantity),
    );
    if (areaMatch) return areaMatch.ratePerUnit;

    const globalMatch = rules.find(
      (r) =>
        r.serviceAreaId === null &&
        quantity >= r.minQuantity &&
        (r.maxQuantity === null || quantity <= r.maxQuantity),
    );
    return globalMatch ? globalMatch.ratePerUnit : material.baseRatePerUnit;
  }

  async estimate(dto: EstimateRequestDto) {
    let serviceAreaId: string | null = null;
    if (dto.pincode) {
      const area = await this.prisma.serviceArea.findUnique({
        where: { pincode: dto.pincode.trim() },
      });
      serviceAreaId = area?.id ?? null;
    }

    let totalWeightKg = 0;
    let totalEstimatedInr = 0;
    const breakdown: Array<{
      materialId: string;
      estimatedWeightKg: number;
      ratePerUnit: number;
      estimatedAmountInr: number;
    }> = [];

    for (const item of dto.items) {
      const rate = await this.resolveRate(
        item.materialId,
        item.estimatedWeightKg,
        serviceAreaId,
      );
      const amount = Math.round(rate * item.estimatedWeightKg * 100) / 100;
      totalWeightKg += item.estimatedWeightKg;
      totalEstimatedInr += amount;
      breakdown.push({
        materialId: item.materialId,
        estimatedWeightKg: item.estimatedWeightKg,
        ratePerUnit: rate,
        estimatedAmountInr: amount,
      });
    }

    return {
      totalWeightKg: Math.round(totalWeightKg * 100) / 100,
      totalEstimatedInr: Math.round(totalEstimatedInr * 100) / 100,
      breakdown,
    };
  }

  async upsertCategory(actorId: string, dto: UpsertCategoryDto) {
    const code = dto.code.trim().toUpperCase();
    const res = await this.prisma.materialCategory.upsert({
      where: { code },
      update: {
        name: dto.name.trim(),
        description: dto.description?.trim() ?? null,
        sortOrder: dto.sortOrder ?? 0,
        isActive: dto.isActive ?? true,
      },
      create: {
        code,
        name: dto.name.trim(),
        description: dto.description?.trim() ?? null,
        sortOrder: dto.sortOrder ?? 0,
        isActive: dto.isActive ?? true,
      },
    });
    await this.audit.log({
      actorId,
      action: 'UPSERT_CATEGORY',
      entityType: 'material_categories',
      entityId: res.id,
      metadata: { code: res.code },
    });
    return res;
  }

  async upsertMaterial(actorId: string, dto: UpsertMaterialDto) {
    const code = dto.code.trim().toUpperCase();
    const res = await this.prisma.material.upsert({
      where: { code },
      update: {
        categoryId: dto.categoryId,
        name: dto.name.trim(),
        unit: dto.unit?.trim() || 'KG',
        shortNote: dto.shortNote.trim(),
        preparationDetail: dto.preparationDetail.trim(),
        baseRatePerUnit: dto.baseRatePerUnit,
        minWeightKg: dto.minWeightKg ?? 1,
        isActive: dto.isActive ?? true,
      },
      create: {
        code,
        categoryId: dto.categoryId,
        name: dto.name.trim(),
        unit: dto.unit?.trim() || 'KG',
        shortNote: dto.shortNote.trim(),
        preparationDetail: dto.preparationDetail.trim(),
        baseRatePerUnit: dto.baseRatePerUnit,
        minWeightKg: dto.minWeightKg ?? 1,
        isActive: dto.isActive ?? true,
      },
    });
    await this.audit.log({
      actorId,
      action: 'UPSERT_MATERIAL',
      entityType: 'materials',
      entityId: res.id,
      metadata: { code: res.code, baseRatePerUnit: res.baseRatePerUnit },
    });
    return res;
  }

  async createPricingRule(actorId: string, dto: CreatePricingRuleDto) {
    const rule = await this.prisma.pricingRule.create({
      data: {
        materialId: dto.materialId,
        serviceAreaId: dto.serviceAreaId ?? null,
        minQuantity: dto.minQuantity ?? 0,
        maxQuantity: dto.maxQuantity ?? null,
        ratePerUnit: dto.ratePerUnit,
      },
    });
    await this.audit.log({
      actorId,
      action: 'CREATE_PRICING_RULE',
      entityType: 'pricing_rules',
      entityId: rule.id,
      metadata: { materialId: rule.materialId, ratePerUnit: rule.ratePerUnit },
    });
    return rule;
  }

  async upsertSlot(actorId: string, dto: UpsertSlotDto) {
    const code = dto.code.trim().toUpperCase();
    const slot = await this.prisma.pickupSlot.upsert({
      where: { code },
      update: {
        label: dto.label.trim(),
        startHour: dto.startHour,
        endHour: dto.endHour,
        maxCapacity: dto.maxCapacity ?? 25,
        isActive: dto.isActive ?? true,
      },
      create: {
        code,
        label: dto.label.trim(),
        startHour: dto.startHour,
        endHour: dto.endHour,
        maxCapacity: dto.maxCapacity ?? 25,
        isActive: dto.isActive ?? true,
      },
    });
    await this.audit.log({
      actorId,
      action: 'UPSERT_SLOT',
      entityType: 'pickup_slots',
      entityId: slot.id,
      metadata: { code: slot.code },
    });
    return slot;
  }

  async upsertServiceArea(actorId: string, dto: UpsertServiceAreaDto) {
    const pincode = dto.pincode.trim();
    const area = await this.prisma.serviceArea.upsert({
      where: { pincode },
      update: {
        name: dto.name.trim(),
        city: dto.city.trim(),
        isActive: dto.isActive ?? true,
      },
      create: {
        name: dto.name.trim(),
        city: dto.city.trim(),
        pincode,
        isActive: dto.isActive ?? true,
      },
    });
    await this.audit.log({
      actorId,
      action: 'UPSERT_SERVICE_AREA',
      entityType: 'service_areas',
      entityId: area.id,
      metadata: { pincode: area.pincode },
    });
    return area;
  }
}
