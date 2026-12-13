import { Body, Controller, Get, Post, Query } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';
import { CreateAgentRequestDto } from './agent-registration.dto';
import { AgentRegistrationService } from './agent-registration.service';

@ApiTags('agent-registration')
@Controller('agent-registration')
export class AgentRegistrationController {
  constructor(
    private readonly agentRegistrationService: AgentRegistrationService,
  ) {}

  @Post('request')
  submit(@Body() dto: CreateAgentRequestDto) {
    return this.agentRegistrationService.submitRequest(dto);
  }

  @Get('status')
  status(@Query('email') email: string) {
    return this.agentRegistrationService.getStatusByEmail(email);
  }
}
