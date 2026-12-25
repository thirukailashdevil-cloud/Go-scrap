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
    this.chatService.registerUserBroadcaster((userId, event, payload) => {
      if (this.server) {
        this.server.to(`user:${userId}`).emit(event, payload);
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

      const activeUser = await this.prisma.user.findUnique({
        where: { id: payload.sub },
        select: { id: true, isActive: true },
      });
      if (!activeUser || !activeUser.isActive) {
        client.disconnect(true);
        return;
      }

      client.data.userId = payload.sub;
      await client.join(`user:${payload.sub}`);

      const memberships = await this.prisma.chatParticipant.findMany({
        where: { userId: payload.sub },
        select: { conversationId: true },
      });
      for (const m of memberships) {
        await client.join(`conv:${m.conversationId}`);
      }

      const now = new Date();
      const updatedUser = await this.prisma.user.update({
        where: { id: payload.sub },
        data: { isOnline: true, lastSeenAt: now },
        select: { showOnlineStatus: true, showLastSeen: true },
      });

      if (updatedUser.showOnlineStatus) {
        for (const m of memberships) {
          client.to(`conv:${m.conversationId}`).emit('presence_update', {
            userId: payload.sub,
            isOnline: true,
            lastSeenAt: updatedUser.showLastSeen ? now.toISOString() : null,
          });
        }
      }
    } catch (err) {
      this.logger.warn(`Socket auth failed: ${err}`);
      client.disconnect(true);
    }
  }

  async handleDisconnect(client: Socket) {
    const userId = client.data.userId as string | undefined;
    if (!userId) return;

    const remainingSockets = this.server
      ? await this.server.in(`user:${userId}`).fetchSockets()
      : [];
    if (remainingSockets.length > 0) {
      return;
    }

    const now = new Date();
    const updatedUser = await this.prisma.user
      .update({
        where: { id: userId },
        data: { isOnline: false, lastSeenAt: now },
        select: { showOnlineStatus: true, showLastSeen: true },
      })
      .catch(() => null);

    if (updatedUser?.showOnlineStatus) {
      const memberships = await this.prisma.chatParticipant
        .findMany({
          where: { userId },
          select: { conversationId: true },
        })
        .catch(() => []);
      for (const m of memberships) {
        this.server.to(`conv:${m.conversationId}`).emit('presence_update', {
          userId,
          isOnline: false,
          lastSeenAt: updatedUser.showLastSeen ? now.toISOString() : null,
        });
      }
    }
  }

  @SubscribeMessage('join_conversation')
  async joinConversation(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      await client.join(`conv:${data.conversationId}`);
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('send_message')
  async handleSendMessage(
    @ConnectedSocket() client: Socket,
    @MessageBody()
    data: {
      conversationId: string;
      body: string;
      clientMsgId?: string;
      replyToId?: string;
    },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.body) {
      return { ok: false };
    }
    try {
      const dto: SendMessageDto = {
        body: data.body,
        clientMsgId: data.clientMsgId,
        replyToId: data.replyToId,
      };
      const msg = await this.chatService.sendMessage(
        userId,
        data.conversationId,
        dto,
      );
      return { ok: true, message: msg };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Failed to send message' };
    }
  }

  @SubscribeMessage('typing')
  async handleTyping(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; isTyping?: boolean },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('typing_update', {
        conversationId: data.conversationId,
        userId,
        isTyping: data.isTyping !== false,
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('mark_delivered')
  async handleMarkDelivered(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    try {
      return await this.chatService.markConversationDelivered(
        userId,
        data.conversationId,
      );
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('mark_read')
  async handleMarkRead(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId) return { ok: false };
    try {
      return await this.chatService.markConversationRead(
        userId,
        data.conversationId,
      );
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  // --- Authenticated WebRTC Signalling ---

  @SubscribeMessage('call_invite')
  async handleCallInvite(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string; callType: 'VOICE' | 'VIDEO'; callerName?: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId) return { ok: false };
    try {
      await this.chatService.assertCanCallConversation(data.conversationId, userId);
      const user = await this.prisma.user.findUnique({
        where: { id: userId },
        select: { fullName: true, avatarUrl: true },
      });
      client.to(`conv:${data.conversationId}`).emit('call_invite', {
        conversationId: data.conversationId,
        callId: data.callId,
        callType: data.callType === 'VIDEO' ? 'VIDEO' : 'VOICE',
        callerId: userId,
        callerName: user?.fullName || data.callerName || 'GoScrap Member',
        callerAvatarUrl: user?.avatarUrl || '',
        timestamp: new Date().toISOString(),
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Call not allowed' };
    }
  }

  @SubscribeMessage('call_accept')
  async handleCallAccept(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_accept', {
        conversationId: data.conversationId,
        callId: data.callId,
        acceptedBy: userId,
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('call_reject')
  async handleCallReject(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string; reason?: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_reject', {
        conversationId: data.conversationId,
        callId: data.callId,
        rejectedBy: userId,
        reason: data.reason || 'declined',
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('call_end')
  async handleCallEnd(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string; durationSeconds?: number },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_end', {
        conversationId: data.conversationId,
        callId: data.callId,
        endedBy: userId,
        durationSeconds: Number(data.durationSeconds || 0),
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('call_offer')
  async handleCallOffer(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string; sdp: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId || !data?.sdp) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_offer', {
        conversationId: data.conversationId,
        callId: data.callId,
        senderId: userId,
        sdp: data.sdp,
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('call_answer')
  async handleCallAnswer(
    @ConnectedSocket() client: Socket,
    @MessageBody() data: { conversationId: string; callId: string; sdp: string },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId || !data?.sdp) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_answer', {
        conversationId: data.conversationId,
        callId: data.callId,
        senderId: userId,
        sdp: data.sdp,
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }

  @SubscribeMessage('call_ice_candidate')
  async handleCallIceCandidate(
    @ConnectedSocket() client: Socket,
    @MessageBody()
    data: {
      conversationId: string;
      callId: string;
      sdpMid?: string;
      sdpMLineIndex?: number;
      candidate: string;
    },
  ) {
    const userId = client.data.userId as string | undefined;
    if (!userId || !data?.conversationId || !data?.callId || !data?.candidate) return { ok: false };
    try {
      await this.chatService.ensureParticipant(data.conversationId, userId);
      client.to(`conv:${data.conversationId}`).emit('call_ice_candidate', {
        conversationId: data.conversationId,
        callId: data.callId,
        senderId: userId,
        sdpMid: data.sdpMid ?? null,
        sdpMLineIndex: Number(data.sdpMLineIndex ?? 0),
        candidate: data.candidate,
      });
      return { ok: true };
    } catch (err: any) {
      return { ok: false, error: err?.message || 'Forbidden' };
    }
  }
}
