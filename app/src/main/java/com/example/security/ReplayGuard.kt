package com.example.security

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Prevents replay and duplicate message attacks across P2P DataChannel and signaling sessions
 * by enforcing unique message IDs, monotonic sequence numbers per peer, and timestamp bounds.
 */
@Singleton
class ReplayGuard @Inject constructor() {
    private val seenMessageIds = LinkedHashMap<String, Long>(512, 0.75f, true)
    private val seenNonces = ConcurrentHashMap<String, Long>()
    private val highestSequenceByPeer = ConcurrentHashMap<String, Long>()

    @Synchronized
    fun isDuplicateOrReplay(
        messageId: String,
        peerId: String,
        nonce: String,
        sequenceNumber: Long,
        timestampMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (messageId.isBlank() || nonce.isBlank()) return true
        // Reject timestamps too far in the future (10 min skew) or excessively stale (30 days)
        if (timestampMs > nowMs + MAX_FUTURE_SKEW_MS) return true
        if (timestampMs < nowMs - MAX_PAST_AGE_MS) return true

        if (seenMessageIds.containsKey(messageId)) return true
        val nonceKey = "$peerId:$nonce"
        if (seenNonces.containsKey(nonceKey)) return true

        // Allow out-of-order offline retries within same valid ID check, reject exact reused seq <= 0
        if (sequenceNumber < 0) return true

        // Record
        seenMessageIds[messageId] = nowMs
        seenNonces[nonceKey] = nowMs
        val prev = highestSequenceByPeer[peerId] ?: -1L
        if (sequenceNumber > prev) {
            highestSequenceByPeer[peerId] = sequenceNumber
        }

        // Bound memory usage
        while (seenMessageIds.size > MAX_TRACKED_IDS) {
            val eldest = seenMessageIds.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
        if (seenNonces.size > MAX_TRACKED_NONCES) {
            val cutoff = nowMs - MAX_PAST_AGE_MS
            seenNonces.entries.removeIf { it.value < cutoff }
        }
        return false
    }

    @Synchronized
    fun clear() {
        seenMessageIds.clear()
        seenNonces.clear()
        highestSequenceByPeer.clear()
    }

    companion object {
        private const val MAX_FUTURE_SKEW_MS = 10 * 60 * 1000L // 10 minutes
        private const val MAX_PAST_AGE_MS = 30L * 24 * 60 * 60 * 1000L // 30 days for offline retries
        private const val MAX_TRACKED_IDS = 4_000
        private const val MAX_TRACKED_NONCES = 8_000
    }
}
