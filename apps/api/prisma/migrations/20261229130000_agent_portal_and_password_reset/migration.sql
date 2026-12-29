-- Forward-only migration: Agent KYC profile/private doc keys, approval history,
-- FCM pre-login token, password reset tokens, and pickup assignment history.

ALTER TABLE "agent_registration_requests"
  ADD COLUMN IF NOT EXISTS "date_of_birth" TEXT,
  ADD COLUMN IF NOT EXISTS "current_address" TEXT,
  ADD COLUMN IF NOT EXISTS "aadhaar_address" TEXT,
  ADD COLUMN IF NOT EXISTS "aadhaar_masked" TEXT,
  ADD COLUMN IF NOT EXISTS "profile_photo_key" TEXT,
  ADD COLUMN IF NOT EXISTS "aadhaar_doc_key" TEXT,
  ADD COLUMN IF NOT EXISTS "pan_doc_key" TEXT,
  ADD COLUMN IF NOT EXISTS "driving_license_doc_key" TEXT,
  ADD COLUMN IF NOT EXISTS "fcm_token" TEXT,
  ADD COLUMN IF NOT EXISTS "approval_history_json" JSONB;

CREATE TABLE IF NOT EXISTS "password_reset_tokens" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "user_id" UUID NOT NULL,
  "email" TEXT NOT NULL,
  "code_hash" TEXT NOT NULL,
  "attempts" INTEGER NOT NULL DEFAULT 0,
  "max_attempts" INTEGER NOT NULL DEFAULT 5,
  "expires_at" TIMESTAMP(3) NOT NULL,
  "used_at" TIMESTAMP(3),
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "password_reset_tokens_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "password_reset_tokens_user_id_fkey"
    FOREIGN KEY ("user_id") REFERENCES "users"("id")
    ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "password_reset_tokens_email_created_at_idx"
  ON "password_reset_tokens"("email", "created_at");

CREATE TABLE IF NOT EXISTS "pickup_assignment_history" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "pickup_id" UUID NOT NULL,
  "previous_agent_id" UUID,
  "new_agent_id" UUID NOT NULL,
  "assigned_by_id" UUID NOT NULL,
  "reason" TEXT,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "pickup_assignment_history_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "pickup_assignment_history_pickup_id_fkey"
    FOREIGN KEY ("pickup_id") REFERENCES "pickups"("id")
    ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "pickup_assignment_history_pickup_id_idx"
  ON "pickup_assignment_history"("pickup_id");
