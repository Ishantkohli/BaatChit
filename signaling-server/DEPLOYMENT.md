# DigiChat Self-Hosted Signaling & Coturn Deployment Guide

DigiChat uses a stateless, zero-storage Kotlin Ktor signaling server (`wss://`) paired with Coturn (`turn:` / `turns:`) solely to exchange temporary WebRTC connection setup information (SDP offers/answers and ICE candidates). No chat messages, media attachments, call recordings, contact lists, or private keys ever touch the server.

## 1. Prerequisites
- A Linux server with a public IPv4 address (and IPv6 if available).
- DNS records pointing `signal.yourdomain.com` and `turn.yourdomain.com` to the server.
- Valid TLS certificates (e.g., Let's Encrypt via Certbot).
- Docker & Docker Compose v2.
- Open firewall ports:
  - `443/tcp` (reverse proxy terminating TLS for `wss://signal.yourdomain.com`)
  - `3478/udp`, `3478/tcp` (STUN / TURN)
  - `5349/tcp` (TURN over TLS)
  - `49152-65535/udp` (TURN relay media range)

## 2. Configure Secrets
Generate a strong random HMAC secret shared between Ktor and Coturn (never commit `.env`!):
```bash
openssl rand -hex 32
```
Create `signaling-server/.env`:
```env
COTURN_STATIC_AUTH_SECRET=<your-64-hex-char-secret>
TURN_DOMAIN=turn.yourdomain.com
SERVER_PUBLIC_IP=<your-server-public-ip>
TLS_CERT_PATH=/etc/letsencrypt/live/turn.yourdomain.com/fullchain.pem
TLS_KEY_PATH=/etc/letsencrypt/live/turn.yourdomain.com/privkey.pem
```

## 3. Launch Stack
```bash
cd signaling-server
docker compose up -d --build
```
Verify readiness (returns zero message metadata):
```bash
curl -s http://127.0.0.1:8443/health
```

## 4. Reverse Proxy TLS Termination (Nginx Example)
```nginx
server {
    listen 443 ssl http2;
    server_name signal.yourdomain.com;
    ssl_certificate /etc/letsencrypt/live/signal.yourdomain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/signal.yourdomain.com/privkey.pem;
    access_log off;

    location /v1/signal {
        proxy_pass http://127.0.0.1:8443;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_read_timeout 120s;
    }

    location /v1/turn-credentials {
        proxy_pass http://127.0.0.1:8443;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    location /health {
        proxy_pass http://127.0.0.1:8443;
    }
}
```

## 5. Configure DigiChat Android App
1. Open **Network & Connection Settings** in DigiChat.
2. Set **Signaling WSS URL** to `wss://signal.yourdomain.com/v1/signal`.
3. Add `turns:turn.yourdomain.com:5349?transport=tcp` and `turn:turn.yourdomain.com:3478?transport=udp` under TURN servers (or let the app fetch short-lived credentials automatically from `/v1/turn-credentials`).
4. Toggle **Force TURN Relay** if you want to conceal peer IP addresses from direct P2P endpoints.

## 6. Unavoidable Metadata Disclosure
While conversation content is end-to-end encrypted and never stored:
- The signaling server temporarily holds active routing IDs and WebSocket sockets in RAM (10-minute idle TTL).
- Direct peer-to-peer WebRTC exposes each participant's IP address to the other peer unless **Force TURN Relay** is enabled.
- When relaying via Coturn, the TURN server sees encrypted packet sizes, timing, and participant IP addresses—never decrypted media or message contents.
