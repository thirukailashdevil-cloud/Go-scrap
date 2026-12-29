import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Post,
  Query,
  UploadedFile,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiConsumes, ApiTags } from '@nestjs/swagger';
import { CreateAgentRequestDto } from './agent-registration.dto';
import { AgentRegistrationService } from './agent-registration.service';

@ApiTags('agent-registration')
@Controller('agent-registration')
export class AgentRegistrationController {
  constructor(
    private readonly agentRegistrationService: AgentRegistrationService,
  ) {}

  @ApiConsumes('multipart/form-data')
  @UseInterceptors(
    FileInterceptor('file', { limits: { fileSize: 10 * 1024 * 1024 } }),
  )
  @Post('documents')
  uploadDocument(
    @UploadedFile() file?: Express.Multer.File,
    @Query('docType') docType?: string,
  ) {
    if (!file) {
      throw new BadRequestException('Select a document file to upload.');
    }
    return this.agentRegistrationService.uploadPrivateDocument(file, docType || 'other');
  }

  @Post('request')
  submit(@Body() dto: CreateAgentRequestDto) {
    return this.agentRegistrationService.submitRequest(dto);
  }

  @Get('status')
  status(@Query('email') email: string) {
    return this.agentRegistrationService.getStatusByEmail(email);
  }
}
