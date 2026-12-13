import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { ChatModule } from '../chat/chat.module';
import { AgentRegistrationController } from './agent-registration.controller';
import { AgentRegistrationService } from './agent-registration.service';

@Module({
  imports: [AuthModule, ChatModule],
  controllers: [AgentRegistrationController],
  providers: [AgentRegistrationService],
  exports: [AgentRegistrationService],
})
export class AgentRegistrationModule {}
