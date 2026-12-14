import 'dotenv/config';
import { PrismaClient, UserRole } from '@prisma/client';
import * as bcrypt from 'bcryptjs';
import * as readline from 'readline';

function askQuestion(rl: readline.Interface, prompt: string): Promise<string> {
  return new Promise((resolve) => {
    rl.question(prompt, (answer) => resolve(answer));
  });
}

function askPassword(prompt: string): Promise<string> {
  return new Promise((resolve) => {
    if (!process.stdin.isTTY) {
      const rl = readline.createInterface({
        input: process.stdin,
        output: process.stdout,
      });
      rl.question(prompt, (answer) => {
        rl.close();
        resolve(answer);
      });
      return;
    }

    process.stdout.write(prompt);
    const stdin = process.stdin;
    const wasRaw = stdin.isRaw;
    stdin.setRawMode(true);
    stdin.resume();
    stdin.setEncoding('utf8');

    let value = '';
    const onData = (ch: string) => {
      if (ch === '\r' || ch === '\n' || ch === '\u0004') {
        stdin.setRawMode(Boolean(wasRaw));
        stdin.pause();
        stdin.removeListener('data', onData);
        process.stdout.write('\n');
        resolve(value);
      } else if (ch === '\u0003') {
        stdin.setRawMode(Boolean(wasRaw));
        process.stdout.write('\n');
        process.exit(130);
      } else if (ch === '\u007f' || ch === '\b') {
        if (value.length > 0) {
          value = value.slice(0, -1);
          process.stdout.write('\b \b');
        }
      } else {
        value += ch;
        process.stdout.write('*');
      }
    };
    stdin.on('data', onData);
  });
}

async function main() {
  const prisma = new PrismaClient();
  const rl = readline.createInterface({
    input: process.stdin,
    output: process.stdout,
  });

  try {
    const existingAdmins = await prisma.user.findMany({
      where: { role: UserRole.ADMIN },
      select: { id: true, username: true, email: true, goScrapId: true, isActive: true },
    });

    if (existingAdmins.length > 0) {
      const primary = existingAdmins[0];
      console.log(
        `Initial Admin account already exists (username=${primary.username || '(unset)'}, email=${primary.email}, goScrapId=${primary.goScrapId}, active=${primary.isActive}). Duplicate creation blocked.`,
      );
      return;
    }

    const rawUsername = (await askQuestion(rl, 'Admin username (e.g. Nithu): ')).trim();
    if (!/^[a-zA-Z0-9._-]{3,32}$/.test(rawUsername)) {
      throw new Error('Username must be 3-32 characters (letters, digits, ., _, -).');
    }

    const rawEmail = (await askQuestion(rl, 'Admin email (e.g. admin@goscrap.in): '))
      .trim()
      .toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(rawEmail)) {
      throw new Error('Enter a valid email address.');
    }

    const rawFullName = (
      await askQuestion(rl, 'Admin full name [GoScrap Admin]: ')
    ).trim();
    const fullName = rawFullName.length >= 2 ? rawFullName : 'GoScrap Admin';

    rl.close();

    const password = await askPassword('Admin password (min 8 chars): ');
    if (password.length < 8) {
      throw new Error('Password must be at least 8 characters.');
    }
    const confirm = await askPassword('Confirm Admin password: ');
    if (password !== confirm) {
      throw new Error('Passwords do not match.');
    }

    const emailInUse = await prisma.user.findUnique({ where: { email: rawEmail } });
    if (emailInUse) {
      throw new Error(`Email ${rawEmail} is already in use by another account.`);
    }

    const passwordHash = await bcrypt.hash(password, 10);
    const created = await prisma.user.create({
      data: {
        username: rawUsername,
        email: rawEmail,
        fullName,
        passwordHash,
        role: UserRole.ADMIN,
        isActive: true,
        isEmailVerified: true,
      },
      select: {
        id: true,
        goScrapId: true,
        username: true,
        email: true,
        role: true,
        isActive: true,
      },
    });

    console.log(
      `ADMIN_CREATED: ${JSON.stringify({
        id: created.id,
        goScrapId: created.goScrapId,
        username: created.username,
        email: created.email,
        role: created.role,
        isActive: created.isActive,
      })}`,
    );
  } finally {
    rl.close();
    await prisma.$disconnect();
  }
}

main().catch((err) => {
  console.error('admin:create failed:', err?.message || err);
  process.exit(1);
});
