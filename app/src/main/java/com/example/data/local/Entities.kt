package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "local_identity")
data class LocalIdentityEntity(
    @PrimaryKey val singletonId: Int = 1,
    val userId: String,
    val displayName: String,
    val avatarVaultFile: String? = null,
    val publicKeySpki: String,
    val keyFingerprint: String,
    val keyCreatedAt: Long,
    val pinHashBase64: String,
    val pinSaltBase64: String,
    val pinIterations: Int,
    val biometricEnabled: Boolean = false,
    val autoLockSeconds: Int = 60,
    val onboardingComplete: Boolean = true
)

@Entity(
    tableName = "contacts",
    indices = [
        Index(value = ["trustState"]),
        Index(value = ["isPinned"]),
        Index(value = ["isArchived"])
    ]
)
data class ContactEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val avatarVaultFile: String? = null,
    val publicKeySpki: String,
    val keyFingerprint: String,
    val previousPublicKeySpki: String? = null,
    val keyChangedAt: Long? = null,
    val isVerified: Boolean = false,
    val isBlocked: Boolean = false,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isChatLocked: Boolean = false,
    val disappearingSeconds: Int = 0,
    val trustState: String = TRUST_ACCEPTED, // PENDING_IN, PENDING_OUT, ACCEPTED, BLOCKED
    val lastSeenAt: Long = 0L,
    val isOnline: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val TRUST_PENDING_IN = "PENDING_IN"
        const val TRUST_PENDING_OUT = "PENDING_OUT"
        const val TRUST_ACCEPTED = "ACCEPTED"
        const val TRUST_BLOCKED = "BLOCKED"
    }
}

@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["isArchived", "isPinned", "lastMessageTimestamp"]),
        Index(value = ["peerId"], unique = true)
    ]
)
data class ConversationEntity(
    @PrimaryKey val conversationId: String, // Equals peerId for 1:1
    val peerId: String,
    val lastMessageId: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageType: String = "TEXT",
    val lastMessageTimestamp: Long = 0L,
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isLocked: Boolean = false,
    val disappearingSeconds: Int = 0,
    val draftText: String = ""
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["conversationId"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["conversationId", "timestamp"]),
        Index(value = ["status"]),
        Index(value = ["expiresAt"]),
        Index(value = ["senderId"])
    ]
)
data class MessageEntity(
    @PrimaryKey val messageId: String, // UUIDv4 prevents duplicates
    val conversationId: String,
    val senderId: String,
    val recipientId: String,
    val type: String, // TEXT, VOICE, IMAGE, VIDEO, DOCUMENT, SYSTEM
    val bodyText: String,
    val mediaRefId: String? = null,
    val replyToMessageId: String? = null,
    val replyPreviewText: String? = null,
    val reactionsJson: String = "{}", // Strictly validated JSON map emoji -> list of senderIds
    val status: String, // PENDING_OFFLINE, SENT, DELIVERED, READ, FAILED
    val isEdited: Boolean = false,
    val editedAt: Long? = null,
    val deletedScope: String = DELETED_NONE, // NONE, FOR_ME, FOR_EVERYONE
    val expiresAt: Long? = null,
    val nonce: String,
    val sequenceNumber: Long,
    val timestamp: Long,
    val retryCount: Int = 0,
    val nextRetryAt: Long = 0L
) {
    companion object {
        const val STATUS_PENDING_OFFLINE = "PENDING_OFFLINE"
        const val STATUS_SENT = "SENT"
        const val STATUS_DELIVERED = "DELIVERED"
        const val STATUS_READ = "READ"
        const val STATUS_FAILED = "FAILED"

        const val TYPE_TEXT = "TEXT"
        const val TYPE_VOICE = "VOICE"
        const val TYPE_IMAGE = "IMAGE"
        const val TYPE_VIDEO = "VIDEO"
        const val TYPE_DOCUMENT = "DOCUMENT"
        const val TYPE_SYSTEM = "SYSTEM"

        const val DELETED_NONE = "NONE"
        const val DELETED_FOR_ME = "FOR_ME"
        const val DELETED_FOR_EVERYONE = "FOR_EVERYONE"
    }
}

@Entity(
    tableName = "media_attachments",
    indices = [
        Index(value = ["conversationId"]),
        Index(value = ["messageId"])
    ]
)
data class MediaAttachmentEntity(
    @PrimaryKey val mediaId: String,
    val messageId: String,
    val conversationId: String,
    val mimeType: String,
    val originalDisplayName: String,
    val encryptedFileName: String, // Random UUID inside filesDir/vault/
    val byteSize: Long,
    val durationMs: Long = 0L,
    val sha256Digest: String,
    val transferState: String = "COMPLETE", // PENDING, TRANSFERRING, COMPLETE, FAILED
    val bytesTransferred: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "call_logs",
    indices = [Index(value = ["startedAt"]), Index(value = ["peerId"])]
)
data class CallLogEntity(
    @PrimaryKey val callId: String,
    val peerId: String,
    val peerDisplayName: String,
    val direction: String, // INCOMING, OUTGOING
    val outcome: String, // COMPLETED, MISSED, DECLINED, FAILED
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Int,
    val usedTurnRelay: Boolean = false,
    val avgQuality: String = "GOOD" // EXCELLENT, GOOD, FAIR, POOR
)

@Entity(
    tableName = "security_audit_events",
    indices = [Index(value = ["timestamp"])]
)
data class SecurityAuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // KEY_EVENT, LOCK_EVENT, BACKUP_EVENT, WIPE_EVENT, NETWORK_EVENT
    val summary: String,
    val severity: String = "INFO", // INFO, WARNING, CRITICAL
    val timestamp: Long = System.currentTimeMillis()
)
