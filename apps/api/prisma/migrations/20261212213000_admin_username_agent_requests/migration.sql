-- Non-destructive migration for Admin unique username and Admin-approved Agent onboarding

-- 1. Extend existing enums safely
ALTER TYPE "OtpPurpose" ADD VALUE IF NOT EXISTS 'AGENT_REGISTER';
ALTER TYPE "NotificationType" ADD VALUE IF NOT EXISTS 'AGENT_REGISTRATION_REQUEST';

-- 2. Create AgentRequestStatus enum
DO $$ BEGIN
  CREATE TYPE "AgentRequestStatus" AS ENUM ('PENDING', 'APPROVED', 'REJECTED');
EXCEPTION
  WHEN duplicate_object THEN null;
END $$;

-- 3. Add nullable unique username to users (never overwrites existing users)
ALTER TABLE "users"
  ADD COLUMN IF NOT EXISTS "username" TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS "users_username_key" ON "users"("username");
CREATE UNIQUE INDEX IF NOT EXISTS "users_username_lower_uq"
  ON "users" (LOWER("username"))
  WHERE "username" IS NOT NULL;

-- 4. Create agent_registration_requests table
CREATE TABLE IF NOT EXISTS "agent_registration_requests" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "full_name" TEXT NOT NULL,
  "email" TEXT NOT NULL,
  "phone" TEXT NOT NULL,
  "password_hash" TEXT,
  "application_details" TEXT,
  "status" "AgentRequestStatus" NOT NULL DEFAULT 'PENDING',
  "email_verified" BOOLEAN NOT NULL DEFAULT false,
  "submitted_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "reviewed_at" TIMESTAMP(3),
  "reviewed_by_id" UUID,
  "rejection_reason" TEXT,
  "created_user_id" UUID,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

  CONSTRAINT "agent_registration_requests_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "agent_registration_requests_reviewed_by_id_fkey"
    FOREIGN KEY ("reviewed_by_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT "agent_registration_requests_created_user_id_fkey"
    FOREIGN KEY ("created_user_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "agent_registration_requests_created_user_id_key"
  ON "agent_registration_requests"("created_user_id");
CREATE INDEX IF NOT EXISTS "agent_registration_requests_status_submitted_at_idx"
  ON "agent_registration_requests"("status", "submitted_at");
CREATE INDEX IF NOT EXISTS "agent_registration_requests_email_status_idx"
  ON "agent_registration_requests"("email", "status");
-- Guarantee only one active PENDING request per email at database level
CREATE UNIQUE INDEX IF NOT EXISTS "agent_registration_requests_pending_email_uq"
  ON "agent_registration_requests"("email")
  WHERE "status" = 'PENDING';
