-- Rollback for 20261225110000_notification_prefs_and_capabilities

DROP INDEX IF EXISTS "chat_participants_user_id_is_muted_idx";

ALTER TABLE "chat_participants"
  DROP COLUMN IF EXISTS "last_dismissed_at",
  DROP COLUMN IF EXISTS "muted_until",
  DROP COLUMN IF EXISTS "is_muted";

ALTER TABLE "user_devices"
  DROP COLUMN IF EXISTS "supports_data_notifications",
  DROP COLUMN IF EXISTS "app_version";
