-- Additive, backward-compatible migration for notification mute preferences
-- and data-only FCM capability negotiation on Android devices.

ALTER TABLE "user_devices"
  ADD COLUMN IF NOT EXISTS "app_version" TEXT,
  ADD COLUMN IF NOT EXISTS "supports_data_notifications" BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE "chat_participants"
  ADD COLUMN IF NOT EXISTS "is_muted" BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS "muted_until" TIMESTAMP(3),
  ADD COLUMN IF NOT EXISTS "last_dismissed_at" TIMESTAMP(3);

CREATE INDEX IF NOT EXISTS "chat_participants_user_id_is_muted_idx"
  ON "chat_participants"("user_id", "is_muted");
