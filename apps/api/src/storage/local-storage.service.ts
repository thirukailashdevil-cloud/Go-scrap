import { Injectable, BadRequestException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { promises as fs } from 'fs';
import * as path from 'path';
import { v4 as uuidv4 } from 'uuid';
import {
  StorageBucket,
  StorageService,
  StoredFileResult,
} from './storage.interface';

const ALLOWED_BUCKETS: ReadonlySet<StorageBucket> = new Set([
  'profiles',
  'pickup-images',
  'waste-images',
  'chat-attachments',
]);

@Injectable()
export class LocalStorageService implements StorageService {
  private readonly uploadRoot: string;
  private readonly publicBaseUrl: string;

  constructor(private readonly config: ConfigService) {
    this.uploadRoot = path.resolve(
      process.cwd(),
      this.config.get<string>('UPLOAD_DIR', './uploads'),
    );
    this.publicBaseUrl = this.config
      .get<string>('PUBLIC_BASE_URL', 'http://localhost:3000')
      .replace(/\/+$/, '');
  }

  async saveFile(
    bucket: StorageBucket,
    file: Express.Multer.File,
  ): Promise<StoredFileResult> {
    if (!ALLOWED_BUCKETS.has(bucket)) {
      throw new BadRequestException(`Unsupported storage bucket: ${bucket}`);
    }
    if (!file || !file.buffer) {
      throw new BadRequestException('Uploaded file is empty');
    }

    const bucketDir = path.join(this.uploadRoot, bucket);
    await fs.mkdir(bucketDir, { recursive: true });

    const safeExt = path.extname(file.originalname || '').replace(/[^a-zA-Z0-9.]/g, '').slice(0, 12);
    const fileName = `${uuidv4()}${safeExt}`;
    const storageKey = `${bucket}/${fileName}`;
    const targetPath = path.resolve(this.uploadRoot, storageKey);

    if (!targetPath.startsWith(bucketDir + path.sep)) {
      throw new BadRequestException('Invalid file path');
    }

    await fs.writeFile(targetPath, file.buffer);

    return {
      storageKey,
      url: this.getPublicUrl(storageKey),
      fileName: file.originalname || fileName,
      mimeType: file.mimetype || 'application/octet-stream',
      sizeBytes: file.size ?? file.buffer.length,
    };
  }

  async deleteFile(storageKey: string): Promise<void> {
    const normalized = storageKey.replace(/^\/+/, '');
    const targetPath = path.resolve(this.uploadRoot, normalized);
    if (!targetPath.startsWith(this.uploadRoot + path.sep)) {
      return;
    }
    await fs.unlink(targetPath).catch(() => undefined);
  }

  getPublicUrl(storageKey: string): string {
    const normalized = storageKey.replace(/^\/+/, '');
    return `${this.publicBaseUrl}/uploads/${normalized}`;
  }
}
