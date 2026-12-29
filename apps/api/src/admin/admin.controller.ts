import {
  Body,
  Controller,
  Get,
  Param,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { AgentRequestStatus, UserRole } from '@prisma/client';
import {
  RejectAgentRequestDto,
  RequestCorrectionDto,
} from '../agent-registration/agent-registration.dto';
import { AgentRegistrationService } from '../agent-registration/agent-registration.service';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { Roles } from '../common/decorators/roles.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import { RolesGuard } from '../common/guards/roles.guard';
import { NotificationsService } from '../notifications/notifications.service';
import { CreateStaffUserDto, UpdateUserStatusDto } from './admin.dto';
import { AdminService } from './admin.service';

@ApiTags('admin')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard, RolesGuard)
@Roles(UserRole.ADMIN)
@Controller('admin')
export class AdminController {
  constructor(
    private readonly adminService: AdminService,
    private readonly agentRegistrationService: AgentRegistrationService,
    private readonly notificationsService: NotificationsService,
  ) {}

  @Get('dashboard')
  dashboard() {
    return this.adminService.getDashboard();
  }

  @Get('users')
  listUsers(@Query('role') role?: UserRole, @Query('q') q?: string) {
    return this.adminService.listUsers(role, q);
  }

  @Get('agents/summary')
  agentsSummary() {
    return this.adminService.getAgentsSummary();
  }

  @Post('users')
  createStaffUser(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreateStaffUserDto,
  ) {
    return this.adminService.createStaffUser(user.id, dto);
  }

  @Patch('users/:id/status')
  updateUserStatus(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: UpdateUserStatusDto,
  ) {
    return this.adminService.updateUserStatus(user.id, id, dto.isActive);
  }

  @Get('audit-logs')
  auditLogs(@Query('limit') limit?: string) {
    return this.adminService.listAuditLogs(limit ? Number(limit) : 100);
  }

  @Get('agent-requests')
  listAgentRequests(@Query('status') status?: AgentRequestStatus) {
    return this.agentRegistrationService.listRequests(status);
  }

  @Get('agent-requests/:id')
  getAgentRequest(@Param('id') id: string) {
    return this.agentRegistrationService.getRequestById(id);
  }

  @Get('agent-requests/:id/documents')
  getAgentRequestDocuments(@Param('id') id: string) {
    return this.agentRegistrationService.getSignedDocumentUrls(id);
  }

  @Post('agent-requests/:id/approve')
  approveAgentRequest(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
  ) {
    return this.agentRegistrationService.approveRequest(user.id, id);
  }

  @Post('agent-requests/:id/reject')
  rejectAgentRequest(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: RejectAgentRequestDto,
  ) {
    return this.agentRegistrationService.rejectRequest(
      user.id,
      id,
      dto.rejectionReason,
    );
  }

  @Post('agent-requests/:id/request-correction')
  requestAgentCorrection(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: RequestCorrectionDto,
  ) {
    return this.agentRegistrationService.requestCorrection(
      user.id,
      id,
      dto.correctionNotes,
    );
  }

  @Get('notifications')
  listAdminNotifications(@CurrentUser() user: AuthUser) {
    return this.notificationsService.listForUser(user.id);
  }
}
