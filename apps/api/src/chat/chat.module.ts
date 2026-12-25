import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { ChatController } from './chat.controller';
import { ChatGateway } from './chat.gateway';
import { ChatService } from './chat.service';
import { LinkPreviewService } from './link-preview.service';
import { StickerAssetsController } from './sticker-assets.controller';

@Module({
  imports: [AuthModule],
  controllers: [ChatController, StickerAssetsController],
  providers: [ChatService, ChatGateway, LinkPreviewService],
  exports: [ChatService],
})
export class ChatModule {}
