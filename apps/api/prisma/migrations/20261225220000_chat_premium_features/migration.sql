-- Forward-only, chat-only additive migration for pin, archive, reactions, and starred messages.

ALTER TABLE "chat_participants"
  ADD COLUMN IF NOT EXISTS "is_pinned" BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS "pinned_at" TIMESTAMP(3),
  ADD COLUMN IF NOT EXISTS "is_archived" BOOLEAN NOT NULL DEFAULT false;

CREATE INDEX IF NOT EXISTS "chat_participants_user_id_is_archived_idx"
  ON "chat_participants"("user_id", "is_archived");

CREATE TABLE IF NOT EXISTS "chat_message_reactions" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "message_id" UUID NOT NULL,
  "user_id" UUID NOT NULL,
  "emoji" TEXT NOT NULL,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "chat_message_reactions_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "chat_message_reactions_message_id_fkey"
    FOREIGN KEY ("message_id") REFERENCES "chat_messages"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "chat_message_reactions_message_id_user_id_emoji_key"
  ON "chat_message_reactions"("message_id", "user_id", "emoji");
CREATE INDEX IF NOT EXISTS "chat_message_reactions_message_id_idx"
  ON "chat_message_reactions"("message_id");

CREATE TABLE IF NOT EXISTS "chat_starred_messages" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "message_id" UUID NOT NULL,
  "user_id" UUID NOT NULL,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "chat_starred_messages_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "chat_starred_messages_message_id_fkey"
    FOREIGN KEY ("message_id") REFERENCES "chat_messages"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "chat_starred_messages_message_id_user_id_key"
  ON "chat_starred_messages"("message_id", "user_id");
CREATE INDEX IF NOT EXISTS "chat_starred_messages_user_id_created_at_idx"
  ON "chat_starred_messages"("user_id", "created_at");
