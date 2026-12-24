package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * All queries strictly use Room compile-time verified parameterized SQL with bound parameters.
 * Zero string concatenation, zero interpolation, zero @RawQuery operations.
 */

@Dao
interface IdentityDao {
    @Query("SELECT * FROM local_identity WHERE singletonId = 1 LIMIT 1")
    fun observeIdentity(): Flow<LocalIdentityEntity?>

    @Query("SELECT * FROM local_identity WHERE singletonId = 1 LIMIT 1")
    suspend fun getIdentity(): LocalIdentityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIdentity(identity: LocalIdentityEntity)

    @Query("UPDATE local_identity SET displayName = :displayName, avatarVaultFile = :avatarVaultFile WHERE singletonId = 1")
    suspend fun updateProfile(displayName: String, avatarVaultFile: String?)

    @Query("UPDATE local_identity SET pinHashBase64 = :hash, pinSaltBase64 = :salt, pinIterations = :iterations WHERE singletonId = 1")
    suspend fun updatePin(hash: String, salt: String, iterations: Int)

    @Query("UPDATE local_identity SET biometricEnabled = :enabled WHERE singletonId = 1")
    suspend fun setBiometricEnabled(enabled: Boolean)

    @Query("UPDATE local_identity SET autoLockSeconds = :seconds WHERE singletonId = 1")
    suspend fun setAutoLockSeconds(seconds: Int)

    @Query("DELETE FROM local_identity")
    suspend fun clearIdentity()
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY isPinned DESC, displayName ASC")
    fun observeAllContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE trustState = :trustState ORDER BY displayName ASC")
    fun observeByTrustState(trustState: String): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE peerId = :peerId LIMIT 1")
    fun observeContact(peerId: String): Flow<ContactEntity?>

    @Query("SELECT * FROM contacts WHERE peerId = :peerId LIMIT 1")
    suspend fun getContact(peerId: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: ContactEntity)

    @Query("UPDATE contacts SET trustState = :trustState, isBlocked = :isBlocked WHERE peerId = :peerId")
    suspend fun updateTrustState(peerId: String, trustState: String, isBlocked: Boolean)

    @Query("UPDATE contacts SET isVerified = :verified WHERE peerId = :peerId")
    suspend fun setVerified(peerId: String, verified: Boolean)

    @Query("UPDATE contacts SET isOnline = :online, lastSeenAt = :lastSeenAt WHERE peerId = :peerId")
    suspend fun updatePresence(peerId: String, online: Boolean, lastSeenAt: Long)

    @Query("UPDATE contacts SET previousPublicKeySpki = publicKeySpki, publicKeySpki = :newPubKey, keyFingerprint = :newFingerprint, keyChangedAt = :changedAt, isVerified = 0 WHERE peerId = :peerId")
    suspend fun recordKeyChange(peerId: String, newPubKey: String, newFingerprint: String, changedAt: Long)

    @Query("UPDATE contacts SET isPinned = :pinned WHERE peerId = :peerId")
    suspend fun setPinned(peerId: String, pinned: Boolean)

    @Query("UPDATE contacts SET isArchived = :archived WHERE peerId = :peerId")
    suspend fun setArchived(peerId: String, archived: Boolean)

    @Query("UPDATE contacts SET isChatLocked = :locked WHERE peerId = :peerId")
    suspend fun setChatLocked(peerId: String, locked: Boolean)

    @Query("UPDATE contacts SET disappearingSeconds = :seconds WHERE peerId = :peerId")
    suspend fun setDisappearingSeconds(peerId: String, seconds: Int)

    @Query("DELETE FROM contacts WHERE peerId = :peerId")
    suspend fun deleteContact(peerId: String)

