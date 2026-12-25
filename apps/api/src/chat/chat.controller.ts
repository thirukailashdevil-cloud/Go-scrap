import {
  Body,
  Controller,
  Delete,
  Get,
  Headers,
  Param,
  ParseUUIDPipe,
  Patch,
  Post,
  Query,
  Req,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import type { Request } from 'express';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth, ApiConsumes, ApiTags } from '@nestjs/swagger';
import { AuthService } from '../auth/auth.service';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import {
  ArchiveConversationDto,
  CreateConversationDto,
  CreateCustomFilterDto,
  CreateDirectConversationDto,
  EditMessageDto,
  FavouriteConversationDto,
  ForwardMessageDto,
  MuteConversationDto,
  PinConversationDto,
  RegisterDeviceTokenDto,
  SendMessageDto,
  ToggleReactionDto,
  UnregisterDeviceTokenDto,
  UpdateConversationPreferencesDto,
} from './chat.dto';
import { ChatService } from './chat.service';
import { LinkPreviewService } from './link-preview.service';

@ApiTags('chat')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard)
@Controller('chat')
export class ChatController {
  constructor(
    private readonly chatService: ChatService,
    private readonly authService: AuthService,
    private readonly linkPreviewService: LinkPreviewService,
  ) {}

  @Get('calls/ice-config')
  getIceConfig() {
    return this.chatService.getCallIceConfig();
  }

  @Get('link-preview')
  getLinkPreview(@Query('url') url: string) {
    return this.linkPreviewService.fetchPreview(url);
  }

  @Get('stickers/packs')
  listStickerPacks(@Req() req: Request) {
    const proto = (req.headers['x-forwarded-proto'] as string) || req.protocol || 'https';
    const host = (req.headers['x-forwarded-host'] as string) || req.get('host') || 'go-scrap.onrender.com';
    const baseUrl = `${proto.split(',')[0].trim()}://${host.split(',')[0].trim()}`;
    return this.chatService.listStickerPacks(baseUrl);
  }

  @Get('conversations')
  listConversations(@CurrentUser() user: AuthUser) {
    return this.chatService.listConversations(user.id);
  }

  @Get('unread-summary')
  getUnreadSummary(@CurrentUser() user: AuthUser) {
    return this.chatService.getUnreadSummary(user.id);
  }

  @Post('conversations')
  createOrGetConversation(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreateConversationDto,
  ) {
    return this.chatService.createOrGetConversation(user.id, dto);
  }

  @Post('conversations/direct')
  createOrGetDirectConversation(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreateDirectConversationDto,
  ) {
    return this.chatService.createOrGetDirectConversation(user.id, dto);
  }

  @Get('conversations/:id')
  getConversation(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.chatService.getConversation(user.id, id);
  }

  @Get('conversations/:id/messages')
  getMessages(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Query('limit') limit?: string,
    @Query('before') before?: string,
  ) {
    return this.chatService.getMessages(
      user.id,
      id,
      limit ? Number(limit) : 50,
      before,
    );
  }

  @ApiConsumes('multipart/form-data')
  @UseInterceptors(
    FileInterceptor('file', { limits: { fileSize: 10 * 1024 * 1024 } }),
  )
  @Post('conversations/:id/messages')
  sendMessage(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: SendMessageDto,
    @UploadedFile() file?: Express.Multer.File,
  ) {
    return this.chatService.sendMessage(user.id, id, dto, file);
  }

  @Post('conversations/:id/delivered')
  markDelivered(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.chatService.markConversationDelivered(user.id, id);
  }

  @Post('conversations/:id/read')
  markRead(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.chatService.markConversationRead(user.id, id);
  }

  @Patch('conversations/:id/mute')
  updateMute(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: MuteConversationDto,
  ) {
    return this.chatService.updateConversationMute(user.id, id, dto);
  }

  @Post('conversations/:id/dismiss')
  markDismissed(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.chatService.recordNotificationDismissed(user.id, id);
  }

  @Patch('conversations/:id/pin')
  updatePin(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: PinConversationDto,
  ) {
    return this.chatService.updateConversationPin(user.id, id, dto.isPinned);
  }

  @Patch('conversations/:id/archive')
  updateArchive(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: ArchiveConversationDto,
  ) {
    return this.chatService.updateConversationArchive(user.id, id, dto.isArchived);
  }

