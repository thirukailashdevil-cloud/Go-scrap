-- Additive migration for separate Customer & Pickup Agent registration fields
-- and extended application workflow statuses.

ALTER TYPE "AgentRequestStatus" ADD VALUE IF NOT EXISTS 'DRAFT';
ALTER TYPE "AgentRequestStatus" ADD VALUE IF NOT EXISTS 'SUBMITTED';
ALTER TYPE "AgentRequestStatus" ADD VALUE IF NOT EXISTS 'UNDER_REVIEW';
ALTER TYPE "AgentRequestStatus" ADD VALUE IF NOT EXISTS 'NEEDS_CORRECTION';

ALTER TABLE "users"
  ADD COLUMN IF NOT EXISTS "terms_accepted_at" TIMESTAMP(3);

ALTER TABLE "agent_registration_requests"
  ADD COLUMN IF NOT EXISTS "address_line_1" TEXT,
  ADD COLUMN IF NOT EXISTS "city" TEXT,
  ADD COLUMN IF NOT EXISTS "state" TEXT,
  ADD COLUMN IF NOT EXISTS "pincode" TEXT,
  ADD COLUMN IF NOT EXISTS "vehicle_info" TEXT,
  ADD COLUMN IF NOT EXISTS "government_id_number" TEXT,
  ADD COLUMN IF NOT EXISTS "document_urls_json" JSONB,
  ADD COLUMN IF NOT EXISTS "terms_accepted_at" TIMESTAMP(3),
  ADD COLUMN IF NOT EXISTS "correction_notes" TEXT;
