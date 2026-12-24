# DigiChat — Architecture, Security Model & Release Checklist

## 1. Zero-Server-Storage Commitment
DigiChat never persists chat messages, encrypted payloads, voice notes, images, videos, documents, call history, contacts, private keys, or cloud backups on backend servers.
- **On-Device Database**: Room backed by **SQLCipher AES-256** (`digichat_encrypted.db`).
- **Key Management**: 32-byte CSPRNG database passphrase and vault master key wrapped by **Android Keystore AES-256-GCM** (StrongBox where supported, falling back to TEE/software Keystore).
- **Media Vault**: Private app-internal directory (`filesDir/vault/`) using random UUID filenames, per-file AES-256-GCM encryption, canonical path boundary checks, and Android cloud/device-transfer backup exclusion.
- **Signaling Server**: Standalone stateless Kotlin Ktor server (`signaling-server/`) holding active session sockets solely in RAM with a 10-minute idle TTL, zero payload logging, rate limiting, and short-lived HMAC-SHA1 TURN credentials.

## 2. Database Schema Summary (SQLCipher Room)
- `local_identity`: `userId`, `displayName`, `avatarVaultFile`, `publicKeySpki`, `keyFingerprint`, `keyCreatedAt`, `pinHashBase64`, `pinSaltBase64`, `pinIterations`, `biometricEnabled`, `autoLockSeconds`, `onboardingComplete`.
- `contacts`: `peerId` (PK), `displayName`, `publicKeySpki`, `keyFingerprint`, `previousPublicKeySpki`, `keyChangedAt`, `isVerified`, `isBlocked`, `isPinned`, `isArchived`, `isChatLocked`, `disappearingSeconds`, `trustState`, `lastSeenAt`, `isOnline`.
- `conversations`: `conversationId` (PK), `peerId` (unique), `lastMessageId`, `lastMessagePreview`, `lastMessageType`, `lastMessageTimestamp`, `unreadCount`, `isPinned`, `isArchived`, `isLocked`, `disappearingSeconds`, `draftText`.
- `messages` (FK → `conversations` CASCADE, indexed on `conversationId,timestamp`, `status`, `expiresAt`): `messageId` (UUIDv4 PK), `senderId`, `recipientId`, `type`, `bodyText`, `mediaRefId`, `replyToMessageId`, `replyPreviewText`, `reactionsJson`, `status`, `isEdited`, `editedAt`, `deletedScope`, `expiresAt`, `nonce`, `sequenceNumber`, `timestamp`, `retryCount`, `nextRetryAt`.
- `media_attachments`: `mediaId` (PK), `messageId`, `conversationId`, `mimeType`, `originalDisplayName`, `encryptedFileName`, `byteSize`, `durationMs`, `sha256Digest`, `transferState`, `bytesTransferred`.
- `call_logs`: `callId` (PK), `peerId`, `peerDisplayName`, `direction`, `outcome`, `startedAt`, `endedAt`, `durationSeconds`, `usedTurnRelay`, `avgQuality`.
- `security_audit_events`: local-only operational events (key changes, failed PIN attempts, backups, wipes — never message content).

## 3. Build & Run Instructions
### Android Client
- Open in Android Studio (or build via `./gradlew :app:assembleDebug`).
- Run unit tests: `./gradlew :app:testDebugUnitTest`.
- Note: `android:allowBackup="false"` and strict `data_extraction_rules.xml` prevent automatic cloud backups or device transfers.

### Self-Hosted Ktor Signaling & Coturn
See `signaling-server/DEPLOYMENT.md` for full Docker Compose, TLS reverse proxy, and Coturn `turnserver.conf` deployment instructions.

## 4. Known Limitations & Release Readiness Checklist
- [ ] Deploy the Ktor signaling server + Coturn with valid TLS certificates (`wss://`, `turns:`) and configure the URL inside DigiChat **Network & Connection Settings**.
- [ ] Perform two-physical-device end-to-end tests across separate Wi-Fi, 4G, and 5G networks (ICE restart, TURN fallback, DataChannel offline retry).
- [ ] Note: Force-stopped Android devices cannot receive incoming calls because DigiChat intentionally omits third-party push servers (e.g., FCM).
- [ ] Note: Offline messages stay queued locally on the sender's device until both peers are reachable simultaneously.
- [ ] Note: Screenshot blocking (`FLAG_SECURE`), remote delete, and disappearing timers are best-effort and cannot prevent external cameras or recipients copying visible content.
- [ ] Run dependency vulnerability scanning (`OWASP Dependency-Check` / Gradle lock verification) and full OWASP MASVS review before public distribution.
