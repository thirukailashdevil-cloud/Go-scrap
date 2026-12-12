import {
  Body,
  Controller,
  Get,
  Param,
  Patch,
  Post,
  Query,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth, ApiConsumes, ApiTags } from '@nestjs/swagger';
import { PickupImageCategory, PickupStatus, UserRole } from '@prisma/client';
import { AuthUser, CurrentUser } from '../common/decorators/current-user.decorator';
import { Roles } from '../common/decorators/roles.decorator';
import { JwtAuthGuard } from '../common/guards/jwt-auth.guard';
import { RolesGuard } from '../common/guards/roles.guard';
import {
  AssignPickupDto,
  CancelPickupDto,
  CreateComplaintDto,
  CreatePickupDto,
  CreateReviewDto,
  ResolveComplaintDto,
  VerifyPickupDto,
} from './pickups.dto';
import { PickupsService } from './pickups.service';

@ApiTags('pickups')
@ApiBearerAuth()
@UseGuards(JwtAuthGuard, RolesGuard)
@Controller()
export class PickupsController {
  constructor(private readonly pickupsService: PickupsService) {}

  @Roles(UserRole.CUSTOMER)
  @Post('pickups')
  create(@CurrentUser() user: AuthUser, @Body() dto: CreatePickupDto) {
    return this.pickupsService.createPickup(user.id, dto);
  }

  @Roles(UserRole.CUSTOMER)
  @Get('pickups/my')
  myPickups(@CurrentUser() user: AuthUser) {
    return this.pickupsService.listMyPickups(user.id);
  }

  @Roles(UserRole.PICKUP_AGENT)
  @Get('pickups/assigned')
  assignedPickups(
    @CurrentUser() user: AuthUser,
    @Query('status') status?: PickupStatus,
  ) {
    return this.pickupsService.listAssignedPickups(user.id, status);
  }

  @Roles(UserRole.ADMIN)
  @Get('pickups')
  allPickups(@Query('status') status?: PickupStatus) {
    return this.pickupsService.listAllPickups(status);
  }

  @Get('pickups/:id')
  detail(@CurrentUser() user: AuthUser, @Param('id') id: string) {
    return this.pickupsService.getPickupDetail(user.id, user.role, id);
  }

  @Patch('pickups/:id/cancel')
  cancel(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: CancelPickupDto,
  ) {
    return this.pickupsService.cancelPickup(user.id, user.role, id, dto.reason);
  }

  @Roles(UserRole.ADMIN)
  @Patch('pickups/:id/assign')
  assign(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: AssignPickupDto,
  ) {
    return this.pickupsService.assignAgent(user.id, id, dto);
  }

  @Roles(UserRole.PICKUP_AGENT)
  @Patch('pickups/:id/accept')
  accept(@CurrentUser() user: AuthUser, @Param('id') id: string) {
    return this.pickupsService.agentAccept(user.id, id);
  }

  @Roles(UserRole.PICKUP_AGENT)
  @Patch('pickups/:id/start')
  start(@CurrentUser() user: AuthUser, @Param('id') id: string) {
    return this.pickupsService.agentStart(user.id, id);
  }

  @Roles(UserRole.PICKUP_AGENT)
  @Patch('pickups/:id/verify')
  verify(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: VerifyPickupDto,
  ) {
    return this.pickupsService.agentVerify(user.id, id, dto);
  }

  @Roles(UserRole.PICKUP_AGENT)
  @Patch('pickups/:id/complete')
  complete(@CurrentUser() user: AuthUser, @Param('id') id: string) {
    return this.pickupsService.agentComplete(user.id, id);
  }

  @ApiConsumes('multipart/form-data')
  @UseInterceptors(
    FileInterceptor('file', { limits: { fileSize: 10 * 1024 * 1024 } }),
  )
  @Post('pickups/:id/images')
  uploadImage(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @UploadedFile() file: Express.Multer.File,
    @Query('category') category?: PickupImageCategory,
    @Query('caption') caption?: string,
  ) {
    return this.pickupsService.uploadPickupImage(
      user.id,
      user.role,
      id,
      file,
      category,
      caption,
    );
  }

  @Roles(UserRole.CUSTOMER)
  @Post('pickups/:id/review')
  submitReview(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: CreateReviewDto,
  ) {
    return this.pickupsService.submitReview(user.id, id, dto);
  }

  @Post('complaints')
  createComplaint(
    @CurrentUser() user: AuthUser,
    @Body() dto: CreateComplaintDto,
  ) {
    return this.pickupsService.createComplaint(user.id, user.role, dto);
  }

  @Get('complaints/my')
  myComplaints(@CurrentUser() user: AuthUser) {
    return this.pickupsService.listMyComplaints(user.id);
  }

  @Roles(UserRole.ADMIN)
  @Get('complaints')
  allComplaints() {
    return this.pickupsService.listAllComplaints();
  }

  @Roles(UserRole.ADMIN)
  @Patch('complaints/:id/resolve')
  resolveComplaint(
    @CurrentUser() user: AuthUser,
    @Param('id') id: string,
    @Body() dto: ResolveComplaintDto,
  ) {
    return this.pickupsService.resolveComplaint(user.id, id, dto);
  }
}
