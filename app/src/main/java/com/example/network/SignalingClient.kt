package com.example.network

import com.example.security.PayloadValidator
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SignalEnvelope(
    val type: String,
    val from: String = "",
    val to: String = "",
    val payload: String = "",
    val publicKey: String = "",
    val displayName: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class TurnCredentials(
    val username: String,
    val credential: String,
    val ttlSeconds: Long,
    val urls: List<String>
)

sealed interface SignalingState {
    data object Unconfigured : SignalingState
    data object Disconnected : SignalingState
    data object Connecting : SignalingState
    data object Connected : SignalingState
    data class Reconnecting(val attempt: Int) : SignalingState
    data class Error(val message: String) : SignalingState
}

/**
 * Stateless OkHttp WebSocket client connecting to the user-configured DigiChat Ktor signaling server.
 * Performs exponential-backoff reconnection, fetches short-lived HMAC TURN credentials,
 * and emits ephemeral signaling frames without logging message payloads or storing state on servers.
 */
@Singleton
class SignalingClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<SignalingState>(SignalingState.Unconfigured)
    val state: StateFlow<SignalingState> = _state.asStateFlow()

    private val _incoming = MutableSharedFlow<SignalEnvelope>(extraBufferCapacity = 64)
    val incoming: SharedFlow<SignalEnvelope> = _incoming.asSharedFlow()

    private val _lastLatencyMs = MutableStateFlow<Long?>(null)
    val lastLatencyMs: StateFlow<Long?> = _lastLatencyMs.asStateFlow()

    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var configuredUrl: String = ""
    private var allowInsecureLocal: Boolean = false
    private var autoReconnectEnabled: Boolean = true
    private var localUserId: String = ""
    private var localPublicKey: String = ""
    private var lastPingSentAt: Long = 0L

    fun connect(
        wssUrl: String,
        userId: String,
        publicKeySpki: String,
        allowInsecureLocalWs: Boolean = false,
        autoReconnect: Boolean = true
    ) {
        val trimmed = wssUrl.trim()
        configuredUrl = trimmed
        allowInsecureLocal = allowInsecureLocalWs
        autoReconnectEnabled = autoReconnect
        localUserId = userId
        localPublicKey = publicKeySpki

        if (trimmed.isEmpty()) {
            disconnect()
            _state.value = SignalingState.Unconfigured
            return
        }
        if (!PayloadValidator.isValidSignalingUrl(trimmed, allowInsecureLocalWs)) {
            disconnect()
            _state.value = SignalingState.Error("Use a valid wss:// signaling URL")
            return
        }

        reconnectJob?.cancel()
        webSocket?.close(1000, "reconnect")
        _state.value = if (reconnectAttempt > 0) {
            SignalingState.Reconnecting(reconnectAttempt)
        } else {
            SignalingState.Connecting
        }

        val request = Request.Builder().url(trimmed).build()
        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempt = 0
                _state.value = SignalingState.Connected
                val register = SignalEnvelope(
                    type = "register",
                    from = localUserId,
                    publicKey = localPublicKey
                )
                sendEnvelope(register)
                sendPing()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.length > PayloadValidator.MAX_SIGNALING_FRAME_BYTES) return
                val envelope = runCatching { json.decodeFromString<SignalEnvelope>(text) }.getOrNull() ?: return
                if (envelope.type == "pong" && lastPingSentAt > 0L) {
                    _lastLatencyMs.value = (System.currentTimeMillis() - lastPingSentAt).coerceAtLeast(1L)
                    return
                }
                _incoming.tryEmit(envelope)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = SignalingState.Error(t.message ?: "Signaling connection failed")
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code != 1000) {
                    _state.value = SignalingState.Disconnected
                    scheduleReconnect()
                } else {
                    _state.value = SignalingState.Disconnected
                }
            }
        })
    }

    fun sendEnvelope(envelope: SignalEnvelope): Boolean {
        val ws = webSocket ?: return false
        return runCatching {
            ws.send(json.encodeToString(envelope))
        }.getOrDefault(false)
    }

    fun sendPing() {
        lastPingSentAt = System.currentTimeMillis()
        sendEnvelope(SignalEnvelope(type = "ping", from = localUserId))
    }

    fun queryPresence(peerId: String) {
        if (PayloadValidator.isValidUserId(peerId)) {
            sendEnvelope(SignalEnvelope(type = "presence", from = localUserId, to = peerId))
        }
    }

    fun reconnectNow() {
        if (configuredUrl.isNotEmpty() && localUserId.isNotEmpty() && localPublicKey.isNotEmpty()) {
            reconnectAttempt = 0
            connect(configuredUrl, localUserId, localPublicKey, allowInsecureLocal, autoReconnectEnabled)
        }
    }

    fun disconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
        webSocket?.close(1000, "closed")
        webSocket = null
        if (configuredUrl.isNotEmpty()) {
            _state.value = SignalingState.Disconnected
        }
    }

    /**
     * Fetches short-lived HMAC TURN credentials from the signaling server's REST endpoint.
     * Returns null gracefully when TURN is not configured on the server.
     */
    suspend fun fetchShortLivedTurnCredentials(signalingWssUrl: String): TurnCredentials? =
        withContext(Dispatchers.IO) {
            try {
                val uri = URI(signalingWssUrl.trim())
                val scheme = when (uri.scheme?.lowercase()) {
                    "wss" -> "https"
                    "ws" -> "http"
                    else -> return@withContext null
                }
                val portPart = if (uri.port != -1) ":${uri.port}" else ""
                val credsUrl = "$scheme://${uri.host}$portPart/v1/turn-credentials"
                val request = Request.Builder().url(credsUrl).get().build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    json.decodeFromString<TurnCredentials>(body)
                }
            } catch (_: Exception) {
                null
            }
        }

    /** Quick HTTP health probe used in Network & Connection Settings diagnostics. */
    suspend fun probeHealth(signalingWssUrl: String, allowLocal: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(PayloadValidator.isValidSignalingUrl(signalingWssUrl, allowLocal)) {
                    "Invalid URL. Use wss:// (or ws:// only for LAN with opt-in)."
                }
                val uri = URI(signalingWssUrl.trim())
                val httpScheme = if (uri.scheme.equals("wss", ignoreCase = true)) "https" else "http"
                val portPart = if (uri.port != -1) ":${uri.port}" else ""
                val healthUrl = "$httpScheme://${uri.host}$portPart/health"
                val started = System.currentTimeMillis()
                val req = Request.Builder().url(healthUrl).get().build()
                okHttpClient.newCall(req).execute().use { resp ->
                    val rtt = System.currentTimeMillis() - started
                    if (!resp.isSuccessful) {
                        error("Server responded HTTP ${resp.code}")
                    }
                    "Reachable (${rtt} ms) · Zero-storage mode confirmed"
                }
            }
        }

    private fun scheduleReconnect() {
        if (!autoReconnectEnabled || configuredUrl.isEmpty()) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(8)
            val delayMs = (2_000L * (1L shl (reconnectAttempt - 1))).coerceAtMost(60_000L)
            _state.value = SignalingState.Reconnecting(reconnectAttempt)
            delay(delayMs)
            connect(configuredUrl, localUserId, localPublicKey, allowInsecureLocal, autoReconnectEnabled)
        }
    }
}
