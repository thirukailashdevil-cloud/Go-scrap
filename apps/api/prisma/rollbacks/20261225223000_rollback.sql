-- Rollback for 20261225223000_chat_video_addendum

DROP TABLE IF EXISTS "chat_custom_filters";
DROP INDEX IF EXISTS "chat_participants_user_id_is_favourite_idx";

ALTER TABLE "chat_participants"
  DROP COLUMN IF EXISTS "call_vibrate",
  DROP COLUMN IF EXISTS "call_tone",
  DROP COLUMN IF EXISTS "message_vibrate",
  DROP COLUMN IF EXISTS "message_tone",
  DROP COLUMN IF EXISTS "wallpaper_key",
  DROP COLUMN IF EXISTS "media_visibility",
  DROP COLUMN IF EXISTS "is_favourite";
