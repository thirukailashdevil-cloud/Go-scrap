import { Injectable, BadRequestException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { promises as fs } from 'fs';
import * as path from 'path';
import {
  prepareStoredObject,
  StorageBucket,
  StorageService,
  StoredFileResult,
} from './storage.interface';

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
    const prepared = prepareStoredObject(bucket, file);
    const bucketDir = path.join(this.uploadRoot, bucket);
    await fs.mkdir(bucketDir, { recursive: true });

    const storageKey = prepared.storageKey;
    const targetPath = path.resolve(this.uploadRoot, storageKey);

    if (!targetPath.startsWith(bucketDir + path.sep)) {
      throw new BadRequestException('Invalid file path');
    }

    await fs.writeFile(targetPath, file.buffer);

    return {
      storageKey,
      url: this.getPublicUrl(storageKey),
      fileName: prepared.originalName,
      mimeType: prepared.mimeType,
      sizeBytes: prepared.sizeBytes,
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
