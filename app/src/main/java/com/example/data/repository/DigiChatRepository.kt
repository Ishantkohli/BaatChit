package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.local.AppPreferences
import com.example.data.local.AppPreferencesStore
import com.example.data.local.AuditDao
import com.example.data.local.CallLogDao
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactDao
import com.example.data.local.ContactEntity
import com.example.data.local.ConversationDao
import com.example.data.local.ConversationEntity
import com.example.data.local.DigiChatDatabase
import com.example.data.local.IdentityDao
import com.example.data.local.LocalIdentityEntity
import com.example.data.local.MediaAttachmentEntity
import com.example.data.local.MediaDao
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.SecurityAuditEventEntity
import com.example.security.CryptoEngine
import com.example.security.EncryptedMediaVault
import com.example.security.KeystoreManager
import com.example.security.PayloadValidator
import com.example.security.ReplayGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DigiChatRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: DigiChatDatabase,
    private val identityDao: IdentityDao,
    private val contactDao: ContactDao,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val mediaDao: MediaDao,
    private val callLogDao: CallLogDao,
    private val auditDao: AuditDao,
    private val preferencesStore: AppPreferencesStore,
    private val keystoreManager: KeystoreManager,
    private val mediaVault: EncryptedMediaVault,
    private val replayGuard: ReplayGuard,
    private val json: Json
) {
    val identity: Flow<LocalIdentityEntity?> = identityDao.observeIdentity()
    val preferences: Flow<AppPreferences> = preferencesStore.preferences
    val contacts: Flow<List<ContactEntity>> = contactDao.observeAllContacts()
    val pendingIncomingContacts: Flow<List<ContactEntity>> =
        contactDao.observeByTrustState(ContactEntity.TRUST_PENDING_IN)
    val activeConversations: Flow<List<ConversationEntity>> =
        conversationDao.observeActiveConversations()
    val archivedConversations: Flow<List<ConversationEntity>> =
        conversationDao.observeArchivedConversations()
    val allMedia: Flow<List<MediaAttachmentEntity>> = mediaDao.observeAll()
    val callLogs: Flow<List<CallLogEntity>> = callLogDao.observeCallLogs()
    val auditEvents: Flow<List<SecurityAuditEventEntity>> = auditDao.observeRecentEvents()
    val totalMessageCount: Flow<Int> = messageDao.observeTotalMessageCount()
    val pendingOfflineCount: Flow<Int> = messageDao.observePendingCount()

    suspend fun getIdentity(): LocalIdentityEntity? = identityDao.getIdentity()

    suspend fun createIdentity(
        displayName: String,
        pin: String,
        enableBiometric: Boolean,
        avatarUri: Uri?
    ): LocalIdentityEntity = withContext(Dispatchers.IO) {
        val cleanName = PayloadValidator.sanitizeDisplayName(displayName)
        require(pin.length in 4..8 && pin.all { it.isDigit() }) { "PIN must be 4 to 8 digits" }

        val userId = CryptoEngine.generateUserId()
        val keyPair = CryptoEngine.generateIdentityKeyPair()
        val pubSpki = CryptoEngine.encodePublicKey(keyPair.public)
        val privPkcs8 = CryptoEngine.encodePrivateKey(keyPair.private)
        keystoreManager.storeWrappedPrivateKey(privPkcs8)
        privPkcs8.fill(0)

        val salt = CryptoEngine.generateRandomBytes(16)
        val hash = CryptoEngine.hashPin(pin, salt, CryptoEngine.DEFAULT_PBKDF2_ITERATIONS)

        val avatarFile = avatarUri?.let {
            runCatching { mediaVault.storeEncryptedFromUri(it, compressImage = true).encryptedFileName }.getOrNull()
        }

        val entity = LocalIdentityEntity(
            userId = userId,
            displayName = cleanName,
            avatarVaultFile = avatarFile,
            publicKeySpki = pubSpki,
            keyFingerprint = CryptoEngine.computeKeyFingerprint(pubSpki),
            keyCreatedAt = System.currentTimeMillis(),
            pinHashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
            pinSaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            pinIterations = CryptoEngine.DEFAULT_PBKDF2_ITERATIONS,
            biometricEnabled = enableBiometric,
            autoLockSeconds = 60,
            onboardingComplete = true
        )
        identityDao.upsertIdentity(entity)
        logAudit("KEY_EVENT", "Generated new EC P-256 device identity key pair", "INFO")
        logAudit("LOCK_EVENT", "Mandatory app lock PIN configured", "INFO")
        entity
    }

    suspend fun verifyPin(pin: String): Boolean = withContext(Dispatchers.IO) {
        val id = identityDao.getIdentity() ?: return@withContext false
        val salt = Base64.decode(id.pinSaltBase64, Base64.NO_WRAP)
        val expectedHash = Base64.decode(id.pinHashBase64, Base64.NO_WRAP)
        CryptoEngine.verifyPin(pin, salt, expectedHash, id.pinIterations)
    }

    suspend fun updatePin(newPin: String) = withContext(Dispatchers.IO) {
        require(newPin.length in 4..8 && newPin.all { it.isDigit() }) { "PIN must be 4 to 8 digits" }
        val salt = CryptoEngine.generateRandomBytes(16)
        val hash = CryptoEngine.hashPin(newPin, salt, CryptoEngine.DEFAULT_PBKDF2_ITERATIONS)
        identityDao.updatePin(
            hash = Base64.encodeToString(hash, Base64.NO_WRAP),
            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
            iterations = CryptoEngine.DEFAULT_PBKDF2_ITERATIONS
        )
        logAudit("LOCK_EVENT", "App lock PIN changed", "INFO")
    }

    suspend fun updateProfile(displayName: String, newAvatarUri: Uri? = null, clearAvatar: Boolean = false) {
        val current = identityDao.getIdentity() ?: return
        val cleanName = PayloadValidator.sanitizeDisplayName(displayName)
        val avatarFile = when {
            clearAvatar -> {
                current.avatarVaultFile?.let { mediaVault.deleteBlob(it) }
                null
            }
            newAvatarUri != null -> {
                current.avatarVaultFile?.let { mediaVault.deleteBlob(it) }
                mediaVault.storeEncryptedFromUri(newAvatarUri, compressImage = true).encryptedFileName
            }
            else -> current.avatarVaultFile
        }
        identityDao.updateProfile(cleanName, avatarFile)
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        identityDao.setBiometricEnabled(enabled)
        logAudit("LOCK_EVENT", if (enabled) "Biometric unlock enabled" else "Biometric unlock disabled", "INFO")
    }

    suspend fun setAutoLockSeconds(seconds: Int) = identityDao.setAutoLockSeconds(seconds)

    fun observeContact(peerId: String): Flow<ContactEntity?> = contactDao.observeContact(peerId)
    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        conversationDao.observeConversation(conversationId)
    fun observeMessages(conversationId: String, limit: Int = 200): Flow<List<MessageEntity>> =
        messageDao.observeMessages(conversationId, limit)
    fun searchMessagesInConversation(conversationId: String, query: String): Flow<List<MessageEntity>> =
        messageDao.searchMessagesInConversation(conversationId, query)
    fun searchAllMessages(query: String): Flow<List<MessageEntity>> =
        messageDao.searchAllMessages(query)
    fun observeMediaForConversation(conversationId: String): Flow<List<MediaAttachmentEntity>> =
        mediaDao.observeForConversation(conversationId)

    suspend fun addOrRequestContact(
        peerId: String,
        displayName: String,
        publicKeySpki: String,
        trustState: String
    ): ContactEntity {
        val normalizedId = peerId.trim().uppercase()
        require(PayloadValidator.isValidUserId(normalizedId)) { "Invalid BaatChit ID format" }
        val cleanName = PayloadValidator.sanitizeDisplayName(displayName)
        val validKeySpki = if (publicKeySpki.isNotBlank()) {
            CryptoEngine.decodePublicKey(publicKeySpki) // Validate valid EC SPKI key
            publicKeySpki
        } else {
            // Allow manual pending ID request before peer replies with public key during handshake
            ""
        }
        val fingerprint = if (validKeySpki.isNotEmpty()) CryptoEngine.computeKeyFingerprint(validKeySpki) else "Pending key exchange"
        val existing = contactDao.getContact(normalizedId)
        if (existing != null && existing.publicKeySpki.isNotEmpty() &&
            validKeySpki.isNotEmpty() && existing.publicKeySpki != validKeySpki
        ) {
            // Security key-change detection!
            contactDao.recordKeyChange(normalizedId, validKeySpki, fingerprint, System.currentTimeMillis())
            logAudit("KEY_EVENT", "Identity key changed for $cleanName — verification reset", "WARNING")
            return contactDao.getContact(normalizedId)!!
        }

        val contact = ContactEntity(
            peerId = normalizedId,
            displayName = cleanName,
            publicKeySpki = validKeySpki.ifEmpty { existing?.publicKeySpki ?: "" },
            keyFingerprint = if (validKeySpki.isNotEmpty()) fingerprint else existing?.keyFingerprint ?: fingerprint,
            trustState = existing?.trustState?.takeIf { it == ContactEntity.TRUST_BLOCKED } ?: trustState,
            isVerified = existing?.isVerified ?: false,
            isBlocked = existing?.isBlocked ?: false,
            isPinned = existing?.isPinned ?: false,
            isArchived = existing?.isArchived ?: false
        )
        contactDao.upsertContact(contact)
        if (trustState == ContactEntity.TRUST_ACCEPTED) {
            conversationDao.insertConversationIfMissing(
                ConversationEntity(
                    conversationId = normalizedId,
                    peerId = normalizedId,
                    lastMessagePreview = "Direct encrypted chat ready",
                    lastMessageType = MessageEntity.TYPE_SYSTEM,
                    lastMessageTimestamp = System.currentTimeMillis()
                )
            )
        }
        return contact
    }

    suspend fun acceptContact(peerId: String) {
        val contact = contactDao.getContact(peerId) ?: return
        contactDao.updateTrustState(peerId, ContactEntity.TRUST_ACCEPTED, isBlocked = false)
        conversationDao.insertConversationIfMissing(
            ConversationEntity(
                conversationId = peerId,
                peerId = peerId,
                lastMessagePreview = "Accepted · End-to-end encrypted",
                lastMessageType = MessageEntity.TYPE_SYSTEM,
                lastMessageTimestamp = System.currentTimeMillis()
            )
        )
        logAudit("KEY_EVENT", "Accepted contact ${contact.displayName}", "INFO")
    }

    suspend fun setContactBlocked(peerId: String, blocked: Boolean) {
        val trust = if (blocked) ContactEntity.TRUST_BLOCKED else ContactEntity.TRUST_ACCEPTED
        contactDao.updateTrustState(peerId, trust, isBlocked = blocked)
        logAudit("KEY_EVENT", if (blocked) "Blocked peer $peerId" else "Unblocked peer $peerId", "INFO")
    }

    suspend fun setContactVerified(peerId: String, verified: Boolean) {
        contactDao.setVerified(peerId, verified)
        if (verified) logAudit("KEY_EVENT", "Verified safety number for $peerId", "INFO")
    }

    suspend fun updatePeerPresence(peerId: String, online: Boolean) {
        contactDao.updatePresence(peerId, online, System.currentTimeMillis())
    }

    suspend fun upsertPeerIdentityFromHandshake(
        peerId: String,
        displayName: String,
        publicKeySpki: String
    ): Boolean {
        val normalizedId = peerId.trim().uppercase()
        if (!PayloadValidator.isValidUserId(normalizedId)) return false
        val existing = contactDao.getContact(normalizedId)
        if (existing?.isBlocked == true) return false

        val cleanName = if (displayName.isNotBlank()) {
            PayloadValidator.sanitizeDisplayName(displayName)
        } else {
            existing?.displayName ?: normalizedId
        }
        val validKey = if (publicKeySpki.isNotBlank()) {
            runCatching { CryptoEngine.decodePublicKey(publicKeySpki) }.getOrNull()?.let { publicKeySpki } ?: ""
        } else {
            ""
        }

        if (existing == null) {
            addOrRequestContact(
                peerId = normalizedId,
                displayName = cleanName,
                publicKeySpki = validKey,
                trustState = ContactEntity.TRUST_PENDING_IN
            )
        } else if (validKey.isNotEmpty() && existing.publicKeySpki != validKey) {
            addOrRequestContact(
                peerId = normalizedId,
                displayName = existing.displayName,
                publicKeySpki = validKey,
                trustState = existing.trustState
            )
        }
        return true
    }

    suspend fun setConversationPinned(conversationId: String, pinned: Boolean) {
        conversationDao.setPinned(conversationId, pinned)
        contactDao.setPinned(conversationId, pinned)
    }

    suspend fun setConversationArchived(conversationId: String, archived: Boolean) {
        conversationDao.setArchived(conversationId, archived)
        contactDao.setArchived(conversationId, archived)
    }

    suspend fun setConversationLocked(conversationId: String, locked: Boolean) {
        conversationDao.setLocked(conversationId, locked)
        contactDao.setChatLocked(conversationId, locked)
    }

    suspend fun setDisappearingTimer(conversationId: String, seconds: Int) {
        conversationDao.setDisappearingSeconds(conversationId, seconds)
        contactDao.setDisappearingSeconds(conversationId, seconds)
    }

    suspend fun clearUnread(conversationId: String) = conversationDao.clearUnread(conversationId)

    suspend fun saveDraft(conversationId: String, draft: String) =
        conversationDao.updateDraft(conversationId, draft.take(4096))

    suspend fun queueOutgoingMessage(
        peerId: String,
        type: String,
        bodyText: String,
        mediaRefId: String? = null,
        replyToMessageId: String? = null,
        replyPreviewText: String? = null,
        deliveredImmediately: Boolean = false
    ): MessageEntity {
        val self = identityDao.getIdentity() ?: error("Identity not initialized")
        val conv = conversationDao.getConversation(peerId)
        val disappearingSeconds = conv?.disappearingSeconds ?: 0
        val now = System.currentTimeMillis()
        val expiresAt = if (disappearingSeconds > 0) now + disappearingSeconds * 1000L else null
        val seq = messageDao.getMaxSequence(peerId) + 1L

        val safeBody = bodyText.take(PayloadValidator.MAX_TEXT_MESSAGE_BYTES)
        val message = MessageEntity(
            messageId = UUID.randomUUID().toString(),
            conversationId = peerId,
            senderId = self.userId,
            recipientId = peerId,
            type = if (PayloadValidator.isValidMessageType(type)) type else MessageEntity.TYPE_TEXT,
            bodyText = safeBody,
            mediaRefId = mediaRefId,
            replyToMessageId = replyToMessageId,
            replyPreviewText = replyPreviewText?.take(120),
            status = if (deliveredImmediately) MessageEntity.STATUS_SENT else MessageEntity.STATUS_PENDING_OFFLINE,
            expiresAt = expiresAt,
            nonce = CryptoEngine.generateRandomHex(12),
            sequenceNumber = seq,
            timestamp = now,
            retryCount = 0,
            nextRetryAt = now
        )
        conversationDao.insertConversationIfMissing(ConversationEntity(conversationId = peerId, peerId = peerId))
        messageDao.insertMessage(message)
        conversationDao.updateLastMessage(
            conversationId = peerId,
            msgId = message.messageId,
            preview = previewFor(type, safeBody),
            type = type,
            timestamp = now
        )
        return message
    }

    suspend fun storeIncomingMessage(
        messageId: String,
        senderId: String,
        type: String,
        bodyText: String,
        nonce: String,
        sequenceNumber: Long,
        timestampMs: Long,
        replyToMessageId: String? = null,
        replyPreviewText: String? = null,
        mediaRefId: String? = null,
        isChatOpen: Boolean = false
    ): Boolean {
        val self = identityDao.getIdentity() ?: return false
        if (!PayloadValidator.isValidUuid(messageId)) return false
        if (!PayloadValidator.isValidMessageType(type)) return false
        if (!PayloadValidator.isValidTextPayload(bodyText)) return false

        val contact = contactDao.getContact(senderId) ?: return false
        if (contact.isBlocked) return false

        if (replayGuard.isDuplicateOrReplay(messageId, senderId, nonce, sequenceNumber, timestampMs)) {
            return false
        }
        if (messageDao.exists(messageId) > 0) return false

        val conv = conversationDao.getConversation(senderId)
        val expiresAt = conv?.disappearingSeconds?.takeIf { it > 0 }?.let {
            System.currentTimeMillis() + it * 1000L
        }

        val entity = MessageEntity(
            messageId = messageId,
            conversationId = senderId,
            senderId = senderId,
            recipientId = self.userId,
            type = type,
            bodyText = bodyText, // Stored verbatim via Room bound parameter — SQL injection safe
            mediaRefId = mediaRefId,
            replyToMessageId = replyToMessageId,
            replyPreviewText = replyPreviewText?.take(120),
            status = if (isChatOpen) MessageEntity.STATUS_READ else MessageEntity.STATUS_DELIVERED,
            expiresAt = expiresAt,
            nonce = nonce,
            sequenceNumber = sequenceNumber,
            timestamp = timestampMs
        )
        conversationDao.insertConversationIfMissing(ConversationEntity(conversationId = senderId, peerId = senderId))
        messageDao.insertMessage(entity)
        conversationDao.updateLastMessage(
            conversationId = senderId,
            msgId = messageId,
            preview = previewFor(type, bodyText),
            type = type,
            timestamp = timestampMs
        )
        if (!isChatOpen) {
            conversationDao.incrementUnread(senderId)
        }
        return true
    }

    suspend fun getPendingForPeer(peerId: String): List<MessageEntity> =
        messageDao.getPendingForPeer(peerId)

    suspend fun getPendingOfflineDue(nowMs: Long = System.currentTimeMillis()): List<MessageEntity> =
        messageDao.getPendingOfflineMessages(nowMs)

    suspend fun markMessageStatus(messageId: String, status: String) =
        messageDao.updateStatus(messageId, status)

    suspend fun scheduleRetryWithBackoff(message: MessageEntity) {
        val nextRetry = message.retryCount + 1
        val delayMs = (5_000L * (1L shl nextRetry.coerceAtMost(7))).coerceAtMost(15 * 60_000L)
        messageDao.updateRetrySchedule(message.messageId, nextRetry, System.currentTimeMillis() + delayMs)
    }

    suspend fun markConversationRead(conversationId: String) {
        val self = identityDao.getIdentity() ?: return
        messageDao.markAllRead(conversationId, self.userId)
        conversationDao.clearUnread(conversationId)
    }

    suspend fun editMessage(messageId: String, newBody: String) {
        if (!PayloadValidator.isValidTextPayload(newBody)) return
        messageDao.editMessage(messageId, newBody, System.currentTimeMillis())
    }

    suspend fun toggleReaction(messageId: String, emoji: String, userId: String) {
        val msg = messageDao.getMessage(messageId) ?: return
        val currentMap = parseReactions(msg.reactionsJson).toMutableMap()
        val users = (currentMap[emoji] ?: emptyList()).toMutableList()
        if (users.contains(userId)) users.remove(userId) else users.add(userId)
        if (users.isEmpty()) currentMap.remove(emoji) else currentMap[emoji] = users
        if (currentMap.size > PayloadValidator.MAX_REACTIONS_COUNT) return
        val obj = JsonObject(currentMap.mapValues { (_, list) ->
            JsonArray(list.map { JsonPrimitive(it) })
        })
        messageDao.updateReactions(messageId, obj.toString())
    }

    fun parseReactions(rawJson: String): Map<String, List<String>> {
        return try {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            obj.mapValues { (_, v) ->
                v.jsonArray.map { it.jsonPrimitive.content }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun deleteMessage(messageId: String, forEveryone: Boolean) {
        val scope = if (forEveryone) MessageEntity.DELETED_FOR_EVERYONE else MessageEntity.DELETED_FOR_ME
        messageDao.updateDeletedScope(messageId, scope)
    }

    suspend fun purgeExpiredMessages(): Int =
        messageDao.deleteExpiredMessages(System.currentTimeMillis())

    suspend fun applyAutoDeleteRetention(days: Int): Int {
        if (days <= 0) return 0
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        return messageDao.deleteMessagesOlderThan(cutoff)
    }

    suspend fun saveMediaAttachment(attachment: MediaAttachmentEntity) =
        mediaDao.upsertMedia(attachment)

    suspend fun getMediaAttachment(mediaId: String): MediaAttachmentEntity? =
        mediaDao.getMedia(mediaId)

    suspend fun deleteConversation(conversationId: String) {
        messageDao.deleteAllForConversation(conversationId)
        conversationDao.deleteConversation(conversationId)
    }

    suspend fun insertCallLog(entry: CallLogEntity) = callLogDao.insertCallLog(entry)
    suspend fun deleteCallLog(callId: String) = callLogDao.deleteCallLog(callId)
    suspend fun clearAllCallLogs() = callLogDao.clearAllCallLogs()

    suspend fun logAudit(category: String, summary: String, severity: String = "INFO") {
        auditDao.insertEvent(
            SecurityAuditEventEntity(
                category = category,
                summary = summary.take(180),
                severity = severity,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val dbFile: File = context.getDatabasePath(DigiChatDatabase.DB_NAME)
        val walFile = File(dbFile.path + "-wal")
        val shmFile = File(dbFile.path + "-shm")
        val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)
        val vaultBytes = mediaVault.calculateVaultSizeBytes()
        val vaultCount = mediaVault.countFiles()
        StorageStats(
            databaseBytes = dbBytes,
            encryptedMediaBytes = vaultBytes,
            encryptedMediaCount = vaultCount,
            hardwareBackedKeystore = keystoreManager.hasHardwareBackedKeystore(),
            strongBoxSupported = keystoreManager.hasStrongBoxSupport()
        )
    }

    suspend fun wipeMediaCacheOnly() {
        mediaVault.wipeAll()
        mediaDao.clearAllMedia()
        logAudit("WIPE_EVENT", "Cleared encrypted media cache", "WARNING")
    }

    suspend fun wipeAllLocalDataAndKeys() = withContext(Dispatchers.IO) {
        messageDao.clearAllMessages()
        mediaDao.clearAllMedia()
        conversationDao.clearAllConversations()
        contactDao.clearAllContacts()
        callLogDao.clearAllCallLogs()
        identityDao.clearIdentity()
        auditDao.clearAllEvents()
        mediaVault.wipeAll()
        replayGuard.clear()
        preferencesStore.clearAll()
        keystoreManager.destroyAllKeys()
    }

    suspend fun getPreferencesSnapshot(): AppPreferences = preferencesStore.preferences.first()

    private fun previewFor(type: String, body: String): String = when (type) {
        MessageEntity.TYPE_VOICE -> "Voice message"
        MessageEntity.TYPE_IMAGE -> "Encrypted image"
        MessageEntity.TYPE_VIDEO -> "Encrypted video"
        MessageEntity.TYPE_DOCUMENT -> body.ifBlank { "Encrypted document" }
        else -> body.replace('\n', ' ').take(90)
    }

    data class StorageStats(
        val databaseBytes: Long,
        val encryptedMediaBytes: Long,
        val encryptedMediaCount: Int,
        val hardwareBackedKeystore: Boolean,
        val strongBoxSupported: Boolean
    )
}
