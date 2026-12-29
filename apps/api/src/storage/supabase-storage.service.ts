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

  private get privateBucketName(): string {
    return this.config
      .get<string>('SUPABASE_PRIVATE_BUCKET', 'goscrap-private-docs')
      .trim();
  }

  private async ensurePrivateBucket(): Promise<void> {
    if (!this.supabaseUrl || !this.serviceRoleKey) return;
    const bucket = this.privateBucketName;
    const check = await fetch(
      `${this.supabaseUrl}/storage/v1/bucket/${encodeURIComponent(bucket)}`,
      {
        headers: {
          apikey: this.serviceRoleKey,
          Authorization: `Bearer ${this.serviceRoleKey}`,
        },
      },
    ).catch(() => null);
    if (check?.ok) return;
    await fetch(`${this.supabaseUrl}/storage/v1/bucket`, {
      method: 'POST',
      headers: {
        apikey: this.serviceRoleKey,
        Authorization: `Bearer ${this.serviceRoleKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ id: bucket, name: bucket, public: false }),
    }).catch(() => undefined);
  }

  async savePrivateFile(
    folder: string,
    file: Express.Multer.File,
  ): Promise<{ storageKey: string; mimeType: string; sizeBytes: number }> {
    if (!this.supabaseUrl || !this.serviceRoleKey) {
      throw new InternalServerErrorException(
        'Supabase Storage is not configured for private documents.',
      );
    }
    await this.ensurePrivateBucket();
    const safeMime = (file.mimetype || 'application/octet-stream').split(';')[0].trim().toLowerCase();
    const ext = (file.originalname || '').match(/\.[a-zA-Z0-9]{1,8}$/)?.[0] || '';
    const key = `${folder.replace(/^\/+|\/+$/g, '')}/${Date.now()}-${Math.random().toString(36).slice(2, 10)}${ext}`;
    const encodedPath = key.split('/').map((p) => encodeURIComponent(p)).join('/');
    const uploadUrl = `${this.supabaseUrl}/storage/v1/object/${encodeURIComponent(this.privateBucketName)}/${encodedPath}`;
    const resp = await fetch(uploadUrl, {
      method: 'POST',
      headers: {
        apikey: this.serviceRoleKey,
        Authorization: `Bearer ${this.serviceRoleKey}`,
        'Content-Type': safeMime,
        'x-upsert': 'false',
      },
      body: new Uint8Array(file.buffer),
    });
    if (!resp.ok) {
      const text = await resp.text().catch(() => '');
      throw new InternalServerErrorException(`Private document upload failed (${resp.status}): ${text}`);
    }
    return { storageKey: key, mimeType: safeMime, sizeBytes: file.size ?? file.buffer.length };
  }

  async createSignedUrl(storageKey: string, expiresInSeconds = 300): Promise<string | null> {
    if (!this.supabaseUrl || !this.serviceRoleKey || !storageKey?.trim()) {
      return null;
    }
    const clean = storageKey.replace(/^\/+/, '');
    const encodedPath = clean.split('/').map((p) => encodeURIComponent(p)).join('/');
    const signUrl = `${this.supabaseUrl}/storage/v1/object/sign/${encodeURIComponent(this.privateBucketName)}/${encodedPath}`;
    const resp = await fetch(signUrl, {
      method: 'POST',
      headers: {
        apikey: this.serviceRoleKey,
        Authorization: `Bearer ${this.serviceRoleKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ expiresIn: expiresInSeconds }),
    }).catch(() => null);
    if (!resp?.ok) return null;
    const json = (await resp.json().catch(() => null)) as { signedURL?: string; signedUrl?: string } | null;
    const rel = json?.signedURL || json?.signedUrl;
    if (!rel) return null;
    return rel.startsWith('http') ? rel : `${this.supabaseUrl}/storage/v1${rel}`;
  }
}
