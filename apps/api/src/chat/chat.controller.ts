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
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth, ApiConsumes, ApiTags } from '@nestjs/swagger';
import { AuthService } from '../auth/auth.service';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import {
  CreateConversationDto,
  CreateDirectConversationDto,
  MuteConversationDto,
  RegisterDeviceTokenDto,
  SendMessageDto,
  UnregisterDeviceTokenDto,
} from './chat.dto';
import { ChatService } from './chat.service';

@ApiTags('chat')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard)
@Controller('chat')
export class ChatController {
  constructor(
    private readonly chatService: ChatService,
    private readonly authService: AuthService,
  ) {}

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
