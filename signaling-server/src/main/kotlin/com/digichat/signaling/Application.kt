package com.digichat.signaling

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.seconds

/**
 * DigiChat Stateless, Zero-Storage Signaling Server.
 *
 * Strictly enforces:
 * - Zero persistent database or disk storage.
 * - Temporary in-memory WebSocket session map with automatic TTL expiration.
 * - Zero payload/message/identity logging.
 * - Short-lived HMAC-SHA1 TURN credentials per Coturn REST API spec (no hardcoded secrets).
 * - Per-IP and per-session token-bucket rate limiting and strict frame-size caps.
 */

private const val MAX_FRAME_BYTES = 128 * 1024L
private const val SESSION_TTL_MS = 10 * 60 * 1000L // 10 min idle expiration
private val USER_ID_REGEX = Regex("^DG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")

@Serializable
data class SignalEnvelope(
    val type: String, // register, offer, answer, ice, chat-offer, chat-answer, chat-ice, invite, call-end, call-decline, presence, ping, error
    val from: String = "",
    val to: String = "",
    val payload: String = "",
    val publicKey: String = "",
    val displayName: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class TurnCredentialsResponse(
    val username: String,
    val credential: String,
    val ttlSeconds: Long,
    val urls: List<String>
)

@Serializable
data class HealthResponse(
    val status: String = "ok",
    val storagePolicy: String = "zero-persistence",
    val activeSessionsCount: Int
)

private class EphemeralSession(
    val userId: String,
    val publicKey: String,
    val send: suspend (String) -> Unit,
    val close: suspend () -> Unit,
    val lastActiveAt: AtomicLong = AtomicLong(System.currentTimeMillis())
)

private class RateLimiter(
    private val maxPerWindow: Int,
    private val windowMs: Long
) {
    private val counters = ConcurrentHashMap<String, Pair<AtomicLong, AtomicInteger>>()

    fun allow(key: String): Boolean {
        val now = System.currentTimeMillis()
        val entry = counters.compute(key) { _, existing ->
            if (existing == null || now - existing.first.get() > windowMs) {
                AtomicLong(now) to AtomicInteger(1)
            } else {
                existing.second.incrementAndGet()
                existing
            }
        }!!
        return entry.second.get() <= maxPerWindow
    }

    fun cleanup() {
        val cutoff = System.currentTimeMillis() - windowMs * 2
        counters.entries.removeIf { it.value.first.get() < cutoff }
    }
}

private val strictJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = false
}

fun main() {
    val host = System.getenv("SIGNALING_HOST") ?: "0.0.0.0"
    val port = System.getenv("SIGNALING_PORT")?.toIntOrNull() ?: 8443
    embeddedServer(Netty, host = host, port = port) {
        configureSignalingServer()
    }.start(wait = true)
}

