import {
  DeleteObjectCommand,
  PutObjectCommand,
  S3Client,
} from '@aws-sdk/client-s3';
import { BadRequestException, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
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
export class R2StorageService implements StorageService {
  private readonly client: S3Client;
  private readonly bucketName: string;
  private readonly publicBaseUrl: string;

  constructor(private readonly config: ConfigService) {
    const accountId = this.config.get<string>('R2_ACCOUNT_ID', '');
    const endpoint =
      this.config.get<string>('R2_ENDPOINT', '') ||
      (accountId ? `https://${accountId}.r2.cloudflarestorage.com` : '');
    const accessKeyId = this.config.get<string>('R2_ACCESS_KEY_ID', '');
    const secretAccessKey = this.config.get<string>('R2_SECRET_ACCESS_KEY', '');

    this.bucketName = this.config.get<string>('R2_BUCKET', 'goscrap-uploads');
    this.publicBaseUrl = this.config
      .get<string>('R2_PUBLIC_URL', '')
      .replace(/\/+$/, '');

    this.client = new S3Client({
      region: 'auto',
      endpoint,
      credentials: {
        accessKeyId,
        secretAccessKey,
      },
    });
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

    const safeExt = path
      .extname(file.originalname || '')
      .replace(/[^a-zA-Z0-9.]/g, '')
      .slice(0, 12);
    const fileName = `${uuidv4()}${safeExt}`;
    const storageKey = `${bucket}/${fileName}`;

    await this.client.send(
      new PutObjectCommand({
        Bucket: this.bucketName,
        Key: storageKey,
        Body: file.buffer,
        ContentType: file.mimetype || 'application/octet-stream',
      }),
    );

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
    if (!normalized) return;
    await this.client
      .send(
        new DeleteObjectCommand({
          Bucket: this.bucketName,
          Key: normalized,
        }),
      )
      .catch(() => undefined);
  }

  getPublicUrl(storageKey: string): string {
    const normalized = storageKey.replace(/^\/+/, '');
    if (!this.publicBaseUrl) {
      return normalized;
    }
    return `${this.publicBaseUrl}/${normalized}`;
  }
}
