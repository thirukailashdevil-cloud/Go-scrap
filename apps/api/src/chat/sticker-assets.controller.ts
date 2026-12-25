import { Controller, Get, NotFoundException, Param, Res } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';
import type { Response } from 'express';
import { STICKER_MAP } from './stickers-data';

@ApiTags('chat-stickers')
@Controller('chat/stickers/asset')
export class StickerAssetsController {
  @Get(':fileName')
  getStickerAsset(@Param('fileName') fileName: string, @Res() res: Response) {
    const code = (fileName || '').replace(/\.png$/i, '').trim();
    const def = STICKER_MAP.get(code);
    if (!def) {
      throw new NotFoundException('Sticker not found');
    }
    const buffer = Buffer.from(def.pngBase64, 'base64');
    res.setHeader('Content-Type', 'image/png');
    res.setHeader('Cache-Control', 'public, max-age=31536000, immutable');
    res.send(buffer);
  }
}