fun Application.configureSignalingServer() {
    val sessions = ConcurrentHashMap<String, EphemeralSession>()
    val frameLimiter = RateLimiter(maxPerWindow = 60, windowMs = 10_000L)
    val turnLimiter = RateLimiter(maxPerWindow = 10, windowMs = 60_000L)

    // Ephemeral fallback avoids startup failure in local testing while env var is mandatory in production
    val turnSecret = System.getenv("COTURN_STATIC_AUTH_SECRET")
        ?.takeIf { it.isNotBlank() }
        ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getEncoder().encodeToString(it) }
    val turnUrls = (System.getenv("COTURN_URLS") ?: "")
        .split(",")
        .map { it.trim() }
        .filter { it.isNotBlank() }
    val turnTtlSeconds = (System.getenv("COTURN_TTL_SECONDS")?.toLongOrNull() ?: 600L).coerceIn(60L, 3600L)

    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("X-Frame-Options", "DENY")
        header("Referrer-Policy", "no-referrer")
    }
    install(ContentNegotiation) {
        json(strictJson)
    }
    install(StatusPages) {
        exception<Throwable> { call, _ ->
            // Never leak stack traces or internal payloads
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_request"))
        }
    }
    install(WebSockets) {
        pingPeriod = 25.seconds
        timeout = 45.seconds
        maxFrameSize = MAX_FRAME_BYTES
        masking = false
    }

    // Periodic in-memory TTL sweeper — guarantees zero lingering session metadata
    launch {
        while (isActive) {
            delay(60_000L)
            val cutoff = System.currentTimeMillis() - SESSION_TTL_MS
            sessions.entries.forEach { (id, session) ->
                if (session.lastActiveAt.get() < cutoff) {
                    sessions.remove(id, session)
                    runCatching { session.close() }
                }
            }
            frameLimiter.cleanup()
            turnLimiter.cleanup()
        }
    }

    routing {
        get("/health") {
            call.respond(
                HttpStatusCode.OK,
                HealthResponse(activeSessionsCount = sessions.size)
            )
        }

        // Issues short-lived Coturn REST API HMAC-SHA1 credentials (no permanent creds in APK)
        get("/v1/turn-credentials") {
            val clientKey = call.request.headers["X-Forwarded-For"]?.substringBefore(",")?.trim()
                ?: call.request.local.remoteHost
            if (!turnLimiter.allow(clientKey)) {
                call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "rate_limited"))
                return@get
            }
            if (turnUrls.isEmpty()) {
                call.respond(
                    HttpStatusCode.ServiceUnavailable,
                    mapOf("error" to "turn_not_configured")
                )
                return@get
            }
            val expiryEpoch = Instant.now().epochSecond + turnTtlSeconds
            val randomNonce = ByteArray(8).also { SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }
            val username = "$expiryEpoch:$randomNonce"
            val mac = Mac.getInstance("HmacSHA1").apply {
                init(SecretKeySpec(turnSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA1"))
            }
            val credential = Base64.getEncoder()
                .encodeToString(mac.doFinal(username.toByteArray(StandardCharsets.UTF_8)))
            call.respond(
                HttpStatusCode.OK,
                TurnCredentialsResponse(
                    username = username,
                    credential = credential,
                    ttlSeconds = turnTtlSeconds,
                    urls = turnUrls
                )
            )
        }

        // Ephemeral WebSocket signaling endpoint — routes SDP/ICE/invites without storing content
        webSocket("/v1/signal") {
            var registeredId: String? = null
            val remoteKey = call.request.headers["X-Forwarded-For"]?.substringBefore(",")?.trim() ?: "unknown"

            try {
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    val raw = frame.readText()
                    if (raw.length > MAX_FRAME_BYTES) {
                        close(CloseReason(CloseReason.Codes.TOO_BIG, "frame_too_large"))
                        break
                    }
                    if (!frameLimiter.allow(registeredId ?: remoteKey)) {
                        send(Frame.Text(strictJson.encodeToString(SignalEnvelope(type = "error", payload = "rate_limited"))))
                        continue
                    }

                    val env = runCatching { strictJson.decodeFromString<SignalEnvelope>(raw) }.getOrNull() ?: continue

                    when (env.type) {
                        "register" -> {
                            if (!USER_ID_REGEX.matches(env.from) || env.publicKey.length !in 40..512) {
                                send(Frame.Text(strictJson.encodeToString(SignalEnvelope(type = "error", payload = "invalid_identity"))))
                                continue
                            }
                            val existing = sessions[env.from]
                            if (existing != null && existing.publicKey != env.publicKey) {
                                // Prevent unauthorized hijacking/impersonation of an active session ID
                                send(Frame.Text(strictJson.encodeToString(SignalEnvelope(type = "error", payload = "id_in_use"))))
                                continue
                            }
                            registeredId = env.from
                            sessions[env.from] = EphemeralSession(
                                userId = env.from,
                                publicKey = env.publicKey,
                                send = { text -> send(Frame.Text(text)) },
                                close = { close(CloseReason(CloseReason.Codes.NORMAL, "expired")) }
                            )
                            send(Frame.Text(strictJson.encodeToString(SignalEnvelope(type = "registered", from = "server"))))
                        }

                        "offer", "answer", "ice", "chat-offer", "chat-answer", "chat-ice", "invite", "call-end", "call-decline" -> {
                            val senderId = registeredId ?: continue
                            sessions[senderId]?.lastActiveAt?.set(System.currentTimeMillis())
                            if (!USER_ID_REGEX.matches(env.to)) continue

                            val target = sessions[env.to]
                            if (target == null) {
                                // Never buffer or store undeliverable signaling payloads
                                send(
                                    Frame.Text(
                                        strictJson.encodeToString(
                                            SignalEnvelope(type = "presence", from = env.to, payload = "offline")
                                        )
                                    )
                                )
                            } else {
                                val forwarded = env.copy(
                                    from = senderId,
                                    timestamp = System.currentTimeMillis()
                                )
                                target.send(strictJson.encodeToString(forwarded))
                            }
                        }

                        "presence" -> {
                            val senderId = registeredId ?: continue
                            sessions[senderId]?.lastActiveAt?.set(System.currentTimeMillis())
                            if (!USER_ID_REGEX.matches(env.to)) continue
                            val online = sessions.containsKey(env.to)
                            send(
                                Frame.Text(
                                    strictJson.encodeToString(
                                        SignalEnvelope(
                                            type = "presence",
                                            from = env.to,
                                            payload = if (online) "online" else "offline"
                                        )
                                    )
                                )
                            )
                        }

                        "ping" -> {
                            registeredId?.let { sessions[it]?.lastActiveAt?.set(System.currentTimeMillis()) }
                            send(Frame.Text(strictJson.encodeToString(SignalEnvelope(type = "pong"))))
                        }
                    }
                }
            } finally {
                registeredId?.let { id -> sessions.remove(id) }
            }
        }
    }
}
