-- Non-destructive migration for Customer-to-Customer Chat, Email OTP, GoScrap IDs & Multi-Device FCM

-- 1. Create sequence for unique sequential GoScrap Customer IDs (GS-100001+)
CREATE SEQUENCE IF NOT EXISTS "goscrap_user_id_seq" START WITH 100001 INCREMENT BY 1 NO MINVALUE NO MAXVALUE CACHE 1;

-- 2. Create Enum OtpPurpose
DO $$ BEGIN
  CREATE TYPE "OtpPurpose" AS ENUM ('REGISTER', 'LOGIN');
EXCEPTION
  WHEN duplicate_object THEN null;
END $$;

-- 3. Extend users table safely without losing existing rows
ALTER TABLE "users"
  ADD COLUMN IF NOT EXISTS "go_scrap_id" TEXT,
  ADD COLUMN IF NOT EXISTS "is_email_verified" BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS "show_online_status" BOOLEAN NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS "show_last_seen" BOOLEAN NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS "notifications_enabled" BOOLEAN NOT NULL DEFAULT true;

ALTER TABLE "users" ALTER COLUMN "password_hash" DROP NOT NULL;

-- Backfill existing users deterministically with GS-100001.. and mark legacy/seeded users verified
WITH ordered_users AS (
  SELECT "id", ('GS-' || nextval('goscrap_user_id_seq')::text) AS assigned_id
  FROM "users"
  WHERE "go_scrap_id" IS NULL
  ORDER BY "created_at" ASC
)
UPDATE "users" u
SET "go_scrap_id" = o.assigned_id,
    "is_email_verified" = true
FROM ordered_users o
WHERE u."id" = o."id";

ALTER TABLE "users"
  ALTER COLUMN "go_scrap_id" SET DEFAULT ('GS-' || nextval('goscrap_user_id_seq')::text),
  ALTER COLUMN "go_scrap_id" SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS "users_go_scrap_id_key" ON "users"("go_scrap_id");

-- 4. Extend refresh_tokens with optional device_key
ALTER TABLE "refresh_tokens"
  ADD COLUMN IF NOT EXISTS "device_key" TEXT;

CREATE INDEX IF NOT EXISTS "refresh_tokens_user_id_device_key_idx" ON "refresh_tokens"("user_id", "device_key");

-- 5. Email OTP storage (hashed OTPs, 5-min expiry, attempt counter, rate-limit indexes)
CREATE TABLE IF NOT EXISTS "email_otps" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "email" TEXT NOT NULL,
  "purpose" "OtpPurpose" NOT NULL,
  "otp_hash" TEXT NOT NULL,
  "pending_name" TEXT,
  "pending_phone" TEXT,
  "pending_password_hash" TEXT,
  "request_ip" TEXT,
  "attempts" INTEGER NOT NULL DEFAULT 0,
  "max_attempts" INTEGER NOT NULL DEFAULT 5,
  "expires_at" TIMESTAMP(3) NOT NULL,
  "used_at" TIMESTAMP(3),
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "email_otps_pkey" PRIMARY KEY ("id")
);

CREATE INDEX IF NOT EXISTS "email_otps_email_purpose_created_at_idx" ON "email_otps"("email", "purpose", "created_at");
CREATE INDEX IF NOT EXISTS "email_otps_request_ip_created_at_idx" ON "email_otps"("request_ip", "created_at");

-- 6. Multi-device FCM & session tracking
CREATE TABLE IF NOT EXISTS "user_devices" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "user_id" UUID NOT NULL,
  "device_key" TEXT NOT NULL,
  "device_name" TEXT,
  "platform" TEXT NOT NULL DEFAULT 'android',
  "fcm_token" TEXT,
  "is_active" BOOLEAN NOT NULL DEFAULT true,
  "last_active_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "user_devices_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "user_devices_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "user_devices_user_id_device_key_key" ON "user_devices"("user_id", "device_key");
CREATE INDEX IF NOT EXISTS "user_devices_user_id_is_active_idx" ON "user_devices"("user_id", "is_active");
CREATE INDEX IF NOT EXISTS "user_devices_fcm_token_idx" ON "user_devices"("fcm_token");

-- Backfill existing single user.fcm_token into user_devices safely
INSERT INTO "user_devices" ("user_id", "device_key", "platform", "fcm_token", "is_active")
SELECT "id", 'legacy-' || "id"::text, 'android', "fcm_token", true
FROM "users"
WHERE "fcm_token" IS NOT NULL AND length(trim("fcm_token")) > 0
ON CONFLICT ("user_id", "device_key") DO NOTHING;

-- 7. Customer blocking & abuse reporting
CREATE TABLE IF NOT EXISTS "blocked_users" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "blocker_id" UUID NOT NULL,
  "blocked_id" UUID NOT NULL,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "blocked_users_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "blocked_users_blocker_id_fkey" FOREIGN KEY ("blocker_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "blocked_users_blocked_id_fkey" FOREIGN KEY ("blocked_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "blocked_users_blocker_id_blocked_id_key" ON "blocked_users"("blocker_id", "blocked_id");
CREATE INDEX IF NOT EXISTS "blocked_users_blocked_id_idx" ON "blocked_users"("blocked_id");

CREATE TABLE IF NOT EXISTS "user_reports" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "reporter_id" UUID NOT NULL,
  "reported_id" UUID NOT NULL,
  "conversation_id" UUID,
  "reason" TEXT NOT NULL,
  "details" TEXT,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "user_reports_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "user_reports_reporter_id_fkey" FOREIGN KEY ("reporter_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "user_reports_reported_id_fkey" FOREIGN KEY ("reported_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "user_reports_reported_id_idx" ON "user_reports"("reported_id");

-- 8. Delivery timestamp & reply link on chat_messages
ALTER TABLE "chat_messages"
  ADD COLUMN IF NOT EXISTS "reply_to_id" UUID,
  ADD COLUMN IF NOT EXISTS "delivered_at" TIMESTAMP(3);

DO $$ BEGIN
  ALTER TABLE "chat_messages"
    ADD CONSTRAINT "chat_messages_reply_to_id_fkey"
    FOREIGN KEY ("reply_to_id") REFERENCES "chat_messages"("id") ON DELETE SET NULL ON UPDATE CASCADE;
EXCEPTION
  WHEN duplicate_object THEN null;
END $$;
