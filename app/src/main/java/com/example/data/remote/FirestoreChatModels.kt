package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class RetentionOption(val days: Int, val label: String, val subtitle: String) {
    DAYS_15(15, "15 Days", "Maximum privacy"),
    DAYS_30(30, "30 Days", "Recommended"),
    DAYS_45(45, "45 Days", "Extended history"),
    DAYS_60(60, "60 Days", "Maximum retention");

    companion object {
        const val DEFAULT_DAYS = 30
        val ALLOWED_DAYS = listOf(15, 30, 45, 60)

        fun fromDays(days: Int): RetentionOption =
            entries.firstOrNull { it.days == days } ?: DAYS_30
    }
}

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val baatChitId: String = "",
    val displayName: String = "",
    val publicKeySpki: String = "",
    val keyFingerprint: String = "",
    val mood: String = "open_to_chat",
    val ringStyle: String = "aurora",
    val avatarPreset: String = "initials",
    val bio: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val baatChitId: String = "",
    val displayName: String = "",
    val publicKeySpki: String = "",
    val keyFingerprint: String = "",
    val mood: String = "open_to_chat",
    val ringStyle: String = "aurora",
    val avatarPreset: String = "initials",
    val bio: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudConversation(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberPublicKeys: Map<String, String> = emptyMap(),
    val retentionDays: Long = RetentionOption.DEFAULT_DAYS.toLong(),
    val retentionUpdatedByUid: String = "",
    val retentionUpdatedByName: String = "",
    @ServerTimestamp val retentionUpdatedAt: Timestamp? = null,
    val lastMessagePreview: String = "",
    val lastMessageType: String = "TEXT",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isSelfChat(myUid: String): Boolean =
        memberUids.size == 1 && memberUids.firstOrNull() == myUid

    fun peerUid(myUid: String): String =
        if (isSelfChat(myUid)) myUid else memberUids.firstOrNull { it != myUid } ?: myUid

    fun peerDisplayName(myUid: String): String {
        if (isSelfChat(myUid)) return "Notes to Self"
        val other = peerUid(myUid)
        return memberNames[other]?.takeIf { it.isNotBlank() } ?: other.take(10)
    }

    fun peerPublicKey(myUid: String): String {
        val other = peerUid(myUid)
        return memberPublicKeys[other] ?: ""
    }

    fun retentionDaysInt(): Int = retentionDays.toInt().let {
        if (it in RetentionOption.ALLOWED_DAYS) it else RetentionOption.DEFAULT_DAYS
    }
}

@Keep
@IgnoreExtraProperties
data class CloudMessage(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val senderName: String = "",
    val recipientUid: String = "",
    val type: String = "TEXT",
    val encryptedBody: String = "",
    val bodyIv: String = "",
    val encrypted: Boolean = false,
    val retentionDays: Long = RetentionOption.DEFAULT_DAYS.toLong(),
    val sentAtMs: Long = 0L,
    val expiresAtMs: Long = 0L,
    val status: String = "SENT",
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val edited: Boolean = false,
    val deletedForAll: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
