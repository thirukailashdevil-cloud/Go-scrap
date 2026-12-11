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

export function prepareStoredObject(
  bucket: StorageBucket,
  file: Express.Multer.File,
): PreparedStoredObject {
  if (!ALLOWED_STORAGE_BUCKETS.has(bucket)) {
    throw new BadRequestException(`Unsupported storage bucket: ${bucket}`);
  }
  if (!file || !file.buffer) {
    throw new BadRequestException('Uploaded file is empty');
  }

  const safeExt = path
    .extname(file.originalname || '')
    .replace(/[^a-zA-Z0-9.]/g, '')
    .slice(0, 12);
  const fileName = `${uuidv4()}${safeExt}`;
  return {
    storageKey: `${bucket}/${fileName}`,
    fileName,
    originalName: file.originalname || fileName,
    mimeType: file.mimetype || 'application/octet-stream',
    sizeBytes: file.size ?? file.buffer.length,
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
