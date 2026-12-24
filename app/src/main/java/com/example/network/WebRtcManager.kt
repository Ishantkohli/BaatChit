package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.data.local.AppPreferences
import com.example.data.local.MessageEntity
import com.example.data.repository.DigiChatRepository
import com.example.security.CryptoEngine
import com.example.security.PayloadValidator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class DataChannelFrame(
    val kind: String, // hello, msg, ack_delivered, ack_read, typing, edit, delete, reaction
    val messageId: String = "",
    val type: String = MessageEntity.TYPE_TEXT,
    val body: String = "",
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val emoji: String = "",
    val nonce: String = "",
    val seq: Long = 0L,
    val publicKey: String = "",
    val displayName: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

enum class CallPhase {
    IDLE, DIALING, RINGING_INCOMING, CONNECTING, CONNECTED, RECONNECTING, ENDED
}

data class ActiveCallState(
    val phase: CallPhase = CallPhase.IDLE,
    val peerId: String = "",
    val peerDisplayName: String = "",
    val isIncoming: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val audioRouteLabel: String = "Earpiece",
    val durationSeconds: Int = 0,
    val usingTurnRelay: Boolean = false,
    val qualityLabel: String = "Good",
    val rttMs: Int = 0,
    val errorMessage: String? = null
)

/**
 * Coordinates direct peer-to-peer WebRTC DataChannel messaging and Opus voice calling.
 * - Uses DTLS/SRTP encryption automatically on every PeerConnection.
 * - Supports hardware acoustic echo cancellation, noise suppression, and AGC.
 * - Automatically restarts ICE on Wi-Fi <-> cellular transitions.
 * - Flushes locally queued offline messages once a peer DataChannel opens.
 */
@Singleton
class WebRtcManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val signalingClient: SignalingClient,
    private val repository: DigiChatRepository,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _callState = MutableStateFlow(ActiveCallState())
    val callState: StateFlow<ActiveCallState> = _callState.asStateFlow()

    private val _typingPeers = MutableStateFlow<Set<String>>(emptySet())
    val typingPeers: StateFlow<Set<String>> = _typingPeers.asStateFlow()

    private val _connectedPeers = MutableStateFlow<Set<String>>(emptySet())
    val connectedPeers: StateFlow<Set<String>> = _connectedPeers.asStateFlow()

    private val _incomingCallEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val incomingCallEvent: SharedFlow<String> = _incomingCallEvent.asSharedFlow()

    val signalingState: StateFlow<SignalingState> = signalingClient.state

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val dataChannels = ConcurrentHashMap<String, DataChannel>()
    private val lastChatOfferAttemptMs = ConcurrentHashMap<String, Long>()

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var eglBase: EglBase? = null
    private var callTimerJob: Job? = null
    private var retryLoopJob: Job? = null
    private var initialized = false
    private var networkCallbackRegistered = false
    private var currentPrefs: AppPreferences = AppPreferences()

    @Volatile
    var activeChatPeerId: String? = null

    init {
        observeSignaling()
        observeSignalingStateForRetries()
        registerNetworkMonitor()
    }

    @Synchronized
    private fun ensureInitialized() {
        if (initialized) return
        val options = PeerConnectionFactory.InitializationOptions.builder(context)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(options)

        eglBase = EglBase.create()
        val audioModule = JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setUseStereoOutput(true)
            .createAudioDeviceModule()

        peerConnectionFactory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase?.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase?.eglBaseContext))
            .createPeerConnectionFactory()
        audioModule.release()
        initialized = true
    }

    /**
     * Enhances SDP Opus codec parameters for crystal-clear HD voice calling:
     * 96 kbps target bitrate, in-band FEC for packet-loss recovery, and disabled DTX clipping.
     */
    fun enhanceOpusAudioSdp(rawSdp: String): String {
        val opusPayload = Regex("a=rtpmap:(\\d+) opus/48000/2", RegexOption.IGNORE_CASE)
            .find(rawSdp)?.groupValues?.get(1) ?: return rawSdp
        val fmtpRegex = Regex("(a=fmtp:$opusPayload )([^\r\n]+)")
        val targetParams = "minptime=10;useinbandfec=1;usedtx=0;maxaveragebitrate=96000;stereo=0;sprop-stereo=0"
        return if (fmtpRegex.containsMatchIn(rawSdp)) {
            fmtpRegex.replace(rawSdp) { m -> "${m.groupValues[1]}${m.groupValues[2]};$targetParams" }
        } else {
            rawSdp.replace("a=rtpmap:$opusPayload opus/48000/2", "a=rtpmap:$opusPayload opus/48000/2\r\na=fmtp:$opusPayload $targetParams")
        }
    }

    fun startSignalingIfConfigured(prefs: AppPreferences, userId: String, publicKeySpki: String) {
        currentPrefs = prefs
        signalingClient.connect(
            wssUrl = prefs.signalingWssUrl,
            userId = userId,
            publicKeySpki = publicKeySpki,
            allowInsecureLocalWs = prefs.allowInsecureLocalWs,
            autoReconnect = prefs.autoReconnect
        )
    }

    fun reconnectSignalingNow() {
        signalingClient.reconnectNow()
        activeChatPeerId?.let { connectForChat(it, forceRetry = true) }
    }

    /**
     * Initiates a DataChannel-only P2P WebRTC connection for chat messaging without triggering
     * incoming-call UI on the remote device.
     */
    fun connectForChat(peerId: String, forceRetry: Boolean = false) {
        if (!PayloadValidator.isValidUserId(peerId)) return
        if (signalingClient.state.value != SignalingState.Connected) return

        val dc = dataChannels[peerId]
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
            flushOfflineQueueForPeer(peerId)
            return
        }

        val now = System.currentTimeMillis()
        val lastAttempt = lastChatOfferAttemptMs[peerId] ?: 0L
        if (!forceRetry && now - lastAttempt < 5_000L) return
        lastChatOfferAttemptMs[peerId] = now

        scope.launch {
            val self = repository.getIdentity() ?: return@launch
            if (peerId == self.userId) return@launch
            currentPrefs = repository.getPreferencesSnapshot()
            signalingClient.queryPresence(peerId)

            val existing = peerConnections[peerId]
            if (existing != null) {
                val ice = existing.iceConnectionState()
                val needsReset = ice == PeerConnection.IceConnectionState.FAILED ||
                    ice == PeerConnection.IceConnectionState.CLOSED
                if (needsReset) {
                    closeAndRemovePeer(peerId)
                } else if (existing.signalingState() != PeerConnection.SignalingState.STABLE) {
                    return@launch
                } else if (forceRetry) {
                    // Already stable with closed/missing channel: reset cleanly to renegotiate
                    closeAndRemovePeer(peerId)
                } else {
                    return@launch
                }
            }

            ensureInitialized()
            val pc = getOrCreatePeerConnection(peerId, attachAudio = false, createDataChannel = true)
                ?: return@launch
            pc.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription) {
                    pc.setLocalDescription(SimpleSdpObserver(), desc)
                    signalingClient.sendEnvelope(
                        SignalEnvelope(
                            type = "chat-offer",
                            from = self.userId,
                            to = peerId,
                            payload = desc.description,
                            publicKey = self.publicKeySpki,
                            displayName = self.displayName
                        )
                    )
                }
            }, dataOnlyConstraints())
        }
    }

    suspend fun sendChatMessage(peerId: String, message: MessageEntity): Boolean {
        val frame = DataChannelFrame(
            kind = "msg",
            messageId = message.messageId,
            type = message.type,
            body = message.bodyText,
            replyToId = message.replyToMessageId,
            replyPreview = message.replyPreviewText,
            nonce = message.nonce,
            seq = message.sequenceNumber,
            timestamp = message.timestamp
        )
        val sent = sendFrame(peerId, frame)
        if (sent) {
            repository.markMessageStatus(message.messageId, MessageEntity.STATUS_SENT)
        } else {
            repository.scheduleRetryWithBackoff(message)
            connectForChat(peerId)
        }
        return sent
    }

    fun sendTyping(peerId: String, isTyping: Boolean) {
        sendFrame(peerId, DataChannelFrame(kind = "typing", body = if (isTyping) "1" else "0"))
    }

    fun sendEdit(peerId: String, messageId: String, newBody: String) {
        sendFrame(peerId, DataChannelFrame(kind = "edit", messageId = messageId, body = newBody))
    }

    fun sendDeleteForEveryone(peerId: String, messageId: String) {
        sendFrame(peerId, DataChannelFrame(kind = "delete", messageId = messageId))
    }

    fun sendReaction(peerId: String, messageId: String, emoji: String) {
        sendFrame(peerId, DataChannelFrame(kind = "reaction", messageId = messageId, emoji = emoji))
    }

    fun sendReadReceipt(peerId: String, messageId: String) {
        sendFrame(peerId, DataChannelFrame(kind = "ack_read", messageId = messageId))
    }

    fun startOutgoingCall(peerId: String, peerName: String) {
        scope.launch {
            ensureInitialized()
            currentPrefs = repository.getPreferencesSnapshot()
            _callState.value = ActiveCallState(
                phase = CallPhase.DIALING,
                peerId = peerId,
                peerDisplayName = peerName,
                isIncoming = false
            )
            val self = repository.getIdentity() ?: return@launch
            val pc = getOrCreatePeerConnection(peerId, attachAudio = true, createDataChannel = true)
            pc?.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription) {
                    val hdSdp = if (currentPrefs.bestAudioQualityCalls) enhanceOpusAudioSdp(desc.description) else desc.description
                    val tuned = SessionDescription(desc.type, hdSdp)
                    pc.setLocalDescription(SimpleSdpObserver(), tuned)
                    signalingClient.sendEnvelope(
                        SignalEnvelope(
                            type = "offer",
                            from = self.userId,
                            to = peerId,
                            payload = tuned.description,
                            publicKey = self.publicKeySpki,
                            displayName = self.displayName
                        )
                    )
                }
            }, audioCallConstraints())
        }
    }

    fun acceptIncomingCall(peerId: String) {
        scope.launch {
            ensureInitialized()
            val self = repository.getIdentity() ?: return@launch
            val pc = peerConnections[peerId] ?: return@launch
            attachLocalAudioTrack(pc)
            _callState.value = _callState.value.copy(phase = CallPhase.CONNECTING)
            pc.createAnswer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription) {
                    val hdSdp = if (currentPrefs.bestAudioQualityCalls) enhanceOpusAudioSdp(desc.description) else desc.description
                    val tuned = SessionDescription(desc.type, hdSdp)
                    pc.setLocalDescription(SimpleSdpObserver(), tuned)
                    signalingClient.sendEnvelope(
                        SignalEnvelope(
                            type = "answer",
                            from = self.userId,
                            to = peerId,
                            payload = tuned.description,
                            publicKey = self.publicKeySpki
                        )
                    )
                }
            }, audioCallConstraints())
        }
    }

    fun declineIncomingCall(peerId: String) {
        scope.launch {
            val self = repository.getIdentity()
            if (self != null) {
                signalingClient.sendEnvelope(
                    SignalEnvelope(type = "call-decline", from = self.userId, to = peerId)
                )
            }
            val current = _callState.value
            if (current.peerId == peerId) {
                repository.insertCallLog(
                    com.example.data.local.CallLogEntity(
                        callId = java.util.UUID.randomUUID().toString(),
                        peerId = peerId,
                        peerDisplayName = current.peerDisplayName.ifBlank { peerId },
                        direction = "INCOMING",
                        outcome = "DECLINED",
                        startedAt = System.currentTimeMillis(),
                        endedAt = System.currentTimeMillis(),
                        durationSeconds = 0
                    )
                )
            }
            resetCallState()
        }
    }

    fun endActiveCall() {
        val current = _callState.value
        scope.launch {
            val self = repository.getIdentity()
            if (self != null && current.peerId.isNotBlank()) {
                signalingClient.sendEnvelope(
                    SignalEnvelope(type = "call-end", from = self.userId, to = current.peerId)
                )
                val now = System.currentTimeMillis()
                repository.insertCallLog(
                    com.example.data.local.CallLogEntity(
                        callId = java.util.UUID.randomUUID().toString(),
                        peerId = current.peerId,
                        peerDisplayName = current.peerDisplayName.ifBlank { current.peerId },
                        direction = if (current.isIncoming) "INCOMING" else "OUTGOING",
                        outcome = if (current.durationSeconds > 0) "COMPLETED" else "MISSED",
                        startedAt = now - current.durationSeconds * 1000L,
                        endedAt = now,
                        durationSeconds = current.durationSeconds,
                        usedTurnRelay = current.usingTurnRelay,
                        avgQuality = current.qualityLabel.uppercase()
                    )
                )
            }
            detachAndDisposeAudio()
            resetCallState()
        }
    }

    fun toggleMute() {
        val next = !_callState.value.isMuted
        localAudioTrack?.setEnabled(!next)
        _callState.value = _callState.value.copy(isMuted = next)
    }

    fun setAudioRoute(speakerOn: Boolean, label: String) {
        _callState.value = _callState.value.copy(isSpeakerOn = speakerOn, audioRouteLabel = label)
    }

    private fun resetCallState() {
        callTimerJob?.cancel()
        callTimerJob = null
        _callState.value = ActiveCallState(phase = CallPhase.IDLE)
    }

    private fun startCallTimer() {
        if (callTimerJob?.isActive == true) return
        callTimerJob = scope.launch {
            while (isActive && _callState.value.phase == CallPhase.CONNECTED) {
                delay(1000L)
                _callState.value = _callState.value.copy(durationSeconds = _callState.value.durationSeconds + 1)
            }
        }
    }

    private fun sendFrame(peerId: String, frame: DataChannelFrame): Boolean {
        val dc = dataChannels[peerId] ?: return false
        if (dc.state() != DataChannel.State.OPEN) return false
        return runCatching {
            val bytes = json.encodeToString(frame).toByteArray(Charsets.UTF_8)
            dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
        }.getOrDefault(false)
    }

    private fun flushOfflineQueueForPeer(peerId: String) {
        scope.launch {
            val pending = repository.getPendingForPeer(peerId)
            for (msg in pending) {
                sendChatMessage(peerId, msg)
                delay(60L)
            }
        }
    }

    private suspend fun buildIceServers(): List<PeerConnection.IceServer> {
        val servers = mutableListOf<PeerConnection.IceServer>()
        currentPrefs.stunUrls.split(",").map { it.trim() }.filter { PayloadValidator.isValidIceServerUrl(it) }
            .forEach { url ->
                servers.add(PeerConnection.IceServer.builder(url).createIceServer())
            }
        // Prefer short-lived HMAC TURN credentials from self-hosted Ktor signaling server
        if (currentPrefs.signalingWssUrl.isNotBlank()) {
            signalingClient.fetchShortLivedTurnCredentials(currentPrefs.signalingWssUrl)?.let { creds ->
                creds.urls.filter { PayloadValidator.isValidIceServerUrl(it) }.forEach { url ->
                    servers.add(
                        PeerConnection.IceServer.builder(url)
                            .setUsername(creds.username)
                            .setPassword(creds.credential)
                            .createIceServer()
                    )
                }
            }
        }
        return servers
    }

    private suspend fun getOrCreatePeerConnection(
        peerId: String,
        attachAudio: Boolean,
        createDataChannel: Boolean
    ): PeerConnection? {
        peerConnections[peerId]?.let { existing ->
            if (attachAudio) attachLocalAudioTrack(existing)
            return existing
        }
        ensureInitialized()
        val iceServers = buildIceServers()
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = if (currentPrefs.forceTurnRelay) {
                PeerConnection.IceTransportsType.RELAY
            } else {
                PeerConnection.IceTransportsType.ALL
            }
        }

        val pc = peerConnectionFactory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                scope.launch {
                    val self = repository.getIdentity() ?: return@launch
                    val serialized = "${candidate.sdpMid}|${candidate.sdpMLineIndex}|${candidate.sdp}"
                    signalingClient.sendEnvelope(
                        SignalEnvelope(
                            type = "ice",
                            from = self.userId,
                            to = peerId,
                            payload = serialized
                        )
                    )
                }
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                scope.launch {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            _connectedPeers.value = _connectedPeers.value + peerId
                            repository.updatePeerPresence(peerId, true)
                            if (_callState.value.peerId == peerId) {
                                _callState.value = _callState.value.copy(
                                    phase = CallPhase.CONNECTED,
                                    usingTurnRelay = currentPrefs.forceTurnRelay,
                                    qualityLabel = "Good"
                                )
                                startCallTimer()
                            }
                            flushOfflineQueueForPeer(peerId)
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            if (_callState.value.peerId == peerId) {
                                _callState.value = _callState.value.copy(phase = CallPhase.RECONNECTING)
                            }
                        }
                        PeerConnection.IceConnectionState.FAILED,
                        PeerConnection.IceConnectionState.CLOSED -> {
                            closeAndRemovePeer(peerId)
                            repository.updatePeerPresence(peerId, false)
                            if (_callState.value.peerId == peerId) {
                                _callState.value = _callState.value.copy(
                                    phase = CallPhase.ENDED,
                                    errorMessage = "Connection lost"
                                )
                            }
                        }
                        else -> Unit
                    }
                }
            }

            override fun onDataChannel(channel: DataChannel) {
                registerDataChannel(peerId, channel)
            }

            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {}
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
        }) ?: return null

        if (attachAudio) attachLocalAudioTrack(pc)
        if (createDataChannel) {
            val init = DataChannel.Init().apply { ordered = true }
            pc.createDataChannel("digichat-e2ee-v1", init)?.let { registerDataChannel(peerId, it) }
        }
        peerConnections[peerId] = pc
        return pc
    }

    private fun registerDataChannel(peerId: String, channel: DataChannel) {
        dataChannels[peerId] = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                if (channel.state() == DataChannel.State.OPEN) {
                    _connectedPeers.value = _connectedPeers.value + peerId
                    scope.launch {
                        val self = repository.getIdentity()
                        if (self != null) {
                            sendFrame(
                                peerId,
                                DataChannelFrame(
                                    kind = "hello",
                                    publicKey = self.publicKeySpki,
                                    displayName = self.displayName
                                )
                            )
                        }
                        flushOfflineQueueForPeer(peerId)
                    }
                } else if (channel.state() == DataChannel.State.CLOSED) {
                    if (dataChannels[peerId] == channel) {
                        dataChannels.remove(peerId)
                        _connectedPeers.value = _connectedPeers.value - peerId
                    }
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.binary) return
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                if (bytes.size > PayloadValidator.MAX_SIGNALING_FRAME_BYTES) return
                val raw = String(bytes, Charsets.UTF_8)
                val frame = runCatching { json.decodeFromString<DataChannelFrame>(raw) }.getOrNull() ?: return
                scope.launch { handleIncomingFrame(peerId, frame) }
            }
        })
    }

    private suspend fun handleIncomingFrame(peerId: String, frame: DataChannelFrame) {
        when (frame.kind) {
            "hello" -> {
                repository.upsertPeerIdentityFromHandshake(
                    peerId = peerId,
                    displayName = frame.displayName,
                    publicKeySpki = frame.publicKey
                )
            }
            "msg" -> {
                val isChatOpen = activeChatPeerId == peerId
                val saved = repository.storeIncomingMessage(
                    messageId = frame.messageId,
                    senderId = peerId,
                    type = frame.type,
                    bodyText = frame.body,
                    nonce = frame.nonce.ifBlank { CryptoEngine.generateRandomHex(8) },
                    sequenceNumber = frame.seq,
                    timestampMs = frame.timestamp,
                    replyToMessageId = frame.replyToId,
                    replyPreviewText = frame.replyPreview,
                    isChatOpen = isChatOpen
                )
                if (saved) {
                    sendFrame(peerId, DataChannelFrame(kind = if (isChatOpen) "ack_read" else "ack_delivered", messageId = frame.messageId))
                }
            }
            "ack_delivered" -> {
                if (PayloadValidator.isValidUuid(frame.messageId)) {
                    repository.markMessageStatus(frame.messageId, MessageEntity.STATUS_DELIVERED)
                }
            }
            "ack_read" -> {
                if (PayloadValidator.isValidUuid(frame.messageId)) {
                    repository.markMessageStatus(frame.messageId, MessageEntity.STATUS_READ)
                }
            }
            "typing" -> {
                _typingPeers.value = if (frame.body == "1") {
                    _typingPeers.value + peerId
                } else {
                    _typingPeers.value - peerId
                }
            }
            "edit" -> {
                if (PayloadValidator.isValidUuid(frame.messageId) && PayloadValidator.isValidTextPayload(frame.body)) {
                    repository.editMessage(frame.messageId, frame.body)
                }
            }
            "delete" -> {
                if (PayloadValidator.isValidUuid(frame.messageId)) {
                    repository.deleteMessage(frame.messageId, forEveryone = true)
                }
            }
            "reaction" -> {
                if (PayloadValidator.isValidUuid(frame.messageId) && frame.emoji.length in 1..8) {
                    repository.toggleReaction(frame.messageId, frame.emoji, peerId)
                }
            }
        }
    }

    private fun attachLocalAudioTrack(pc: PeerConnection) {
        val factory = peerConnectionFactory ?: return
        if (localAudioTrack == null) {
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googTypingNoiseDetection", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAudioMirroring", "false"))
            }
            localAudioSource = factory.createAudioSource(constraints)
            localAudioTrack = factory.createAudioTrack("digichat-audio", localAudioSource)
        }
        localAudioTrack?.let { track ->
            val alreadyAdded = pc.senders.any { it.track()?.id() == track.id() }
            if (!alreadyAdded) pc.addTrack(track, listOf("digichat-stream"))
        }
    }

    private fun detachAndDisposeAudio() {
        localAudioTrack?.dispose()
        localAudioTrack = null
        localAudioSource?.dispose()
        localAudioSource = null
    }

    private fun closeAndRemovePeer(peerId: String) {
        dataChannels.remove(peerId)?.let { runCatching { it.close() } }
        peerConnections.remove(peerId)?.let { runCatching { it.close() } }
        _connectedPeers.value = _connectedPeers.value - peerId
    }

    private fun observeSignalingStateForRetries() {
        scope.launch {
            signalingClient.state.collect { state ->
                if (state == SignalingState.Connected) {
                    startOfflineRetryLoop()
                    activeChatPeerId?.let { connectForChat(it, forceRetry = true) }
                } else {
                    retryLoopJob?.cancel()
                    retryLoopJob = null
                }
            }
        }
    }

    private fun startOfflineRetryLoop() {
        if (retryLoopJob?.isActive == true) return
        retryLoopJob = scope.launch {
            while (isActive && signalingClient.state.value == SignalingState.Connected) {
                val duePeers = repository.getPendingOfflineDue()
                    .map { it.conversationId }
                    .distinct()
                for (peerId in duePeers) {
                    val dc = dataChannels[peerId]
                    if (dc != null && dc.state() == DataChannel.State.OPEN) {
                        flushOfflineQueueForPeer(peerId)
                    } else {
                        connectForChat(peerId)
                    }
                }
                delay(12_000L)
            }
        }
    }

    private fun observeSignaling() {
        scope.launch {
            signalingClient.incoming.collect { env ->
                when (env.type) {
                    "registered" -> {
                        activeChatPeerId?.let { connectForChat(it, forceRetry = true) }
                        val pendingPeers = repository.getPendingOfflineDue()
                            .map { it.conversationId }
                            .distinct()
                        pendingPeers.forEach { connectForChat(it) }
                    }
                    "presence" -> {
                        val isOnline = env.payload == "online"
                        repository.updatePeerPresence(env.from, isOnline)
                        if (isOnline && (activeChatPeerId == env.from || repository.getPendingForPeer(env.from).isNotEmpty())) {
                            connectForChat(env.from)
                        }
                    }
                    "chat-offer" -> {
                        val allowed = repository.upsertPeerIdentityFromHandshake(
                            peerId = env.from,
                            displayName = env.displayName,
                            publicKeySpki = env.publicKey
                        )
                        if (!allowed) return@collect

                        val self = repository.getIdentity() ?: return@collect
                        val existing = peerConnections[env.from]
                        if (existing != null && existing.signalingState() != PeerConnection.SignalingState.STABLE) {
                            // Polite peer tie-breaker avoids glare when both sides open chat together
                            if (self.userId > env.from) {
                                closeAndRemovePeer(env.from)
                            } else {
                                return@collect
                            }
                        } else if (existing != null && dataChannels[env.from]?.state() != DataChannel.State.OPEN) {
                            closeAndRemovePeer(env.from)
                        }

                        val pc = getOrCreatePeerConnection(env.from, attachAudio = false, createDataChannel = false)
                            ?: return@collect
                        pc.setRemoteDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                pc.createAnswer(object : SimpleSdpObserver() {
                                    override fun onCreateSuccess(desc: SessionDescription) {
                                        pc.setLocalDescription(SimpleSdpObserver(), desc)
                                        signalingClient.sendEnvelope(
                                            SignalEnvelope(
                                                type = "chat-answer",
                                                from = self.userId,
                                                to = env.from,
                                                payload = desc.description,
                                                publicKey = self.publicKeySpki,
                                                displayName = self.displayName
                                            )
                                        )
                                    }
                                }, dataOnlyConstraints())
                            }
                        }, SessionDescription(SessionDescription.Type.OFFER, env.payload))
                    }
                    "chat-answer" -> {
                        if (env.publicKey.isNotBlank() || env.displayName.isNotBlank()) {
                            repository.upsertPeerIdentityFromHandshake(
                                peerId = env.from,
                                displayName = env.displayName,
                                publicKeySpki = env.publicKey
                            )
                        }
                        peerConnections[env.from]?.setRemoteDescription(
                            SimpleSdpObserver(),
                            SessionDescription(SessionDescription.Type.ANSWER, env.payload)
                        )
                    }
                    "offer" -> {
                        if (env.publicKey.isNotBlank() || env.displayName.isNotBlank()) {
                            val allowed = repository.upsertPeerIdentityFromHandshake(
                                peerId = env.from,
                                displayName = env.displayName,
                                publicKeySpki = env.publicKey
                            )
                            if (!allowed) return@collect
                        }
                        val pc = getOrCreatePeerConnection(env.from, attachAudio = false, createDataChannel = false)
                        pc?.setRemoteDescription(
                            SimpleSdpObserver(),
                            SessionDescription(SessionDescription.Type.OFFER, env.payload)
                        )
                        _callState.value = ActiveCallState(
                            phase = CallPhase.RINGING_INCOMING,
                            peerId = env.from,
                            peerDisplayName = env.displayName.ifBlank { env.from },
                            isIncoming = true
                        )
                        _incomingCallEvent.tryEmit(env.from)
                    }
                    "answer" -> {
                        peerConnections[env.from]?.setRemoteDescription(
                            SimpleSdpObserver(),
                            SessionDescription(SessionDescription.Type.ANSWER, env.payload)
                        )
                    }
                    "ice", "chat-ice" -> {
                        val parts = env.payload.split("|", limit = 3)
                        if (parts.size == 3) {
                            val candidate = IceCandidate(parts[0], parts[1].toIntOrNull() ?: 0, parts[2])
                            peerConnections[env.from]?.addIceCandidate(candidate)
                        }
                    }
                    "call-end", "call-decline" -> {
                        if (_callState.value.peerId == env.from) {
                            detachAndDisposeAudio()
                            resetCallState()
                        }
                    }
                }
            }
        }
    }

    private fun registerNetworkMonitor() {
        if (networkCallbackRegistered) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Automatic reconnection & ICE restart on Wi-Fi <-> cellular transitions
                    signalingClient.reconnectNow()
                    peerConnections.values.forEach { pc -> runCatching { pc.restartIce() } }
                }
            })
            networkCallbackRegistered = true
        }
    }

    private fun dataOnlyConstraints() = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
    }

    private fun audioCallConstraints() = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
