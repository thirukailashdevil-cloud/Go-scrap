import { Global, Module } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { LocalStorageService } from './local-storage.service';
import { R2StorageService } from './r2-storage.service';
import { STORAGE_SERVICE } from './storage.interface';

@Global()
@Module({
  providers: [
    LocalStorageService,
    R2StorageService,
    {
      provide: STORAGE_SERVICE,
      inject: [ConfigService, LocalStorageService, R2StorageService],
      useFactory: (
        config: ConfigService,
        local: LocalStorageService,
        r2: R2StorageService,
      ) => {
        const driver = config.get<string>('STORAGE_DRIVER', 'local').toLowerCase();
        return driver === 'r2' ? r2 : local;
      },
    },
  ],
  exports: [STORAGE_SERVICE],
})
export class StorageModule {}
