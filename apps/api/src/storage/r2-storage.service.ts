import {
  DeleteObjectCommand,
  PutObjectCommand,
  S3Client,
} from '@aws-sdk/client-s3';
import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  prepareStoredObject,
  StorageBucket,
  StorageService,
  StoredFileResult,
} from './storage.interface';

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
    const prepared = prepareStoredObject(bucket, file);
    const storageKey = prepared.storageKey;

    await this.client.send(
      new PutObjectCommand({
        Bucket: this.bucketName,
        Key: storageKey,
        Body: file.buffer,
        ContentType: prepared.mimeType,
      }),
    );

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
