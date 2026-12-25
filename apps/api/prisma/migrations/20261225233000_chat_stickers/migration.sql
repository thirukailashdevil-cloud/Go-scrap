-- Forward-only migration: Chat sticker packs & STICKER message type
ALTER TYPE "ChatMessageType" ADD VALUE IF NOT EXISTS 'STICKER';

CREATE TABLE IF NOT EXISTS "chat_sticker_packs" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "slug" TEXT NOT NULL,
  "title" TEXT NOT NULL,
  "is_active" BOOLEAN NOT NULL DEFAULT true,
  "sort_order" INTEGER NOT NULL DEFAULT 0,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "chat_sticker_packs_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX IF NOT EXISTS "chat_sticker_packs_slug_key"
  ON "chat_sticker_packs"("slug");

CREATE TABLE IF NOT EXISTS "chat_stickers" (
  "id" UUID NOT NULL DEFAULT gen_random_uuid(),
  "pack_id" UUID NOT NULL,
  "code" TEXT NOT NULL,
  "label" TEXT NOT NULL,
  "mime_type" TEXT NOT NULL DEFAULT 'image/png',
  "sort_order" INTEGER NOT NULL DEFAULT 0,
  "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "chat_stickers_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "chat_stickers_pack_id_fkey"
    FOREIGN KEY ("pack_id") REFERENCES "chat_sticker_packs"("id")
    ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS "chat_stickers_code_key"
  ON "chat_stickers"("code");

CREATE INDEX IF NOT EXISTS "chat_stickers_pack_id_idx"
  ON "chat_stickers"("pack_id");
