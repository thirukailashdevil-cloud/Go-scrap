-- Rollback for 20261225220000_chat_premium_features

DROP TABLE IF EXISTS "chat_starred_messages";
DROP TABLE IF EXISTS "chat_message_reactions";
DROP INDEX IF EXISTS "chat_participants_user_id_is_archived_idx";

ALTER TABLE "chat_participants"
  DROP COLUMN IF EXISTS "is_archived",
  DROP COLUMN IF EXISTS "pinned_at",
  DROP COLUMN IF EXISTS "is_pinned";
