import { Logger, OnModuleInit } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import {
  ConnectedSocket,
  MessageBody,
  OnGatewayConnection,
  OnGatewayDisconnect,
  SubscribeMessage,
  WebSocketGateway,
  WebSocketServer,
} from '@nestjs/websockets';
import { Server, Socket } from 'socket.io';
import { PrismaService } from '../prisma/prisma.service';
import { SendMessageDto } from './chat.dto';
import { ChatService } from './chat.service';

@WebSocketGateway({
  cors: { origin: true, credentials: true },
})
export class ChatGateway
  implements OnGatewayConnection, OnGatewayDisconnect, OnModuleInit
{
  @WebSocketServer()
  server: Server;

  private readonly logger = new Logger(ChatGateway.name);

  constructor(
    private readonly jwtService: JwtService,
    private readonly config: ConfigService,
    private readonly prisma: PrismaService,
    private readonly chatService: ChatService,
  ) {}

  onModuleInit() {
    this.chatService.registerBroadcaster((conversationId, event, payload) => {
      if (this.server) {
        this.server.to(`conv:${conversationId}`).emit(event, payload);
      }
    });
  }

  async handleConnection(client: Socket) {
    try {
      const rawAuth =
        (client.handshake.auth?.token as string | undefined) ||
        (client.handshake.headers?.authorization as string | undefined) ||
        '';
      const token = rawAuth.replace(/^Bearer\s+/i, '').trim();
      if (!token) {
        client.disconnect(true);
        return;
      }

      const payload = await this.jwtService.verifyAsync<{
        sub: string;
        email: string;
        role: string;
      }>(token, {
        secret: this.config.get<string>('JWT_ACCESS_SECRET', 'dev-access-secret'),
      });

      client.data.userId = payload.sub;
      await client.join(`user:${payload.sub}`);

      const memberships = await this.prisma.chatParticipant.findMany({
        where: { userId: payload.sub },
        select: { conversationId: true },
      });
      for (const m of memberships) {
        await client.join(`conv:${m.conversationId}`);
      }

      await this.prisma.user.update({
        where: { id: payload.sub },
        data: { isOnline: true, lastSeenAt: new Date() },
      });
    } catch (err) {
      this.logger.warn(`Socket auth failed: ${err}`);
      client.disconnect(true);
    }
  }

  async handleDisconnect(client: Socket) {
    const userId = client.data.userId as string | undefined;
    if (userId) {
      await this.prisma.user
        .update({
          where: { id: userId },
          data: { isOnline: false, lastSeenAt: new Date() },
        })
        .catch(() => undefined);
    }
  }

  @SubscribeMessage('join_conversation')
  async joinConversation(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    await this.chatService.ensureParticipant(data.conversationId, userId);
    await client.join(`conv:${data.conversationId}`);
    return { ok: true };
  }

  @SubscribeMessage('send_message')
  async handleSendMessage(
    @ConnectedSocket() client: Socket,
    @MessageBody()
    data: { conversationId: string; body: string; clientMsgId?: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.body) {
      return { ok: false };
    }
    const dto: SendMessageDto = {
      body: data.body,
      clientMsgId: data.clientMsgId,
    };
    const msg = await this.chatService.sendMessage(
      userId,
      data.conversationId,
      dto,
    );
    return { ok: true, message: msg };
  }

  @SubscribeMessage('mark_read')
  async handleMarkRead(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    return this.chatService.markConversationRead(userId, data.conversationId);
  }
}
