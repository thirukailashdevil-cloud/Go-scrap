import { PrismaClient, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import * as fs from 'fs';
import * as path from 'path';

function loadDotEnvIfPresent() {
  const envPath = path.resolve(__dirname, '..', '.env');
  if (!fs.existsSync(envPath)) return;
  for (const rawLine of fs.readFileSync(envPath, 'utf8').split(/\r?\n/)) {
    const m = rawLine.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/);
    if (!m) continue;
    const key = m[1];
    if (process.env[key] !== undefined && process.env[key] !== '') continue;
    process.env[key] = m[2].replace(/^["']|["']$/g, '');
  }
}

loadDotEnvIfPresent();

const prisma = new PrismaClient();

async function main() {
  const username = (process.env.BOOTSTRAP_ADMIN_USERNAME || '').trim();
  const password = process.env.BOOTSTRAP_ADMIN_PASSWORD || '';
  const optionalEmail = (process.env.BOOTSTRAP_ADMIN_EMAIL || '').trim().toLowerCase();

  if (!username || username.length < 2) {
    throw new Error(
      'BOOTSTRAP_ADMIN_USERNAME environment variable is required (min 2 chars).',
    );
  }
  if (!password || password.length < 8) {
    throw new Error(
      'BOOTSTRAP_ADMIN_PASSWORD environment variable is required (min 8 chars).',
    );
  }

  const nonAdminUsernameConflict = await prisma.user.findFirst({
    where: {
      username: { equals: username, mode: 'insensitive' },
      role: { not: UserRole.ADMIN },
    },
    select: { id: true, email: true, role: true },
  });
  if (nonAdminUsernameConflict) {
    throw new Error(
      `Username "${username}" is already assigned to non-ADMIN user ${nonAdminUsernameConflict.id} (${nonAdminUsernameConflict.role}).`,
    );
  }

  const existingAdmins = await prisma.user.findMany({
    where: { role: UserRole.ADMIN },
    select: { id: true, email: true, username: true, fullName: true },
    orderBy: { createdAt: 'asc' },
  });

  const passwordHash = await bcrypt.hash(password, 10);

  if (existingAdmins.length === 0) {
    const email = optionalEmail || `${username.toLowerCase()}@goscrap.in`;
    const created = await prisma.user.create({
      data: {
        username,
        email,
        fullName: 'GoScrap Admin',
        passwordHash,
        role: UserRole.ADMIN,
        isEmailVerified: true,
        isActive: true,
      },
      select: { id: true, goScrapId: true, username: true, email: true, role: true },
    });
    console.log('BOOTSTRAP_ADMIN CREATED:', JSON.stringify(created));
    return;
  }

  let targetAdmin = existingAdmins[0];
  if (existingAdmins.length > 1) {
    const exactMatch = existingAdmins.filter(
      (a) =>
        (a.username && a.username.toLowerCase() === username.toLowerCase()) ||
        (optionalEmail && a.email.toLowerCase() === optionalEmail),
    );
    if (exactMatch.length !== 1) {
      throw new Error(
        `Ambiguous ADMIN accounts found (${existingAdmins.length}): ${existingAdmins
          .map((a) => `${a.id}:${a.username || a.email}`)
          .join(', ')}. Stopping without altering arbitrary Admin accounts.`,
      );
    }
    targetAdmin = exactMatch[0];
  }

  const updated = await prisma.user.update({
    where: { id: targetAdmin.id },
    data: {
      username,
      passwordHash,
      isActive: true,
      isEmailVerified: true,
      mustReauth: false,
    },
    select: { id: true, goScrapId: true, username: true, email: true, role: true },
  });

  console.log('BOOTSTRAP_ADMIN UPDATED:', JSON.stringify(updated));
}

main()
  .catch((err) => {
    console.error('BOOTSTRAP_ADMIN FAILED:', err?.message || err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
