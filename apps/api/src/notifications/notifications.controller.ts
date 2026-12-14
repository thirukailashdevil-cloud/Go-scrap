import {
  Body,
  Controller,
  Delete,
  Get,
  Headers,
  Param,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import {
  RegisterNotificationDeviceDto,
  UnregisterNotificationDeviceDto,
} from './notifications.dto';
import { NotificationsService } from './notifications.service';

@ApiTags('notifications')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard)
@Controller('notifications')
export class NotificationsController {
  constructor(private readonly notificationsService: NotificationsService) {}

  @Get()
  list(@CurrentUser() user: AuthUser) {
    return this.notificationsService.listForUser(user.id);
  }

  @Patch('read-all')
  markAllRead(@CurrentUser() user: AuthUser) {
    return this.notificationsService.markAllRead(user.id);
  }

  @Patch(':id/read')
  markRead(@CurrentUser() user: AuthUser, @Param('id') id: string) {
    return this.notificationsService.markRead(user.id, id);
  }

  @Post('devices/register')
  registerDevice(
    @CurrentUser() user: AuthUser,
    @Body() dto: RegisterNotificationDeviceDto,
  ) {
    return this.notificationsService.registerDevice(user.id, dto);
  }

  @Delete('devices/current')
  unregisterCurrentDevice(
    @CurrentUser() user: AuthUser,
    @Query('deviceId') queryDeviceId?: string,
    @Query('fcmToken') queryFcmToken?: string,
    @Headers('x-device-id') headerDeviceId?: string,
    @Body() body?: UnregisterNotificationDeviceDto,
  ) {
    return this.notificationsService.deactivateDevice(
      user.id,
      body?.deviceId ?? queryDeviceId ?? headerDeviceId,
      body?.fcmToken ?? queryFcmToken,
    );
  }
}
