package com.example.ui.viewmodel

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.AppPreferencesStore
import com.example.data.local.ChatInteraction
import com.example.data.local.HapticsHelper
import com.example.data.remote.CloudConversation
import com.example.data.remote.CloudMessage
import com.example.data.remote.CloudUserProfile
import com.example.data.remote.DirectoryEntry
import com.example.data.remote.FirestoreRelayRepository
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubUpdateChecker
import com.example.data.remote.RetentionOption
import com.example.security.AntiSpamGuard
import com.example.security.CryptoEngine
import com.example.security.KeystoreManager
import com.example.ui.components.PillNotification
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class DecryptedCloudMessage(
    val raw: CloudMessage,
    val plainBody: String,
    val isMine: Boolean
)

/**
 * Plain ViewModel scoped by Firebase Auth UID via `viewModel(key = currentUserId, factory = ...)`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudChatViewModel(
    private val appContext: Context,
    val currentUserId: String,
    private val currentUserDisplayName: String,
    private val relayRepository: FirestoreRelayRepository,
    private val keystoreManager: KeystoreManager,
    private val preferencesStore: AppPreferencesStore,
    private val updateChecker: GitHubUpdateChecker
) : ViewModel() {

    private val _myProfile = MutableStateFlow<CloudUserProfile?>(null)
    val myProfile: StateFlow<CloudUserProfile?> = _myProfile.asStateFlow()

    private val _activeConversationId = MutableStateFlow("")
    private val _activePeerPublicKey = MutableStateFlow("")
    private val _activePeerUid = MutableStateFlow("")

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _pillNotification = MutableStateFlow<PillNotification?>(null)
    val pillNotification: StateFlow<PillNotification?> = _pillNotification.asStateFlow()

    private val _interactionBurst = MutableStateFlow<Pair<ChatInteraction, Long>?>(null)
    val interactionBurst: StateFlow<Pair<ChatInteraction, Long>?> = _interactionBurst.asStateFlow()

    private val _pendingNewChatPeer = MutableStateFlow<DirectoryEntry?>(null)
    val pendingNewChatPeer: StateFlow<DirectoryEntry?> = _pendingNewChatPeer.asStateFlow()

    private val _isLookingUpPeer = MutableStateFlow(false)
    val isLookingUpPeer: StateFlow<Boolean> = _isLookingUpPeer.asStateFlow()

    private val _availableUpdate = MutableStateFlow<GitHubReleaseInfo?>(null)
    val availableUpdate: StateFlow<GitHubReleaseInfo?> = _availableUpdate.asStateFlow()

    private val _updateBannerDismissed = MutableStateFlow(false)
    val updateBannerDismissed: StateFlow<Boolean> = _updateBannerDismissed.asStateFlow()

    private val lastSeenRetentionByConv = mutableMapOf<String, Int>()
    private val lastSeenRetentionByUid = mutableMapOf<String, Long>()
    private val seenInteractionIds = mutableSetOf<String>()

    val conversationsState: StateFlow<CloudUiState<List<CloudConversation>>> =
        relayRepository.observeConversations(currentUserId)
            .map<List<CloudConversation>, CloudUiState<List<CloudConversation>>> { list ->
                detectRemoteRetentionChanges(list)
                CloudUiState.Success(list)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing conversations", root)
                emit(CloudUiState.Error(root.message ?: "Could not load conversations."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    val activeMessagesState: StateFlow<CloudUiState<List<DecryptedCloudMessage>>> =
        _activeConversationId
            .flatMapLatest { convId ->
                if (convId.isBlank()) flowOf(emptyList())
                else relayRepository.observeMessages(convId, currentUserId)
            }
            .map<List<CloudMessage>, CloudUiState<List<DecryptedCloudMessage>>> { list ->
                val convId = _activeConversationId.value
                val now = System.currentTimeMillis()
                val alive = mutableListOf<DecryptedCloudMessage>()
                for (msg in list) {
                    if (msg.expiresAtMs in 1..now && convId.isNotBlank() && msg.id.isNotBlank()) {
                        viewModelScope.launch { relayRepository.deleteExpiredMessage(convId, msg.id) }
                    } else {
                        val isMine = msg.senderUid == currentUserId
                        if (!isMine && msg.status != "READ" && convId.isNotBlank() && msg.id.isNotBlank() && msg.type != "SYSTEM") {
                            viewModelScope.launch { relayRepository.markMessageStatus(convId, msg.id, "READ") }
                        }
                        if (msg.type == "INTERACTION" && msg.id.isNotBlank() && seenInteractionIds.add(msg.id)) {
                            // Only play burst for recent interactions (avoid replaying history on open)
                            if (now - msg.sentAtMs < 15_000L) {
                                ChatInteraction.fromId(msg.encryptedBody)?.let { item ->
                                    _interactionBurst.value = item to System.currentTimeMillis()
                                }
                            }
                        }
                        val plain = if (msg.type == "INTERACTION") {
                            ChatInteraction.fromId(msg.encryptedBody)?.let { "${it.emoji} ${it.label}" } ?: msg.encryptedBody
                        } else {
                            relayRepository.decryptMessageBody(
                                conversationId = convId,
                                peerPublicKeySpki = _activePeerPublicKey.value,
                                msg = msg
                            )
                        }
                        alive.add(DecryptedCloudMessage(raw = msg, plainBody = plain, isMine = isMine))
                    }
                }
                CloudUiState.Success(alive)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing messages", root)
                emit(CloudUiState.Error(root.message ?: "Could not load messages."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    init {
        ensureNotificationChannel()
        syncProfileAndKeys()
        autoCheckGitHubUpdateIfEnabled()
    }

    private fun syncProfileAndKeys() {
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            val remote = relayRepository.getMyProfile().getOrNull()

            val privBytes = keystoreManager.loadWrappedPrivateKey()
            var pubKeySpki = remote?.publicKeySpki ?: ""
            if (privBytes == null || pubKeySpki.isBlank()) {
                val kp = CryptoEngine.generateIdentityKeyPair()
                pubKeySpki = CryptoEngine.encodePublicKey(kp.public)
                val encodedPriv = CryptoEngine.encodePrivateKey(kp.private)
                keystoreManager.storeWrappedPrivateKey(encodedPriv)
                encodedPriv.fill(0)
            } else {
                privBytes.fill(0)
            }

            val baatChitId = remote?.baatChitId?.takeIf { it.isNotBlank() } ?: CryptoEngine.generateUserId()
            val displayName = remote?.displayName?.takeIf { it.isNotBlank() }
                ?: currentUserDisplayName.ifBlank { "BaatChit User" }
            val fingerprint = CryptoEngine.computeKeyFingerprint(pubKeySpki)

            relayRepository.registerOrSyncUserProfile(
                baatChitId = baatChitId,
                displayName = displayName,
                publicKeySpki = pubKeySpki,
                keyFingerprint = fingerprint,
                mood = prefs.selectedMood,
                ringStyle = prefs.selectedRingStyle,
                avatarPreset = prefs.selectedAvatarPreset,
                bio = prefs.profileBio
            ).onSuccess {
                _myProfile.value = CloudUserProfile(
                    id = currentUserId,
                    uid = currentUserId,
                    baatChitId = baatChitId,
                    displayName = displayName,
                    publicKeySpki = pubKeySpki,
                    keyFingerprint = fingerprint,
                    mood = prefs.selectedMood,
                    ringStyle = prefs.selectedRingStyle,
                    avatarPreset = prefs.selectedAvatarPreset,
                    bio = prefs.profileBio
                )
            }.onFailure { err ->
                _feedback.value = err.message ?: "Failed to sync BaatChit ID."
            }
        }
    }

    fun updateProfileCustomization(
        displayName: String,
        bio: String,
        moodId: String,
        ringStyleId: String,
        avatarPresetId: String,
        customAvatarUri: String
    ) {
        viewModelScope.launch {
            val persistedAvatarPath = persistProfileAvatarLocally(appContext, customAvatarUri)
            preferencesStore.setSelectedMood(moodId)
            preferencesStore.setSelectedRingStyle(ringStyleId)
            preferencesStore.setSelectedAvatarPreset(avatarPresetId)
            preferencesStore.setCustomAvatarUri(persistedAvatarPath)
            preferencesStore.setProfileBio(bio)

            val profile = _myProfile.value
            if (profile != null) {
                val safeName = displayName.trim().ifBlank { profile.displayName }
                relayRepository.registerOrSyncUserProfile(
                    baatChitId = profile.baatChitId,
                    displayName = safeName,
                    publicKeySpki = profile.publicKeySpki,
                    keyFingerprint = profile.keyFingerprint,
                    mood = moodId,
                    ringStyle = ringStyleId,
                    avatarPreset = avatarPresetId,
                    bio = bio
                ).onSuccess {
                    _myProfile.value = profile.copy(
                        displayName = safeName,
                        mood = moodId,
                        ringStyle = ringStyleId,
                        avatarPreset = avatarPresetId,
                        bio = bio
                    )
                    showPill("Profile updated", "Your mood & frame are now live", "✨", Color(0xFF38BDF8))
                }
            }
        }
    }

    private suspend fun persistProfileAvatarLocally(context: android.content.Context, rawUri: String): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (rawUri.isBlank()) {
                // Remove old persisted avatar files on reset
                context.filesDir.listFiles { f -> f.name.startsWith("profile_avatar_") }?.forEach { it.delete() }
                return@withContext ""
            }
            if (!rawUri.startsWith("content://")) {
                return@withContext rawUri
            }
            runCatching {
                val uri = android.net.Uri.parse(rawUri)
                val targetFile = java.io.File(context.filesDir, "profile_avatar_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val decoded = android.graphics.BitmapFactory.decodeStream(input)
                        ?: error("Could not decode image")
                    val maxDim = 512
                    val scale = minOf(
                        1f,
                        maxDim.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1)
                    )
                    val outBitmap = if (scale < 1f) {
                        android.graphics.Bitmap.createScaledBitmap(
                            decoded,
                            (decoded.width * scale).toInt().coerceAtLeast(1),
                            (decoded.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                    } else decoded
                    java.io.FileOutputStream(targetFile).use { fos ->
                        outBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, fos)
                    }
                    if (outBitmap !== decoded) outBitmap.recycle()
                    decoded.recycle()
                }
                if (targetFile.exists() && targetFile.length() > 0L) {
                    context.filesDir.listFiles { f ->
                        f.name.startsWith("profile_avatar_") && f.absolutePath != targetFile.absolutePath
                    }?.forEach { it.delete() }
                    targetFile.absolutePath
                } else ""
            }.getOrDefault("")
        }

    private fun autoCheckGitHubUpdateIfEnabled() {
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            if (!prefs.autoCheckUpdates) return@launch
            updateChecker.checkLatestRelease(com.example.data.remote.GitHubUpdateChecker.DEFAULT_GITHUB_REPO_SLUG)
                .onSuccess { info ->
                    preferencesStore.setLastUpdateCheckMs(System.currentTimeMillis())
                    if (info.isNewer) {
                        _availableUpdate.value = info
                        showPill(
                            title = "Update ${info.tagName} available",
                            subtitle = info.title,
                            emoji = "🚀",
                            accent = Color(0xFF22D3EE)
                        )
                    }
                }
        }
    }

    fun showPill(title: String, subtitle: String = "", emoji: String = "✨", accent: Color = Color(0xFF38BDF8)) {
        _pillNotification.value = PillNotification(
            id = System.currentTimeMillis(),
            title = title,
            subtitle = subtitle,
            emoji = emoji,
            accent = accent
        )
    }

    fun dismissPill() { _pillNotification.value = null }
    fun clearInteractionBurst() { _interactionBurst.value = null }
    fun dismissUpdateBanner() { _updateBannerDismissed.value = true }
    fun clearFeedback() { _feedback.value = null }
    fun clearPendingNewChatPeer() { _pendingNewChatPeer.value = null }

    fun lookupPeerForNewChat(baatChitId: String) {
        viewModelScope.launch {
            _isLookingUpPeer.value = true
            _feedback.value = null
            val result = relayRepository.lookupByBaatChitId(baatChitId)
            _isLookingUpPeer.value = false
            result.onSuccess { entry ->
                when {
                    entry == null -> _feedback.value = "No BaatChit user found with that ID."
                    entry.uid == currentUserId -> _feedback.value = "That's your own BaatChit ID. Use Notes to Self instead!"
                    else -> _pendingNewChatPeer.value = entry
                }
            }.onFailure { err ->
                _feedback.value = err.message ?: "Lookup failed."
            }
        }
    }

    fun openSelfChat(onReady: (conversationId: String, peerPubKey: String) -> Unit) {
        viewModelScope.launch {
            val myName = _myProfile.value?.displayName ?: currentUserDisplayName.ifBlank { "BaatChit User" }
            val myPubKey = _myProfile.value?.publicKeySpki ?: ""
            relayRepository.createOrOpenSelfChat(myName, myPubKey, RetentionOption.DAYS_60.days)
                .onSuccess { convId -> onReady(convId, myPubKey) }
                .onFailure { err -> _feedback.value = err.message ?: "Could not open Notes to Self." }
        }
    }

    fun startConversationWithRetention(
        peer: DirectoryEntry,
        retentionDays: Int,
        onReady: (conversationId: String, peerUid: String, peerName: String, peerPubKey: String) -> Unit
    ) {
        viewModelScope.launch {
            val myName = _myProfile.value?.displayName ?: currentUserDisplayName.ifBlank { "BaatChit User" }
            val myPubKey = _myProfile.value?.publicKeySpki ?: ""
            relayRepository.createOrOpenConversation(
                myName = myName,
                myPublicKeySpki = myPubKey,
                peerUid = peer.uid,
                peerName = peer.displayName,
                peerPublicKeySpki = peer.publicKeySpki,
                retentionDays = retentionDays
            ).onSuccess { convId ->
                _pendingNewChatPeer.value = null
                _activePeerPublicKey.value = peer.publicKeySpki
                onReady(convId, peer.uid, peer.displayName, peer.publicKeySpki)
            }.onFailure { err ->
                _feedback.value = err.message ?: "Could not start conversation."
            }
        }
    }

    fun openConversation(conversationId: String, peerUid: String, peerPublicKeySpki: String) {
        _activeConversationId.value = conversationId
        _activePeerUid.value = peerUid
        _activePeerPublicKey.value = peerPublicKeySpki
        viewModelScope.launch { preferencesStore.setConversationUnread(conversationId, false) }
    }

    fun closeConversation() {
        _activeConversationId.value = ""
    }

    fun sendText(text: String, retentionDays: Int, replyToId: String? = null, replyPreview: String? = null) {
        val convId = _activeConversationId.value
        val peerUid = _activePeerUid.value
        if (convId.isBlank() || peerUid.isBlank()) return
        val myName = _myProfile.value?.displayName ?: currentUserDisplayName.ifBlank { "BaatChit User" }
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            if (prefs.antiSpamEnabled) {
                when (val check = AntiSpamGuard.checkOutgoing(convId, text)) {
                    is AntiSpamGuard.CheckResult.Blocked -> {
                        showPill("Anti-Spam Protection", check.reason, "🛡️", Color(0xFFF97316))
                        return@launch
                    }
                    AntiSpamGuard.CheckResult.Allowed -> Unit
                }
            }
            HapticsHelper.tick(appContext, prefs.reducedMotionEnabled)
            relayRepository.sendMessage(
                conversationId = convId,
                myName = myName,
                peerUid = peerUid,
                peerPublicKeySpki = _activePeerPublicKey.value,
                plainText = text,
                retentionDays = retentionDays,
                replyToId = replyToId,
                replyPreview = replyPreview
            ).onFailure { err ->
                _feedback.value = err.message ?: "Failed to send message."
            }
        }
    }

    fun sendInteraction(interaction: ChatInteraction, retentionDays: Int) {
        val convId = _activeConversationId.value
        val peerUid = _activePeerUid.value
        if (convId.isBlank() || peerUid.isBlank()) return
        val myName = _myProfile.value?.displayName ?: currentUserDisplayName.ifBlank { "BaatChit User" }
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            HapticsHelper.burst(appContext, prefs.reducedMotionEnabled)
            _interactionBurst.value = interaction to System.currentTimeMillis()
            relayRepository.sendInteraction(
                conversationId = convId,
                myName = myName,
                peerUid = peerUid,
                interactionId = interaction.id,
                interactionLabel = "${interaction.emoji} ${interaction.label}",
                retentionDays = retentionDays
            ).onFailure { err ->
                _feedback.value = err.message ?: "Could not send interaction."
            }
        }
    }

    fun toggleReaction(message: CloudMessage, emoji: String) {
        val convId = _activeConversationId.value
        if (convId.isBlank() || message.id.isBlank()) return
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            HapticsHelper.tick(appContext, prefs.reducedMotionEnabled)
            relayRepository.toggleReaction(convId, message.id, message.reactions, emoji)
                .onFailure { err -> _feedback.value = err.message ?: "Could not react." }
        }
    }

    fun updateRetentionDays(newDays: Int) {
        val convId = _activeConversationId.value
        val peerUid = _activePeerUid.value
        if (convId.isBlank() || peerUid.isBlank()) return
        val myName = _myProfile.value?.displayName ?: currentUserDisplayName.ifBlank { "BaatChit User" }
        viewModelScope.launch {
            relayRepository.updateRetentionPeriod(convId, myName, peerUid, newDays)
                .onSuccess {
                    lastSeenRetentionByConv[convId] = newDays
                    showPill("Auto-delete updated", "Messages will delete after $newDays days", "⏳", Color(0xFF10B981))
                    postLocalNotification("Auto-delete updated", "You changed message auto-delete to $newDays days.")
                }
                .onFailure { err -> _feedback.value = err.message ?: "Could not update auto-delete timer." }
        }
    }

    fun editMessage(messageId: String, sentAtMs: Long, newText: String) {
        val convId = _activeConversationId.value
        if (convId.isBlank()) return
        if (!AntiSpamGuard.canEditMessage(sentAtMs)) {
            showPill("Edit window expired", "Messages can only be edited within 20 minutes", "⏱️", Color(0xFFF97316))
            return
        }
        viewModelScope.launch {
            relayRepository.editMessage(convId, messageId, sentAtMs, _activePeerPublicKey.value, newText)
                .onFailure { err -> _feedback.value = err.message ?: "Could not edit message." }
        }
    }

    fun deleteMessageForEveryone(messageId: String) {
        val convId = _activeConversationId.value
        if (convId.isBlank()) return
        viewModelScope.launch {
            relayRepository.deleteMessageForEveryone(convId, messageId)
                .onFailure { err -> _feedback.value = err.message ?: "Could not delete message." }
        }
    }

    fun togglePinned(convId: String) = viewModelScope.launch {
        preferencesStore.togglePinnedConversation(convId)
        HapticsHelper.tick(appContext)
        showPill("Conversation updated", "Pin state toggled", "📌")
    }

    fun toggleArchived(convId: String) = viewModelScope.launch {
        preferencesStore.toggleArchivedConversation(convId)
        HapticsHelper.tick(appContext)
        showPill("Conversation updated", "Archive state toggled", "🗄️")
    }

    fun toggleLocked(convId: String) = viewModelScope.launch {
        preferencesStore.toggleLockedConversation(convId)
        HapticsHelper.confirm(appContext)
        showPill("Chat lock updated", "PIN/biometric gate toggled", "🔒", Color(0xFF10B981))
    }

    fun markUnread(convId: String, unread: Boolean) = viewModelScope.launch {
        preferencesStore.setConversationUnread(convId, unread)
        HapticsHelper.tick(appContext)
    }

    fun setWallpaper(convId: String, wallpaperValue: String) = viewModelScope.launch {
        preferencesStore.setConversationWallpaper(convId, wallpaperValue)
        HapticsHelper.confirm(appContext)
        showPill("Wallpaper updated", "Applied to this conversation", "🖼️")
    }

    private fun detectRemoteRetentionChanges(conversations: List<CloudConversation>) {
        for (conv in conversations) {
            val id = conv.id
            if (id.isBlank()) continue
            val days = conv.retentionDaysInt()
            val updatedMs = conv.retentionUpdatedAt?.toDate()?.time ?: 0L
            val prevDays = lastSeenRetentionByConv[id]
            val prevMs = lastSeenRetentionByUid[id] ?: 0L
            if (prevDays != null && prevDays != days && updatedMs > prevMs && conv.retentionUpdatedByUid != currentUserId) {
                val msg = "${conv.retentionUpdatedByName.ifBlank { "Your contact" }} changed message auto-delete to $days days."
                showPill("Auto-delete updated", msg, "⏳", Color(0xFF10B981))
                postLocalNotification("Auto-delete updated", msg)
            }
            lastSeenRetentionByConv[id] = days
            if (updatedMs > prevMs) lastSeenRetentionByUid[id] = updatedMs
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appContext.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_RETENTION,
                appContext.getString(R.string.notif_channel_messages),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = appContext.getString(R.string.notif_channel_messages_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postLocalNotification(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val nm = appContext.getSystemService(NotificationManager::class.java) ?: return
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            val builder = NotificationCompat.Builder(appContext, CHANNEL_RETENTION)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(if (prefs.hideNotificationPreviews) "Open BaatChit to view update" else body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
            if (prefs.notificationSoundUri.isNotBlank()) {
                runCatching { builder.setSound(Uri.parse(prefs.notificationSoundUri)) }
            }
            nm.notify((System.currentTimeMillis() and 0x7FFF).toInt(), builder.build())
        }
    }

    companion object {
        private const val TAG = "CloudChatVM"
        private const val CHANNEL_RETENTION = "baatchit_messages"
    }
}
