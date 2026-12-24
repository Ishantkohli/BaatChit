package com.example.security

import java.io.File
import java.net.URI

/**
 * Treats all incoming P2P, signaling, deep-link, and file inputs as untrusted.
 * Validates identifiers, payload sizes, URLs, MIME types, and confines file paths.
 */
object PayloadValidator {
    private val USER_ID_REGEX = Regex("^DG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$")
    private val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val SAFE_FILENAME_CHARS = Regex("[^a-zA-Z0-9._-]")

    const val MAX_TEXT_MESSAGE_BYTES = 64 * 1024 // 64 KB
    const val MAX_DISPLAY_NAME_LENGTH = 48
    const val MAX_SIGNALING_FRAME_BYTES = 128 * 1024 // 128 KB
    const val MAX_FILE_TRANSFER_BYTES = 50L * 1024 * 1024 // 50 MB
    const val MAX_REACTIONS_COUNT = 24

    val ALLOWED_MESSAGE_TYPES = setOf("TEXT", "VOICE", "IMAGE", "VIDEO", "DOCUMENT", "SYSTEM")

    val ALLOWED_MIME_TYPES = setOf(
        "image/jpeg", "image/png", "image/webp", "image/gif",
        "video/mp4", "video/webm",
        "audio/mp4", "audio/m4a", "audio/ogg", "audio/aac", "audio/wav",
        "application/pdf", "text/plain", "application/zip",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/octet-stream"
    )

    fun isValidUserId(userId: String): Boolean = USER_ID_REGEX.matches(userId.trim())

    fun isValidUuid(id: String): Boolean = UUID_REGEX.matches(id.trim())

    fun isValidDisplayName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed.length <= MAX_DISPLAY_NAME_LENGTH &&
            trimmed.none { it.isISOControl() }
    }

    fun sanitizeDisplayName(name: String): String =
        name.trim().filter { !it.isISOControl() }.take(MAX_DISPLAY_NAME_LENGTH).ifEmpty { "BaatChit User" }

    fun isValidTextPayload(text: String): Boolean =
        text.toByteArray(Charsets.UTF_8).size <= MAX_TEXT_MESSAGE_BYTES

    fun isValidMessageType(type: String): Boolean = type in ALLOWED_MESSAGE_TYPES

    fun isValidMimeType(mime: String?): Boolean {
        if (mime.isNullOrBlank()) return false
        return mime.lowercase() in ALLOWED_MIME_TYPES
    }

    /** Strips directory components, traversal tokens, and control characters from filenames. */
    fun sanitizeFileName(rawName: String): String {
        val stripped = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "")
            .filter { !it.isISOControl() }
        val cleaned = SAFE_FILENAME_CHARS.replace(stripped, "_").trim('_', '.')
        return cleaned.take(96).ifEmpty { "attachment.bin" }
    }

    /** Ensures resolved file stays strictly inside [baseDir] (canonical path boundary check). */
    fun resolveConfinedFile(baseDir: File, fileName: String): File {
        require(!fileName.contains("..") && !fileName.contains('/') && !fileName.contains('\\')) {
            "Invalid file name"
        }
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, fileName).canonicalFile
        require(target.path.startsWith(baseCanonical.path + File.separator)) {
            "Path escapes confined vault directory"
        }
        return target
    }

    /** Validates signaling server URL strictly (prefers WSS; WS only allowed for explicit LAN opt-in). */
    fun isValidSignalingUrl(url: String, allowInsecureLocal: Boolean = false): Boolean {
        return try {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host ?: return false
            if (host.isBlank()) return false
            when (scheme) {
                "wss" -> true
                "ws" -> allowInsecureLocal && isPrivateOrLoopbackHost(host)
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isValidIceServerUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("stun:") ||
            trimmed.startsWith("stuns:") ||
            trimmed.startsWith("turn:") ||
            trimmed.startsWith("turns:")
    }

    /** Parses digichat://invite?id=...&pk=...&name=... securely with strict validation. */
    fun parseInviteLink(raw: String): ParsedInvite? {
        return try {
            val trimmed = raw.trim()
            val uri = URI(trimmed)
            if (!uri.scheme.equals("digichat", ignoreCase = true) ||
                !uri.host.equals("invite", ignoreCase = true)
            ) return null

            val params = uri.rawQuery?.split("&")?.mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null
                else {
                    val key = java.net.URLDecoder.decode(part.substring(0, eq), "UTF-8")
                    val value = java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8")
                    key to value
                }
            }?.toMap() ?: return null

            val id = params["id"]?.uppercase() ?: return null
            val pk = params["pk"] ?: return null
            val name = sanitizeDisplayName(params["name"] ?: "Peer")
            if (!isValidUserId(id)) return null
            if (pk.length !in 40..512) return null
            // Verify key decodes properly as EC public key
            CryptoEngine.decodePublicKey(pk)
            ParsedInvite(userId = id, publicKeySpki = pk, displayName = name)
        } catch (_: Exception) {
            null
        }
    }

    fun buildInviteLink(userId: String, publicKeySpki: String, displayName: String): String {
        val encId = java.net.URLEncoder.encode(userId, "UTF-8")
        val encPk = java.net.URLEncoder.encode(publicKeySpki, "UTF-8")
        val encName = java.net.URLEncoder.encode(sanitizeDisplayName(displayName), "UTF-8")
        return "digichat://invite?id=$encId&pk=$encPk&name=$encName"
    }

    private fun isPrivateOrLoopbackHost(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "localhost" ||
            lower == "127.0.0.1" ||
            lower == "10.0.2.2" ||
            lower.startsWith("192.168.") ||
            lower.startsWith("10.")
    }

    data class ParsedInvite(
        val userId: String,
        val publicKeySpki: String,
        val displayName: String
    )
}