  @Patch('conversations/:id/favourite')
  updateFavourite(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: FavouriteConversationDto,
  ) {
    return this.chatService.updateConversationFavourite(user.id, id, dto.isFavourite);
  }

  @Patch('conversations/:id/preferences')
  updatePreferences(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: UpdateConversationPreferencesDto,
  ) {
    return this.chatService.updateConversationPreferences(user.id, id, dto);
  }

  @Get('conversations/:id/media')
  getMedia(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Req() req: Request,
    @Query('category') category?: string,
    @Query('q') q?: string,
  ) {
    const proto = (req.headers['x-forwarded-proto'] as string) || req.protocol || 'https';
    const host = (req.headers['x-forwarded-host'] as string) || req.get('host') || 'go-scrap.onrender.com';
    const baseUrl = `${proto.split(',')[0].trim()}://${host.split(',')[0].trim()}`;
    return this.chatService.getConversationMedia(user.id, id, category, q, baseUrl);
  }

  @Get('conversations/:id/storage')
  getStorage(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.chatService.getConversationStorage(user.id, id);
  }

  @Get('filters')
  listFilters(@CurrentUser() user: AuthUser) {
    return this.chatService.listCustomFilters(user.id);
  }

  @Post('filters')
  createFilter(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreateCustomFilterDto,
  ) {
    return this.chatService.createCustomFilter(user.id, dto.name, dto.conversationIds ?? []);
  }

  @Delete('filters/:filterId')
  deleteFilter(
    @CurrentUser() user: AuthUser,
    @Param('filterId', ParseUUIDPipe) filterId: string,
  ) {
    return this.chatService.deleteCustomFilter(user.id, filterId);
  }

  @Get('conversations/:id/messages/search')
  searchMessages(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Query('q') q: string,
  ) {
    return this.chatService.searchConversationMessages(user.id, id, q);
  }

  @Get('messages/starred')
  listStarred(@CurrentUser() user: AuthUser) {
    return this.chatService.listStarredMessages(user.id);
  }

  @Patch('messages/:messageId')
  editMessage(
    @CurrentUser() user: AuthUser,
    @Param('messageId', ParseUUIDPipe) messageId: string,
    @Body() dto: EditMessageDto,
  ) {
    return this.chatService.editMessage(user.id, messageId, dto.body);
  }

  @Delete('messages/:messageId')
  deleteMessage(
    @CurrentUser() user: AuthUser,
    @Param('messageId', ParseUUIDPipe) messageId: string,
  ) {
    return this.chatService.deleteMessage(user.id, messageId);
  }

  @Post('messages/:messageId/reactions')
  toggleReaction(
    @CurrentUser() user: AuthUser,
    @Param('messageId', ParseUUIDPipe) messageId: string,
    @Body() dto: ToggleReactionDto,
  ) {
    return this.chatService.toggleReaction(user.id, messageId, dto.emoji);
  }

  @Post('messages/:messageId/star')
  toggleStar(
    @CurrentUser() user: AuthUser,
    @Param('messageId', ParseUUIDPipe) messageId: string,
  ) {
    return this.chatService.toggleStar(user.id, messageId);
  }

  @Post('messages/:messageId/forward')
  forwardMessage(
    @CurrentUser() user: AuthUser,
    @Param('messageId', ParseUUIDPipe) messageId: string,
    @Body() dto: ForwardMessageDto,
  ) {
    return this.chatService.forwardMessage(
      user.id,
      messageId,
      dto.targetConversationId,
    );
  }

  @Post('device-tokens')
  registerDeviceToken(
    @CurrentUser() user: AuthUser,
    @Body() dto: RegisterDeviceTokenDto,
  ) {
    return this.authService.updateFcmToken(user.id, dto);
  }

  @Delete('device-tokens/current')
  unregisterCurrentDeviceToken(
    @CurrentUser() user: AuthUser,
    @Query('deviceId') queryDeviceId?: string,
    @Query('fcmToken') queryFcmToken?: string,
    @Headers('x-device-id') headerDeviceId?: string,
    @Body() body?: UnregisterDeviceTokenDto,
  ) {
    return this.authService.deactivateDevice(
      user.id,
      body?.deviceId ?? queryDeviceId ?? headerDeviceId,
      body?.fcmToken ?? queryFcmToken,
    );
  }
}
