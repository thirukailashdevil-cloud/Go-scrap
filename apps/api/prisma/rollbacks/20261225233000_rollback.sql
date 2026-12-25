-- Rollback for 20261225233000_chat_stickers
-- Note: PostgreSQL enum values cannot be dropped directly without recreating the enum type.
DROP TABLE IF EXISTS "chat_stickers";
DROP TABLE IF EXISTS "chat_sticker_packs";
