import { Module } from '@nestjs/common';
import { AgentRegistrationModule } from '../agent-registration/agent-registration.module';
import { AdminController } from './admin.controller';
import { AdminService } from './admin.service';

@Module({
  imports: [AgentRegistrationModule],
  controllers: [AdminController],
  providers: [AdminService],
})
export class AdminModule {}
