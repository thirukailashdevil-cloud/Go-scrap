import {
  Body,
  Controller,
  Delete,
  Get,
  Param,
  ParseUUIDPipe,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import { ReportUserDto, UpdateSelfProfileDto } from './users.dto';
import { UsersService } from './users.service';

@ApiTags('users')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard)
@Controller('users')
export class UsersController {
  constructor(private readonly usersService: UsersService) {}

  @Get('me')
  me(@CurrentUser() user: AuthUser) {
    return this.usersService.getMe(user.id);
  }

  @Patch('me')
  updateMe(
    @CurrentUser() user: AuthUser,
    @Body() dto: UpdateSelfProfileDto,
  ) {
    return this.usersService.updateMe(user.id, dto);
  }

  @Get('search')
  searchByGoScrapId(
    @CurrentUser() user: AuthUser,
    @Query('goScrapId') goScrapId: string,
  ) {
    return this.usersService.searchByGoScrapId(user.id, goScrapId);
  }

  @Get('blocked')
  listBlocked(@CurrentUser() user: AuthUser) {
    return this.usersService.listBlocked(user.id);
  }

  @Get(':id/public-profile')
  getPublicProfile(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.usersService.getPublicProfile(user.id, id);
  }

  @Post(':id/block')
  blockUser(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.usersService.blockUser(user.id, id);
  }

  @Delete(':id/block')
  unblockUser(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
  ) {
    return this.usersService.unblockUser(user.id, id);
  }

  @Post(':id/report')
  reportUser(
    @CurrentUser() user: AuthUser,
    @Param('id', ParseUUIDPipe) id: string,
    @Body() dto: ReportUserDto,
  ) {
    return this.usersService.reportUser(user.id, id, dto);
  }
}
