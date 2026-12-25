-- Forward-only chat-only migration for Video Reference Addendum:
-- Favourites, media visibility, per-chat wallpaper & notification preferences, custom filters.

ALTER TABLE "chat_participants"
  ADD COLUMN IF NOT EXISTS "is_favourite" BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS "media_visibility" TEXT NOT NULL DEFAULT 'DEFAULT',
  ADD COLUMN IF NOT EXISTS "wallpaper_key" TEXT NOT NULL DEFAULT 'DEFAULT',
  ADD COLUMN IF NOT EXISTS "message_tone" TEXT,
  ADD COLUMN IF NOT EXISTS "message_vibrate" BOOLEAN NOT NULL DEFAULT true,
  ADD COLUMN IF NOT EXISTS "call_tone" TEXT,
  ADD COLUMN IF NOT EXISTS "call_vibrate" BOOLEAN NOT NULL DEFAULT true;

CREATE INDEX IF NOT EXISTS "chat_participants_user_id_is_favourite_idx"
  ON "chat_participants"("user_id", "is_favourite");

CREATE TABLE IF NOT EXISTS "chat_custom_filters" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "user_id" UUID NOT NULL,
  "name" TEXT NOT NULL,
  "conversation_ids_json" JSONB NOT NULL DEFAULT '[]'::jsonb,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "chat_custom_filters_pkey" PRIMARY KEY ("id")
);

CREATE INDEX IF NOT EXISTS "chat_custom_filters_user_id_idx"
  ON "chat_custom_filters"("user_id");
