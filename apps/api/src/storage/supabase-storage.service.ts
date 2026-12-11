import {
  Injectable,
  InternalServerErrorException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  prepareStoredObject,
  StorageBucket,
  StorageService,
  StoredFileResult,
} from './storage.interface';

@Injectable()
export class SupabaseStorageService implements StorageService {
  private readonly supabaseUrl: string;
  private readonly serviceRoleKey: string;
  private readonly bucketName: string;

  constructor(private readonly config: ConfigService) {
    this.supabaseUrl = this.config
      .get<string>('SUPABASE_URL', '')
      .trim()
      .replace(/\/+$/, '');
    this.serviceRoleKey = this.config
      .get<string>('SUPABASE_SERVICE_ROLE_KEY', '')
      .trim();
    this.bucketName = this.config
      .get<string>('SUPABASE_STORAGE_BUCKET', 'goscrap-uploads')
      .trim();
  }

  async saveFile(
    bucket: StorageBucket,
    file: Express.Multer.File,
  ): Promise<StoredFileResult> {
    if (!this.supabaseUrl || !this.serviceRoleKey) {
      throw new InternalServerErrorException(
        'Supabase Storage is not configured (missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY)',
      );
    }

    const prepared = prepareStoredObject(bucket, file);
    const encodedPath = prepared.storageKey
      .split('/')
      .map((part) => encodeURIComponent(part))
      .join('/');
    const uploadUrl = `${this.supabaseUrl}/storage/v1/object/${encodeURIComponent(this.bucketName)}/${encodedPath}`;

    const response = await fetch(uploadUrl, {
      method: 'POST',
      headers: {
        apikey: this.serviceRoleKey,
        Authorization: `Bearer ${this.serviceRoleKey}`,
        'Content-Type': prepared.mimeType,
        'x-upsert': 'true',
      },
      body: new Uint8Array(file.buffer),
    });

    if (!response.ok) {
      const errorText = await response.text().catch(() => '');
      throw new InternalServerErrorException(
        `Supabase storage upload failed (${response.status}): ${errorText || response.statusText}`,
      );
    }

    return {
      storageKey: prepared.storageKey,
      url: this.getPublicUrl(prepared.storageKey),
      fileName: prepared.originalName,
      mimeType: prepared.mimeType,
      sizeBytes: prepared.sizeBytes,
    };
  }

  async deleteFile(storageKey: string): Promise<void> {
    if (!this.supabaseUrl || !this.serviceRoleKey) {
      return;
    }
    const normalized = storageKey.replace(/^\/+/, '');
    if (!normalized) {
      return;
    }
    const encodedPath = normalized
      .split('/')
      .map((part) => encodeURIComponent(part))
      .join('/');
    const deleteUrl = `${this.supabaseUrl}/storage/v1/object/${encodeURIComponent(this.bucketName)}/${encodedPath}`;

    await fetch(deleteUrl, {
      method: 'DELETE',
      headers: {
        apikey: this.serviceRoleKey,
        Authorization: `Bearer ${this.serviceRoleKey}`,
      },
    }).catch(() => undefined);
  }

  getPublicUrl(storageKey: string): string {
    const normalized = storageKey.replace(/^\/+/, '');
    if (!this.supabaseUrl) {
      return normalized;
    }
    const encodedPath = normalized
      .split('/')
      .map((part) => encodeURIComponent(part))
      .join('/');
    return `${this.supabaseUrl}/storage/v1/object/public/${encodeURIComponent(this.bucketName)}/${encodedPath}`;
  }
}
