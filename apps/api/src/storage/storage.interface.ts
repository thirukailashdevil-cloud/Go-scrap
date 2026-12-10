export type StorageBucket =
  | 'profiles'
  | 'pickup-images'
  | 'waste-images'
  | 'chat-attachments';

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
