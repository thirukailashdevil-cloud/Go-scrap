import { BadRequestException } from '@nestjs/common';
import * as path from 'path';
import { v4 as uuidv4 } from 'uuid';

export type StorageBucket =
  | 'profiles'
  | 'pickup-images'
  | 'waste-images'
  | 'chat-attachments';

export const ALLOWED_STORAGE_BUCKETS: ReadonlySet<StorageBucket> = new Set([
  'profiles',
  'pickup-images',
  'waste-images',
  'chat-attachments',
]);

export interface PreparedStoredObject {
  storageKey: string;
  fileName: string;
  originalName: string;
  mimeType: string;
  sizeBytes: number;
}

export const ALLOWED_CHAT_MIME_TYPES: ReadonlySet<string> = new Set([
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
  'image/gif',
  'image/heic',
  'image/heif',
  'video/mp4',
  'video/webm',
  'video/3gpp',
  'video/quicktime',
  'audio/mpeg',
  'audio/mp4',
  'audio/m4a',
  'audio/x-m4a',
  'audio/aac',
  'audio/ogg',
  'audio/wav',
  'audio/webm',
  'audio/3gpp',
  'application/pdf',
  'text/plain',
  'application/msword',
  'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/vnd.ms-excel',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
]);

export const MAX_UPLOAD_SIZE_BYTES = 10 * 1024 * 1024;

export function sanitizeOriginalFileName(raw: string, fallback: string): string {
  const base = path.basename(raw || '').replace(/[^\w.\- ()]/g, '_').trim();
  return base.slice(0, 120) || fallback;
}

export function prepareStoredObject(
  bucket: StorageBucket,
  file: Express.Multer.File,
): PreparedStoredObject {
  if (!ALLOWED_STORAGE_BUCKETS.has(bucket)) {
    throw new BadRequestException(`Unsupported storage bucket: ${bucket}`);
  }
  if (!file || !file.buffer || file.buffer.length === 0) {
    throw new BadRequestException('Uploaded file is empty');
  }
  const sizeBytes = file.size ?? file.buffer.length;
  if (sizeBytes > MAX_UPLOAD_SIZE_BYTES) {
    throw new BadRequestException('File exceeds the 10 MB upload limit');
  }

  const normalizedMime = (file.mimetype || 'application/octet-stream')
    .split(';')[0]
    .trim()
    .toLowerCase();

  if (bucket === 'chat-attachments') {
    if (!ALLOWED_CHAT_MIME_TYPES.has(normalizedMime)) {
      throw new BadRequestException(`Unsupported attachment type: ${normalizedMime}`);
    }
  } else if (!normalizedMime.startsWith('image/')) {
    throw new BadRequestException(`Only image uploads are allowed for ${bucket}`);
  }

  const safeExt = path
    .extname(file.originalname || '')
    .replace(/[^a-zA-Z0-9.]/g, '')
    .slice(0, 12);
  const fileName = `${uuidv4()}${safeExt}`;
  return {
    storageKey: `${bucket}/${fileName}`,
    fileName,
    originalName: sanitizeOriginalFileName(file.originalname || '', fileName),
    mimeType: normalizedMime,
    sizeBytes,
  };
}

export interface StoredFileResult {
  storageKey: string;
  url: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
}

export interface StorageService {
  saveFile(
    bucket: StorageBucket,
    file: Express.Multer.File,
  ): Promise<StoredFileResult>;
  deleteFile(storageKey: string): Promise<void>;
  getPublicUrl(storageKey: string): string;
}

export const STORAGE_SERVICE = Symbol('STORAGE_SERVICE');
