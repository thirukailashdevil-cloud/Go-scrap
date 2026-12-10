import { PrismaClient, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';

const prisma = new PrismaClient();

async function main() {
  const passwordHash = await bcrypt.hash('GoScrap@2026', 10);

  const admin = await prisma.user.upsert({
    where: { email: 'admin@goscrap.in' },
    update: {},
    create: {
      email: 'admin@goscrap.in',
      passwordHash,
      fullName: 'GoScrap Admin',
      phone: '+917092629836',
      role: UserRole.ADMIN,
    },
  });

  const agent = await prisma.user.upsert({
    where: { email: 'agent@goscrap.in' },
    update: {},
    create: {
      email: 'agent@goscrap.in',
      passwordHash,
      fullName: 'Karthik Pickup Agent',
      phone: '+917092616326',
      role: UserRole.PICKUP_AGENT,
    },
  });

  const customer = await prisma.user.upsert({
    where: { email: 'customer@goscrap.in' },
    update: {},
    create: {
      email: 'customer@goscrap.in',
      passwordHash,
      fullName: 'Ananya Customer',
      phone: '+919876543210',
      role: UserRole.CUSTOMER,
    },
  });

  const existingDefaultAddr = await prisma.address.findFirst({
    where: { userId: customer.id, isDefault: true },
  });
  if (!existingDefaultAddr) {
    await prisma.address.create({
      data: {
        userId: customer.id,
        label: 'Home',
        addressLine1: '18 Mint Street, Old Washermenpet',
        city: 'Chennai',
        state: 'Tamil Nadu',
        pincode: '600021',
        isDefault: true,
      },
    });
  }

  const areas = [
    { name: 'Old Washermenpet', city: 'Chennai', pincode: '600021' },
    { name: 'Tondiarpet', city: 'Chennai', pincode: '600081' },
    { name: 'Anna Nagar', city: 'Chennai', pincode: '600040' },
  ];
  for (const area of areas) {
    await prisma.serviceArea.upsert({
      where: { pincode: area.pincode },
      update: { name: area.name, city: area.city, isActive: true },
      create: area,
    });
  }

  const slots = [
    { code: 'MORNING', label: 'Morning: 9am–12pm', startHour: 9, endHour: 12, maxCapacity: 25 },
    { code: 'AFTERNOON', label: 'Afternoon: 12pm–4pm', startHour: 12, endHour: 16, maxCapacity: 25 },
    { code: 'EVENING', label: 'Evening: 4pm–7pm', startHour: 16, endHour: 19, maxCapacity: 25 },
  ];
  for (const slot of slots) {
    await prisma.pickupSlot.upsert({
      where: { code: slot.code },
      update: slot,
      create: slot,
    });
  }

  const categories = [
    { code: 'DRY_RECYCLABLES', name: 'Dry Recyclables', description: 'Paper, cardboard, plastics & textiles', sortOrder: 1 },
    { code: 'METALS_EWASTE', name: 'Metals & E-Waste', description: 'Ferrous, non-ferrous & electronics', sortOrder: 2 },
    { code: 'GLASS_BULK', name: 'Glass & Bulk', description: 'Bottles, jars & community bulk scrap', sortOrder: 3 },
  ];

  const catMap = new Map<string, string>();
  for (const cat of categories) {
    const saved = await prisma.materialCategory.upsert({
      where: { code: cat.code },
      update: cat,
      create: cat,
    });
    catMap.set(cat.code, saved.id);
  }

  const materials = [
    {
      code: 'PAP',
      categoryCode: 'DRY_RECYCLABLES',
      name: 'Paper',
      unit: 'KG',
      shortNote: 'Newspapers, office paper & books',
      preparationDetail: 'Keep paper clean and dry. Separate laminated sheets and food-soiled paper before collection.',
      baseRatePerUnit: 14,
      minWeightKg: 2,
    },
    {
      code: 'PET',
      categoryCode: 'DRY_RECYCLABLES',
      name: 'Plastic',
      unit: 'KG',
      shortNote: 'Bottles, containers & rigid plastics',
      preparationDetail: 'Empty and rinse containers. Keep plastic types separated when possible; the team will assess suitability.',
      baseRatePerUnit: 12,
      minWeightKg: 2,
    },
    {
      code: 'MET',
      categoryCode: 'METALS_EWASTE',
      name: 'Metal',
      unit: 'KG',
      shortNote: 'Aluminium, copper & steel',
      preparationDetail: 'Separate metal items from other scrap. Flag sharp edges and heavy pieces to the pickup team.',
      baseRatePerUnit: 45,
      minWeightKg: 1,
    },
    {
      code: 'EEE',
      categoryCode: 'METALS_EWASTE',
      name: 'E-Waste',
      unit: 'KG',
      shortNote: 'Devices, cables & electronics',
      preparationDetail: 'Back up and erase personal data before handing over devices. Flag batteries and damaged electronics for safe handling.',
      baseRatePerUnit: 55,
      minWeightKg: 1,
    },
    {
      code: 'GLS',
      categoryCode: 'GLASS_BULK',
      name: 'Glass',
      unit: 'KG',
      shortNote: 'Bottles, jars & glass materials',
      preparationDetail: 'Rinse bottles and jars. Pack broken glass securely and clearly label it for the collection team.',
      baseRatePerUnit: 5,
      minWeightKg: 3,
    },
    {
      code: 'PAP_20',
      categoryCode: 'DRY_RECYCLABLES',
      name: 'Cardboard',
      unit: 'KG',
      shortNote: 'Boxes, cartons & packaging',
      preparationDetail: 'Flatten clean, dry boxes and remove plastic inserts. Keep wet or food-soiled cardboard separate.',
      baseRatePerUnit: 10,
      minWeightKg: 3,
    },
    {
      code: 'TEX',
      categoryCode: 'DRY_RECYCLABLES',
      name: 'Textile',
      unit: 'KG',
      shortNote: 'Clothing, fabric & household linen',
      preparationDetail: 'Bundle clean, dry textiles. Separate reusable clothing from damaged fabric for recycling or upcycling assessment.',
      baseRatePerUnit: 8,
      minWeightKg: 2,
    },
    {
      code: 'BLK',
      categoryCode: 'GLASS_BULK',
      name: 'Custom Bulk Scrap',
      unit: 'KG',
      shortNote: 'Communities, vendors & businesses',
      preparationDetail: 'Share material types, estimated volume and access details. Our team will coordinate an assessment.',
      baseRatePerUnit: 18,
      minWeightKg: 25,
    },
  ];

  for (const m of materials) {
    const categoryId = catMap.get(m.categoryCode)!;
    await prisma.material.upsert({
      where: { code: m.code },
      update: {
        categoryId,
        name: m.name,
        unit: m.unit,
        shortNote: m.shortNote,
        preparationDetail: m.preparationDetail,
        baseRatePerUnit: m.baseRatePerUnit,
        minWeightKg: m.minWeightKg,
        isActive: true,
      },
      create: {
        code: m.code,
        categoryId,
        name: m.name,
        unit: m.unit,
        shortNote: m.shortNote,
        preparationDetail: m.preparationDetail,
        baseRatePerUnit: m.baseRatePerUnit,
        minWeightKg: m.minWeightKg,
      },
    });
  }

  console.log('Seeded GoScrap DB:', { admin: admin.email, agent: agent.email, customer: customer.email });
}

main()
  .catch((err) => {
    console.error(err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
