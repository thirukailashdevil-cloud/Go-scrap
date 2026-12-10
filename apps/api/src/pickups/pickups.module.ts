import { Module } from '@nestjs/common';
import { CatalogModule } from '../catalog/catalog.module';
import { ChatModule } from '../chat/chat.module';
import { PickupsController } from './pickups.controller';
import { PickupsService } from './pickups.service';

@Module({
  imports: [CatalogModule, ChatModule],
  controllers: [PickupsController],
  providers: [PickupsService],
  exports: [PickupsService],
})
export class PickupsModule {}
