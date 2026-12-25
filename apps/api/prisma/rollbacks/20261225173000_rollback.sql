-- Rollback for 20261225173000_registration_enhancements (column rollback only;
-- PostgreSQL does not support dropping enum values safely in-place).

ALTER TABLE "agent_registration_requests"
  DROP COLUMN IF EXISTS "correction_notes",
  DROP COLUMN IF EXISTS "terms_accepted_at",
  DROP COLUMN IF EXISTS "document_urls_json",
  DROP COLUMN IF EXISTS "government_id_number",
  DROP COLUMN IF EXISTS "vehicle_info",
  DROP COLUMN IF EXISTS "pincode",
  DROP COLUMN IF EXISTS "state",
  DROP COLUMN IF EXISTS "city",
  DROP COLUMN IF EXISTS "address_line_1";

ALTER TABLE "users"
  DROP COLUMN IF EXISTS "terms_accepted_at";
