# GoScrap Chat — WebRTC STUN/TURN & Signalling Setup

GoScrap Chat uses **Socket.IO authenticated signalling** (`apps/api/src/chat/chat.gateway.ts`) and **WebRTC** (`io.getstream:stream-webrtc-android:1.3.10`) for one-to-one voice and video calls strictly inside the Chat module.

## Signalling Events (JWT-Authenticated + Participant-Validated)
Every Socket.IO event verifies the JWT token on connection and checks `ensureParticipant(conversationId, userId)` (and block status on `call_invite`):
- `call_invite` (`conversationId`, `callId`, `callType: 'VOICE' | 'VIDEO'`)
- `call_accept` (`conversationId`, `callId`)
- `call_reject` (`conversationId`, `callId`, `reason?`)
- `call_end` (`conversationId`, `callId`, `durationSeconds?`)
- `call_offer` (`conversationId`, `callId`, `sdp`)
- `call_answer` (`conversationId`, `callId`, `sdp`)
- `call_ice_candidate` (`conversationId`, `callId`, `sdpMid`, `sdpMLineIndex`, `candidate`)

## ICE Configuration Endpoint
`GET /api/v1/chat/calls/ice-config` returns:
```json
{
  "iceServers": [{ "urls": ["stun:stun.l.google.com:19302"] }],
  "hasTurnServer": false
}
```

## Render Environment Variables for Production Relay (TURN)
STUN alone works on open Wi-Fi / same NAT networks. **For reliable mobile-to-mobile (4G/5G/symmetric NAT) calls, configure a TURN relay server** (e.g., Metered.ca Open Relay, Cloudflare TURN, Twilio NTS, or self-hosted `coturn`) in Render:

| Variable | Example | Required |
|---|---|---|
| `WEBRTC_STUN_URLS` | `stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302` | Optional (defaults to Google STUN) |
| `WEBRTC_TURN_URL` | `turn:turn.yourdomain.com:3478,turns:turn.yourdomain.com:5349` | Required for symmetric NAT / cellular |
| `WEBRTC_TURN_USERNAME` | `<your-turn-username>` | Required when `WEBRTC_TURN_URL` is set |
| `WEBRTC_TURN_CREDENTIAL` | `<your-turn-credential>` | Required when `WEBRTC_TURN_URL` is set |

Never commit TURN credentials to Git. Configure them only in Render Environment Settings.
