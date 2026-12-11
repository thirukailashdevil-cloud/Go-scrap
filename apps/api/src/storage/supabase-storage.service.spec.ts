import { ConfigService } from '@nestjs/config';
import { InternalServerErrorException } from '@nestjs/common';
import { SupabaseStorageService } from './supabase-storage.service';

describe('SupabaseStorageService', () => {
  it('throws clear error when SUPABASE_URL or key is missing on saveFile', async () => {
    const config = {
      get: jest.fn((_key: string, defaultValue = '') => defaultValue),
    } as unknown as ConfigService;

    const service = new SupabaseStorageService(config);
    await expect(
      service.saveFile('pickup-images', {
        originalname: 'scrap.jpg',
        mimetype: 'image/jpeg',
        buffer: Buffer.from('test'),
        size: 4,
      } as Express.Multer.File),
    ).rejects.toThrow(InternalServerErrorException);
  });

  it('builds Supabase public object URLs consistently', () => {
    const values: Record<string, string> = {
      SUPABASE_URL: 'https://demo-proj.supabase.co/',
      SUPABASE_SERVICE_ROLE_KEY: 'service-role-secret',
      SUPABASE_STORAGE_BUCKET: 'goscrap-uploads',
    };
    const config = {
      get: jest.fn((key: string, defaultValue = '') => values[key] ?? defaultValue),
    } as unknown as ConfigService;

    const service = new SupabaseStorageService(config);
    expect(service.getPublicUrl('/pickup-images/item 1.jpg')).toBe(
      'https://demo-proj.supabase.co/storage/v1/object/public/goscrap-uploads/pickup-images/item%201.jpg',
    );
  });
});
