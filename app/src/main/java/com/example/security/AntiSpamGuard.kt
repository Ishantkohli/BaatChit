package com.example.security

import java.util.concurrent.ConcurrentHashMap

/**
 * Client-side sliding-window anti-spam guard protecting users and Firestore quotas
 * from flooding, repeated duplicate bursts, and oversized payloads.
 */
object AntiSpamGuard {
    private const val WINDOW_MS = 5_000L
    private const val MAX_MESSAGES_PER_WINDOW = 6
    private const val DUPLICATE_COOLDOWN_MS = 2_500L
    private const val MAX_MESSAGE_LENGTH = 4_000
    const val EDIT_WINDOW_MS = 20L * 60L * 1000L // 20 minutes

    private val sendTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val lastBody = ConcurrentHashMap<String, Pair<String, Long>>()

    sealed interface CheckResult {
        data object Allowed : CheckResult
        data class Blocked(val reason: String) : CheckResult
    }

    @Synchronized
    fun checkOutgoing(conversationId: String, text: String, nowMs: Long = System.currentTimeMillis()): CheckResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return CheckResult.Blocked("Message cannot be empty.")
        if (trimmed.length > MAX_MESSAGE_LENGTH) {
            return CheckResult.Blocked("Message exceeds $MAX_MESSAGE_LENGTH characters.")
        }

        val deque = sendTimestamps.getOrPut(conversationId) { ArrayDeque() }
        while (deque.isNotEmpty() && nowMs - deque.first() > WINDOW_MS) {
            deque.removeFirst()
        }
        if (deque.size >= MAX_MESSAGES_PER_WINDOW) {
            return CheckResult.Blocked("Anti-spam: please wait a few seconds before sending more messages.")
        }

        val prev = lastBody[conversationId]
        if (prev != null && prev.first == trimmed && nowMs - prev.second < DUPLICATE_COOLDOWN_MS) {
            return CheckResult.Blocked("Anti-spam: duplicate message sent too quickly.")
        }

        deque.addLast(nowMs)
        lastBody[conversationId] = trimmed to nowMs
        return CheckResult.Allowed
    }

    fun canEditMessage(sentAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (sentAtMs <= 0L) return false
        return (nowMs - sentAtMs) in 0..EDIT_WINDOW_MS
    }

    fun remainingEditMinutes(sentAtMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
        val remMs = (EDIT_WINDOW_MS - (nowMs - sentAtMs)).coerceAtLeast(0L)
        return ((remMs + 59_999L) / 60_000L).toInt()
    }
}
