import { ValidationPipe } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { NestFactory } from '@nestjs/core';
import { NestExpressApplication } from '@nestjs/platform-express';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import * as path from 'path';
import { AppModule } from './app.module';

async function bootstrap() {
  const app = await NestFactory.create<NestExpressApplication>(AppModule);
  const config = app.get(ConfigService);

  const uploadDir = path.resolve(
    process.cwd(),
    config.get<string>('UPLOAD_DIR', './uploads'),
  );
  app.useStaticAssets(uploadDir, { prefix: '/uploads/' });

  const apiPrefix = config.get<string>('API_PREFIX', 'api/v1');
  app.setGlobalPrefix(apiPrefix);
  app.enableCors({ origin: true, credentials: true });

  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      transform: true,
      forbidNonWhitelisted: true,
    }),
  );

  if (
    config.get<string>('NODE_ENV') !== 'production' ||
    config.get<string>('SWAGGER_ENABLED') === 'true'
  ) {
    const swaggerConfig = new DocumentBuilder()
      .setTitle('GoScrap API')
      .setDescription('GoScrap Local Development Stack — REST + Socket.IO Backend')
      .setVersion('1.0.0')
      .addBearerAuth()
      .build();
    const document = SwaggerModule.createDocument(app, swaggerConfig);
    SwaggerModule.setup('api/docs', app, document);
  }

  const host = config.get<string>('HOST', '0.0.0.0');
  const port = Number(config.get<string>('PORT', '3000'));
  await app.listen(port, host);
}

bootstrap();
