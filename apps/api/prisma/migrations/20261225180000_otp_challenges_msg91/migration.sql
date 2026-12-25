-- Additive migration for multi-channel OTP challenges (MSG91 SMS + Resend Email)
-- and per-contact verification flags.

DO $$
BEGIN
  CREATE TYPE "OtpChannel" AS ENUM ('EMAIL', 'PHONE');
EXCEPTION
  WHEN duplicate_object THEN NULL;
END $$;

ALTER TABLE "users"
  ADD COLUMN IF NOT EXISTS "is_phone_verified" BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS "otp_challenges" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "user_id" UUID,
  "purpose" "OtpPurpose" NOT NULL,
  "channel" "OtpChannel" NOT NULL,
  "destination" TEXT NOT NULL,
  "masked_destination" TEXT NOT NULL,
  "otp_hash" TEXT,
  "provider_name" TEXT NOT NULL,
  "provider_request_id" TEXT,
  "delivery_status" TEXT NOT NULL DEFAULT 'PENDING',
  "attempts" INTEGER NOT NULL DEFAULT 0,
  "max_attempts" INTEGER NOT NULL DEFAULT 5,
  "expires_at" TIMESTAMP(3) NOT NULL,
  "verified_at" TIMESTAMP(3),
  "used_at" TIMESTAMP(3),
  "request_ip" TEXT,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "otp_challenges_pkey" PRIMARY KEY ("id")
);

CREATE INDEX IF NOT EXISTS "otp_challenges_user_id_purpose_created_at_idx"
  ON "otp_challenges"("user_id", "purpose", "created_at");
CREATE INDEX IF NOT EXISTS "otp_challenges_destination_channel_created_at_idx"
  ON "otp_challenges"("destination", "channel", "created_at");
CREATE INDEX IF NOT EXISTS "otp_challenges_request_ip_created_at_idx"
  ON "otp_challenges"("request_ip", "created_at");