    @Query("DELETE FROM contacts")
    suspend fun clearAllContacts()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE isArchived = 0 ORDER BY isPinned DESC, lastMessageTimestamp DESC")
    fun observeActiveConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE isArchived = 1 ORDER BY isPinned DESC, lastMessageTimestamp DESC")
    fun observeArchivedConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    fun observeConversation(conversationId: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    suspend fun getConversation(conversationId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertConversationIfMissing(conversation: ConversationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET lastMessageId = :msgId, lastMessagePreview = :preview, lastMessageType = :type, lastMessageTimestamp = :timestamp WHERE conversationId = :conversationId")
    suspend fun updateLastMessage(conversationId: String, msgId: String?, preview: String, type: String, timestamp: Long)

    @Query("UPDATE conversations SET unreadCount = unreadCount + 1 WHERE conversationId = :conversationId")
    suspend fun incrementUnread(conversationId: String)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE conversationId = :conversationId")
    suspend fun clearUnread(conversationId: String)

    @Query("UPDATE conversations SET isPinned = :pinned WHERE conversationId = :conversationId")
    suspend fun setPinned(conversationId: String, pinned: Boolean)

    @Query("UPDATE conversations SET isArchived = :archived WHERE conversationId = :conversationId")
    suspend fun setArchived(conversationId: String, archived: Boolean)

    @Query("UPDATE conversations SET isLocked = :locked WHERE conversationId = :conversationId")
    suspend fun setLocked(conversationId: String, locked: Boolean)

    @Query("UPDATE conversations SET disappearingSeconds = :seconds WHERE conversationId = :conversationId")
    suspend fun setDisappearingSeconds(conversationId: String, seconds: Int)

    @Query("UPDATE conversations SET draftText = :draft WHERE conversationId = :conversationId")
    suspend fun updateDraft(conversationId: String, draft: String)

    @Query("DELETE FROM conversations WHERE conversationId = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM conversations")
    suspend fun clearAllConversations()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND deletedScope != 'FOR_ME' ORDER BY timestamp ASC LIMIT :limit")
    fun observeMessages(conversationId: String, limit: Int = 200): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND deletedScope != 'FOR_ME' AND bodyText LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT 100")
    fun searchMessagesInConversation(conversationId: String, query: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE deletedScope != 'FOR_ME' AND bodyText LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT 100")
    fun searchAllMessages(query: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE messageId = :messageId LIMIT 1")
    suspend fun getMessage(messageId: String): MessageEntity?

    @Query("SELECT COUNT(*) FROM messages WHERE messageId = :messageId")
    suspend fun exists(messageId: String): Int

    @Query("SELECT * FROM messages WHERE status = 'PENDING_OFFLINE' AND nextRetryAt <= :nowMs ORDER BY timestamp ASC LIMIT 50")
    suspend fun getPendingOfflineMessages(nowMs: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND status = 'PENDING_OFFLINE' ORDER BY timestamp ASC")
    suspend fun getPendingForPeer(conversationId: String): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages")
    fun observeTotalMessageCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE status = 'PENDING_OFFLINE'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(sequenceNumber), 0) FROM messages WHERE conversationId = :conversationId")
    suspend fun getMaxSequence(conversationId: String): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE messageId = :messageId")
    suspend fun updateStatus(messageId: String, status: String)

    @Query("UPDATE messages SET status = 'READ' WHERE conversationId = :conversationId AND senderId != :selfId AND status != 'READ'")
    suspend fun markAllRead(conversationId: String, selfId: String)

    @Query("UPDATE messages SET bodyText = :newBody, isEdited = 1, editedAt = :editedAt WHERE messageId = :messageId")
    suspend fun editMessage(messageId: String, newBody: String, editedAt: Long)

    @Query("UPDATE messages SET reactionsJson = :reactionsJson WHERE messageId = :messageId")
    suspend fun updateReactions(messageId: String, reactionsJson: String)

    @Query("UPDATE messages SET deletedScope = :scope, bodyText = CASE WHEN :scope = 'FOR_EVERYONE' THEN '' ELSE bodyText END WHERE messageId = :messageId")
    suspend fun updateDeletedScope(messageId: String, scope: String)

    @Query("UPDATE messages SET retryCount = :retryCount, nextRetryAt = :nextRetryAt WHERE messageId = :messageId")
    suspend fun updateRetrySchedule(messageId: String, retryCount: Int, nextRetryAt: Long)

    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt <= :nowMs")
    suspend fun deleteExpiredMessages(nowMs: Long): Int

    @Query("DELETE FROM messages WHERE timestamp < :olderThanMs")
    suspend fun deleteMessagesOlderThan(olderThanMs: Long): Int

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteAllForConversation(conversationId: String)

    @Query("DELETE FROM messages")
    suspend fun clearAllMessages()
}

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_attachments WHERE conversationId = :conversationId ORDER BY createdAt DESC")
    fun observeForConversation(conversationId: String): Flow<List<MediaAttachmentEntity>>

    @Query("SELECT * FROM media_attachments ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaAttachmentEntity>>

    @Query("SELECT * FROM media_attachments WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getMedia(mediaId: String): MediaAttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedia(media: MediaAttachmentEntity)

    @Query("UPDATE media_attachments SET transferState = :state, bytesTransferred = :bytesTransferred WHERE mediaId = :mediaId")
    suspend fun updateTransferProgress(mediaId: String, state: String, bytesTransferred: Long)

    @Query("DELETE FROM media_attachments WHERE mediaId = :mediaId")
    suspend fun deleteMedia(mediaId: String)

    @Query("DELETE FROM media_attachments")
    suspend fun clearAllMedia()
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY startedAt DESC LIMIT 200")
    fun observeCallLogs(): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(entry: CallLogEntity)

    @Query("DELETE FROM call_logs WHERE callId = :callId")
    suspend fun deleteCallLog(callId: String)

    @Query("DELETE FROM call_logs")
    suspend fun clearAllCallLogs()
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM security_audit_events ORDER BY timestamp DESC LIMIT 50")
    fun observeRecentEvents(): Flow<List<SecurityAuditEventEntity>>

    @Insert
    suspend fun insertEvent(event: SecurityAuditEventEntity)

    @Query("DELETE FROM security_audit_events")
    suspend fun clearAllEvents()
}
