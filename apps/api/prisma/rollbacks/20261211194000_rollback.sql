-- Safe Rollback Script for 20261211194000_customer_chat_otp_devices
-- Reverses added tables/columns without dropping existing users, pickups, or chat messages.

ALTER TABLE "chat_messages" DROP CONSTRAINT IF EXISTS "chat_messages_reply_to_id_fkey";
ALTER TABLE "chat_messages" DROP COLUMN IF EXISTS "delivered_at";
ALTER TABLE "chat_messages" DROP COLUMN IF EXISTS "reply_to_id";

DROP TABLE IF EXISTS "user_reports";
DROP TABLE IF EXISTS "blocked_users";
DROP TABLE IF EXISTS "user_devices";
DROP TABLE IF EXISTS "email_otps";

DROP INDEX IF EXISTS "refresh_tokens_user_id_device_key_idx";
ALTER TABLE "refresh_tokens" DROP COLUMN IF EXISTS "device_key";

DROP INDEX IF EXISTS "users_go_scrap_id_key";
ALTER TABLE "users" ALTER COLUMN "go_scrap_id" DROP DEFAULT;
ALTER TABLE "users"
  DROP COLUMN IF EXISTS "notifications_enabled",
  DROP COLUMN IF EXISTS "show_last_seen",
  DROP COLUMN IF EXISTS "show_online_status",
  DROP COLUMN IF EXISTS "is_email_verified",
  DROP COLUMN IF EXISTS "go_scrap_id";

DROP TYPE IF EXISTS "OtpPurpose";
DROP SEQUENCE IF EXISTS "goscrap_user_id_seq";
