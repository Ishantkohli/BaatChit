package com.example.data.remote

import com.example.security.AntiSpamGuard
import com.example.security.CryptoEngine
import com.example.security.KeystoreManager
import com.example.security.PayloadValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Encrypted Firebase Firestore relay repository for WhatsApp-style cross-network messaging.
 * - Uses the provisioned named database injected from Hilt (R.string.firestore_database_id).
 * - Encrypts message bodies client-side with AES-256-GCM before uploading when peer keys exist.
 * - Applies individual per-message auto-delete timers starting from sentAtMs.
 * - Strictly aligned 1:1 with firestore.rules.
 */
@OptIn(ExperimentalEncodingApi::class)
@Singleton
class FirestoreRelayRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val keystoreManager: KeystoreManager
) {
    private val auth get() = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun deterministicConversationId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA.trim(), uidB.trim()).sorted()
        return "${sorted[0]}_${sorted[1]}".take(128)
    }

    suspend fun registerOrSyncUserProfile(
        baatChitId: String,
        displayName: String,
        publicKeySpki: String,
        keyFingerprint: String,
        mood: String = "open_to_chat",
        ringStyle: String = "aurora",
        avatarPreset: String = "initials",
        bio: String = ""
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = PayloadValidator.sanitizeDisplayName(displayName)
            val cleanBio = bio.trim().take(120)
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val existing = userRef.get().await()
            if (existing.exists()) {
                userRef.update(
                    mapOf(
                        "baatChitId" to baatChitId,
                        "displayName" to cleanName,
                        "publicKeySpki" to publicKeySpki,
                        "keyFingerprint" to keyFingerprint,
                        "mood" to mood.take(40),
                        "ringStyle" to ringStyle.take(40),
                        "avatarPreset" to avatarPreset.take(40),
                        "bio" to cleanBio,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                userRef.set(
                    mapOf(
                        "uid" to uid,
                        "baatChitId" to baatChitId,
                        "displayName" to cleanName,
                        "publicKeySpki" to publicKeySpki,
                        "keyFingerprint" to keyFingerprint,
                        "mood" to mood.take(40),
                        "ringStyle" to ringStyle.take(40),
                        "avatarPreset" to avatarPreset.take(40),
                        "bio" to cleanBio,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            if (PayloadValidator.isValidUserId(baatChitId)) {
                val dirRef = db.collection("baatchit_ids").document(baatChitId)
                path = dirRef.path
                val dirSnap = dirRef.get().await()
                if (dirSnap.exists() && dirSnap.getString("uid") == uid) {
                    dirRef.update(
                        mapOf(
                            "displayName" to cleanName,
                            "publicKeySpki" to publicKeySpki,
                            "keyFingerprint" to keyFingerprint,
                            "mood" to mood.take(40),
                            "ringStyle" to ringStyle.take(40),
                            "avatarPreset" to avatarPreset.take(40),
                            "bio" to cleanBio,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (!dirSnap.exists()) {
                    dirRef.set(
                        mapOf(
                            "uid" to uid,
                            "baatChitId" to baatChitId,
                            "displayName" to cleanName,
                            "publicKeySpki" to publicKeySpki,
                            "keyFingerprint" to keyFingerprint,
                            "mood" to mood.take(40),
                            "ringStyle" to ringStyle.take(40),
                            "avatarPreset" to avatarPreset.take(40),
                            "bio" to cleanBio,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun getMyProfile(): Result<CloudUserProfile?> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val snap = db.collection("users").document(uid).get().await()
            Result.success(
                if (snap.exists()) snap.toObject(CloudUserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                else null
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun lookupByBaatChitId(rawId: String): Result<DirectoryEntry?> {
        val normalized = rawId.trim().uppercase()
        val path = "baatchit_ids/$normalized"
        return try {
            requireUserId()
            require(PayloadValidator.isValidUserId(normalized)) {
                "Enter a valid BaatChit ID (DG-XXXX-XXXX-XXXX-XXXX)."
            }
            val snap = db.collection("baatchit_ids").document(normalized).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observeConversations(userId: String): Flow<List<CloudConversation>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudConversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(conversationId: String, userId: String): Flow<List<CloudMessage>> = flow {
        require(conversationId.isNotBlank() && userId.isNotBlank()) { "Conversation and User IDs required" }
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CloudMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.sentAtMs }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getConversation(conversationId: String): Result<CloudConversation?> {
        val path = "conversations/$conversationId"
        return try {
            requireUserId()
            val snap = db.collection("conversations").document(conversationId).get().await()
            Result.success(
                if (snap.exists()) snap.toObject(CloudConversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                else null
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun createOrOpenConversation(
        myName: String,
        myPublicKeySpki: String,
        peerUid: String,
        peerName: String,
        peerPublicKeySpki: String,
        retentionDays: Int
    ): Result<String> {
        val safeDays = if (retentionDays in RetentionOption.ALLOWED_DAYS) retentionDays else RetentionOption.DEFAULT_DAYS
        var path = "conversations"
        return try {
            val myUid = requireUserId()
            require(peerUid.isNotBlank() && peerUid != myUid) { "Select a valid peer account." }
            val convId = deterministicConversationId(myUid, peerUid)
            val convRef = db.collection("conversations").document(convId)
            path = convRef.path
            val members = listOf(myUid, peerUid).sorted()
            val names = mapOf(
                myUid to PayloadValidator.sanitizeDisplayName(myName),
                peerUid to PayloadValidator.sanitizeDisplayName(peerName)
            )
            val publicKeys = buildMap {
                if (myPublicKeySpki.isNotBlank()) put(myUid, myPublicKeySpki)
                if (peerPublicKeySpki.isNotBlank()) put(peerUid, peerPublicKeySpki)
            }
            val existing = convRef.get().await()
            if (!existing.exists()) {
                convRef.set(
                    mapOf(
                        "memberUids" to members,
                        "memberNames" to names,
                        "memberPublicKeys" to publicKeys,
                        "retentionDays" to safeDays,
                        "retentionUpdatedByUid" to myUid,
                        "retentionUpdatedByName" to PayloadValidator.sanitizeDisplayName(myName),
                        "retentionUpdatedAt" to FieldValue.serverTimestamp(),
                        "lastMessagePreview" to "Auto-delete set to $safeDays days",
                        "lastMessageType" to "SYSTEM",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                // Post initial system notice visible to both users
                postSystemNoticeInternal(
                    conversationId = convId,
                    members = members,
                    senderUid = myUid,
                    senderName = PayloadValidator.sanitizeDisplayName(myName),
                    recipientUid = peerUid,
                    retentionDays = safeDays,
                    text = "${PayloadValidator.sanitizeDisplayName(myName)} set message auto-delete to $safeDays days."
                )
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createOrOpenSelfChat(
        myName: String,
        myPublicKeySpki: String,
        retentionDays: Int = RetentionOption.DAYS_60.days
    ): Result<String> {
        val safeDays = if (retentionDays in RetentionOption.ALLOWED_DAYS) retentionDays else RetentionOption.DAYS_60.days
        var path = "conversations"
        return try {
            val myUid = requireUserId()
            val convId = "self_${myUid}".take(128)
            val convRef = db.collection("conversations").document(convId)
            path = convRef.path
            val existing = convRef.get().await()
            if (!existing.exists()) {
                val cleanName = PayloadValidator.sanitizeDisplayName(myName)
                convRef.set(
                    mapOf(
                        "memberUids" to listOf(myUid),
                        "memberNames" to mapOf(myUid to "Notes to Self"),
                        "memberPublicKeys" to if (myPublicKeySpki.isNotBlank()) mapOf(myUid to myPublicKeySpki) else emptyMap<String, String>(),
                        "retentionDays" to safeDays,
                        "retentionUpdatedByUid" to myUid,
                        "retentionUpdatedByName" to cleanName,
                        "retentionUpdatedAt" to FieldValue.serverTimestamp(),
                        "lastMessagePreview" to "Personal notes & reminders",
                        "lastMessageType" to "SYSTEM",
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRetentionPeriod(
        conversationId: String,
        myName: String,
        peerUid: String,
        newDays: Int
    ): Result<Unit> {
        val safeDays = if (newDays in RetentionOption.ALLOWED_DAYS) newDays else RetentionOption.DEFAULT_DAYS
        val path = "conversations/$conversationId"
        return try {
            val myUid = requireUserId()
            val cleanName = PayloadValidator.sanitizeDisplayName(myName)
            val notice = "$cleanName changed message auto-delete to $safeDays days."
            val members = if (peerUid == myUid) listOf(myUid) else listOf(myUid, peerUid).sorted()

            db.collection("conversations").document(conversationId).update(
                mapOf(
                    "retentionDays" to safeDays,
                    "retentionUpdatedByUid" to myUid,
                    "retentionUpdatedByName" to cleanName,
                    "retentionUpdatedAt" to FieldValue.serverTimestamp(),
                    "lastMessagePreview" to notice.take(160),
                    "lastMessageType" to "SYSTEM",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            postSystemNoticeInternal(
                conversationId = conversationId,
                members = members,
                senderUid = myUid,
                senderName = cleanName,
                recipientUid = peerUid,
                retentionDays = safeDays,
                text = notice
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun postSystemNoticeInternal(
        conversationId: String,
        members: List<String>,
        senderUid: String,
        senderName: String,
        recipientUid: String,
        retentionDays: Int,
        text: String
    ) {
        val msgId = UUID.randomUUID().toString()
        val nowMs = System.currentTimeMillis()
        val expiresMs = nowMs + retentionDays * 86_400_000L
        db.collection("conversations").document(conversationId)
            .collection("messages").document(msgId)
            .set(
                mapOf(
                    "memberUids" to members,
                    "senderUid" to senderUid,
                    "senderName" to senderName,
                    "recipientUid" to recipientUid,
                    "type" to "SYSTEM",
                    "encryptedBody" to text.take(240),
                    "bodyIv" to "",
                    "encrypted" to false,
                    "retentionDays" to retentionDays,
                    "sentAtMs" to nowMs,
                    "expiresAtMs" to expiresMs,
                    "status" to "SENT",
                    "edited" to false,
                    "deletedForAll" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun sendMessage(
        conversationId: String,
        myName: String,
        peerUid: String,
        peerPublicKeySpki: String,
        plainText: String,
        retentionDays: Int,
        replyToId: String? = null,
        replyPreview: String? = null
    ): Result<Unit> {
        val safeText = plainText.trimEnd()
        if (safeText.isBlank()) return Result.success(Unit)
        val safeDays = if (retentionDays in RetentionOption.ALLOWED_DAYS) retentionDays else RetentionOption.DEFAULT_DAYS
        var path = "conversations/$conversationId/messages"
        return try {
            val myUid = requireUserId()
            val cleanName = PayloadValidator.sanitizeDisplayName(myName)
            val members = if (peerUid == myUid) listOf(myUid) else listOf(myUid, peerUid).sorted()
            val msgId = UUID.randomUUID().toString()
            val sentAtMs = System.currentTimeMillis()
            val expiresAtMs = sentAtMs + safeDays * 86_400_000L

            val (encodedBody, ivBase64, isEncrypted) = encryptBodyIfPossible(
                conversationId = conversationId,
                peerPublicKeySpki = peerPublicKeySpki,
                plainText = safeText
            )

            val payload = mutableMapOf<String, Any?>(
                "memberUids" to members,
                "senderUid" to myUid,
                "senderName" to cleanName,
                "recipientUid" to peerUid,
                "type" to "TEXT",
                "encryptedBody" to encodedBody,
                "bodyIv" to ivBase64,
                "encrypted" to isEncrypted,
                "retentionDays" to safeDays,
                "sentAtMs" to sentAtMs,
                "expiresAtMs" to expiresAtMs,
                "status" to "SENT",
                "replyToId" to replyToId?.takeIf { it.isNotBlank() }?.take(128),
                "replyPreview" to replyPreview?.takeIf { it.isNotBlank() }?.take(120),
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deletedForAll" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            val msgRef = db.collection("conversations").document(conversationId)
                .collection("messages").document(msgId)
            path = msgRef.path
            msgRef.set(payload).await()

            db.collection("conversations").document(conversationId).update(
                mapOf(
                    "lastMessagePreview" to if (isEncrypted) "Encrypted message" else safeText.take(100),
                    "lastMessageType" to "TEXT",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendInteraction(
        conversationId: String,
        myName: String,
        peerUid: String,
        interactionId: String,
        interactionLabel: String,
        retentionDays: Int
    ): Result<Unit> {
        val safeDays = if (retentionDays in RetentionOption.ALLOWED_DAYS) retentionDays else RetentionOption.DEFAULT_DAYS
        var path = "conversations/$conversationId/messages"
        return try {
            val myUid = requireUserId()
            val cleanName = PayloadValidator.sanitizeDisplayName(myName)
            val members = if (peerUid == myUid) listOf(myUid) else listOf(myUid, peerUid).sorted()
            val msgId = UUID.randomUUID().toString()
            val sentAtMs = System.currentTimeMillis()
            val expiresAtMs = sentAtMs + safeDays * 86_400_000L

            val msgRef = db.collection("conversations").document(conversationId)
                .collection("messages").document(msgId)
            path = msgRef.path
            msgRef.set(
                mapOf(
                    "memberUids" to members,
                    "senderUid" to myUid,
                    "senderName" to cleanName,
                    "recipientUid" to peerUid,
                    "type" to "INTERACTION",
                    "encryptedBody" to interactionId.take(64),
                    "bodyIv" to "",
                    "encrypted" to false,
                    "retentionDays" to safeDays,
                    "sentAtMs" to sentAtMs,
                    "expiresAtMs" to expiresAtMs,
                    "status" to "SENT",
                    "reactions" to emptyMap<String, String>(),
                    "edited" to false,
                    "deletedForAll" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("conversations").document(conversationId).update(
                mapOf(
                    "lastMessagePreview" to "Sent $interactionLabel".take(100),
                    "lastMessageType" to "INTERACTION",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        conversationId: String,
        messageId: String,
        existingReactions: Map<String, String>,
        emoji: String
    ): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            val myUid = requireUserId()
            val updated = existingReactions.toMutableMap()
            if (updated[myUid] == emoji) {
                updated.remove(myUid)
            } else {
                updated[myUid] = emoji.take(16)
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessageStatus(conversationId: String, messageId: String, status: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            require(status == "SENT" || status == "DELIVERED" || status == "READ") { "Invalid status" }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(
        conversationId: String,
        messageId: String,
        sentAtMs: Long,
        peerPublicKeySpki: String,
        newText: String
    ): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            require(AntiSpamGuard.canEditMessage(sentAtMs)) {
                "Messages can only be edited within 20 minutes of sending."
            }
            val (encodedBody, ivBase64, isEncrypted) = encryptBodyIfPossible(
                conversationId = conversationId,
                peerPublicKeySpki = peerPublicKeySpki,
                plainText = newText.trimEnd()
            )
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "encryptedBody" to encodedBody,
                        "bodyIv" to ivBase64,
                        "encrypted" to isEncrypted,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(conversationId: String, messageId: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "encryptedBody" to "Message deleted",
                        "bodyIv" to "",
                        "encrypted" to false,
                        "deletedForAll" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteExpiredMessage(conversationId: String, messageId: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun decryptMessageBody(
        conversationId: String,
        peerPublicKeySpki: String,
        msg: CloudMessage
    ): String {
        if (msg.deletedForAll) return "Message deleted"
        if (!msg.encrypted || msg.type == "SYSTEM") return msg.encryptedBody
        return runCatching {
            val key = deriveConversationKey(conversationId, peerPublicKeySpki)
                ?: return@runCatching "Encrypted message"
            val iv = Base64.decode(msg.bodyIv)
            val ct = Base64.decode(msg.encryptedBody)
            val plain = CryptoEngine.decryptAesGcm(key, iv + ct, conversationId.toByteArray(StandardCharsets.UTF_8))
            String(plain, StandardCharsets.UTF_8)
        }.getOrElse { "Encrypted message (key mismatch)" }
    }

    private fun encryptBodyIfPossible(
        conversationId: String,
        peerPublicKeySpki: String,
        plainText: String
    ): Triple<String, String, Boolean> {
        val key = deriveConversationKey(conversationId, peerPublicKeySpki)
        return if (key != null) {
            val combined = CryptoEngine.encryptAesGcm(
                key = key,
                plaintext = plainText.toByteArray(StandardCharsets.UTF_8),
                aad = conversationId.toByteArray(StandardCharsets.UTF_8)
            )
            val iv = combined.copyOfRange(0, 12)
            val ct = combined.copyOfRange(12, combined.size)
            Triple(Base64.encode(ct), Base64.encode(iv), true)
        } else {
            Triple(plainText.take(4096), "", false)
        }
    }

    private fun deriveConversationKey(conversationId: String, peerPublicKeySpki: String): ByteArray? {
        if (peerPublicKeySpki.isBlank()) return null
        return runCatching {
            val privBytes = keystoreManager.loadWrappedPrivateKey() ?: return null
            val priv = CryptoEngine.decodePrivateKey(privBytes)
            privBytes.fill(0)
            val pub = CryptoEngine.decodePublicKey(peerPublicKeySpki)
            CryptoEngine.deriveSharedKey(priv, pub, "baatchit-cloud-$conversationId")
        }.getOrNull()
    }
}
