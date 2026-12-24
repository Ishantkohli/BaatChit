package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ContactEntity
import com.example.data.local.ConversationEntity
import com.example.data.local.LocalIdentityEntity
import com.example.data.local.MediaAttachmentEntity
import com.example.data.local.MessageEntity
import com.example.data.repository.DigiChatRepository
import com.example.media.VoiceNoteManager
import com.example.network.SignalingState
import com.example.network.WebRtcManager
import com.example.security.CryptoEngine
import com.example.security.EncryptedMediaVault
import com.example.security.PayloadValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ConversationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DigiChatRepository,
    private val webRtcManager: WebRtcManager,
    private val mediaVault: EncryptedMediaVault,
    private val voiceNoteManager: VoiceNoteManager
) : ViewModel() {

    private val _peerId = MutableStateFlow("")

    val identity: StateFlow<LocalIdentityEntity?> = repository.identity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val contact: StateFlow<ContactEntity?> = _peerId
        .flatMapLatest { if (it.isNotBlank()) repository.observeContact(it) else flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val conversation: StateFlow<ConversationEntity?> = _peerId
        .flatMapLatest { if (it.isNotBlank()) repository.observeConversation(it) else flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val messages: StateFlow<List<MessageEntity>> = _peerId
        .flatMapLatest { if (it.isNotBlank()) repository.observeMessages(it, 250) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mediaAttachments: StateFlow<List<MediaAttachmentEntity>> = _peerId
        .flatMapLatest { if (it.isNotBlank()) repository.observeMediaForConversation(it) else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectedPeers = webRtcManager.connectedPeers
    val typingPeers = webRtcManager.typingPeers
    val signalingState: StateFlow<SignalingState> = webRtcManager.signalingState

    private val _replyTarget = MutableStateFlow<MessageEntity?>(null)
    val replyTarget: StateFlow<MessageEntity?> = _replyTarget.asStateFlow()

    private val _editingTarget = MutableStateFlow<MessageEntity?>(null)
    val editingTarget: StateFlow<MessageEntity?> = _editingTarget.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()

    private val _playingMessageId = MutableStateFlow<String?>(null)
    val playingMessageId: StateFlow<String?> = _playingMessageId.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun openConversation(peerId: String) {
        _peerId.value = peerId
        webRtcManager.activeChatPeerId = peerId
        webRtcManager.connectForChat(peerId, forceRetry = true)
        viewModelScope.launch {
            repository.markConversationRead(peerId)
            repository.purgeExpiredMessages()
        }
    }

    fun retryConnect() {
        val peer = _peerId.value
        if (signalingState.value != SignalingState.Connected) {
            webRtcManager.reconnectSignalingNow()
        } else if (peer.isNotBlank()) {
            webRtcManager.connectForChat(peer, forceRetry = true)
        }
    }

    fun closeConversation() {
        if (webRtcManager.activeChatPeerId == _peerId.value) {
            webRtcManager.activeChatPeerId = null
        }
        voiceNoteManager.stopPlayback()
        _playingMessageId.value = null
    }

    fun setReplyTarget(msg: MessageEntity?) {
        _replyTarget.value = msg
        if (msg != null) _editingTarget.value = null
    }

    fun setEditingTarget(msg: MessageEntity?) {
        _editingTarget.value = msg
        if (msg != null) _replyTarget.value = null
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun onDraftChanged(text: String) {
        val peer = _peerId.value
        if (peer.isBlank()) return
        webRtcManager.sendTyping(peer, text.isNotBlank())
        viewModelScope.launch { repository.saveDraft(peer, text) }
    }

    fun sendText(rawText: String) {
        val peer = _peerId.value
        if (peer.isBlank()) return
        // Preserve legitimate message content (including SQL syntax, quotes, code) verbatim
        val text = rawText.trimEnd()
        if (text.isBlank()) return

        val editing = _editingTarget.value
        if (editing != null) {
            viewModelScope.launch {
                repository.editMessage(editing.messageId, text)
                webRtcManager.sendEdit(peer, editing.messageId, text)
                _editingTarget.value = null
            }
            return
        }

        val reply = _replyTarget.value
        viewModelScope.launch {
            val saved = repository.queueOutgoingMessage(
                peerId = peer,
                type = MessageEntity.TYPE_TEXT,
                bodyText = text,
                replyToMessageId = reply?.messageId,
                replyPreviewText = reply?.bodyText?.take(80)
            )
            _replyTarget.value = null
            repository.saveDraft(peer, "")
            webRtcManager.sendTyping(peer, false)
            val sentLive = webRtcManager.sendChatMessage(peer, saved)
            if (!sentLive) {
                _statusBanner.value = when (signalingState.value) {
                    is SignalingState.Unconfigured -> "No signaling server configured — message queued locally."
                    is SignalingState.Connected -> "Waiting for peer to connect — saved encrypted locally & queued."
                    else -> "Signaling server offline — message queued locally and will retry automatically."
                }
            }
        }
    }

    fun sendMediaFromUri(uri: Uri, type: String) {
        val peer = _peerId.value
        if (peer.isBlank()) return
        viewModelScope.launch {
            runCatching {
                val prefs = repository.getPreferencesSnapshot()
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val safeMime = if (PayloadValidator.isValidMimeType(mime)) mime else "application/octet-stream"
                val rawName = resolveDisplayName(uri) ?: when (type) {
                    MessageEntity.TYPE_IMAGE -> "photo.jpg"
                    MessageEntity.TYPE_VIDEO -> "video.mp4"
                    else -> "document.bin"
                }
                val safeName = PayloadValidator.sanitizeFileName(rawName)
                val stored = mediaVault.storeEncryptedFromUri(
                    uri = uri,
                    compressImage = prefs.compressMediaByDefault && type == MessageEntity.TYPE_IMAGE
                )
                val mediaId = UUID.randomUUID().toString()
                val msg = repository.queueOutgoingMessage(
                    peerId = peer,
                    type = type,
                    bodyText = safeName,
                    mediaRefId = mediaId
                )
                repository.saveMediaAttachment(
                    MediaAttachmentEntity(
                        mediaId = mediaId,
                        messageId = msg.messageId,
                        conversationId = peer,
                        mimeType = safeMime,
                        originalDisplayName = safeName,
                        encryptedFileName = stored.encryptedFileName,
                        byteSize = stored.byteSize,
                        sha256Digest = stored.sha256Digest,
                        transferState = if (peer in connectedPeers.value) "COMPLETE" else "PENDING",
                        bytesTransferred = stored.byteSize
                    )
                )
                webRtcManager.sendChatMessage(peer, msg)
            }.onFailure {
                _statusBanner.value = it.message ?: "Could not encrypt attachment."
            }
        }
    }

    fun toggleVoiceRecording() {
        if (_isRecordingVoice.value) {
            _isRecordingVoice.value = false
            val result = voiceNoteManager.stopRecordingBytes() ?: return
            val (bytes, durationMs) = result
            val peer = _peerId.value
            if (peer.isBlank()) return
            viewModelScope.launch {
                val stored = mediaVault.storeEncryptedBytes(bytes)
                val mediaId = UUID.randomUUID().toString()
                val label = "Voice note · ${(durationMs / 1000).coerceAtLeast(1)}s"
                val msg = repository.queueOutgoingMessage(
                    peerId = peer,
                    type = MessageEntity.TYPE_VOICE,
                    bodyText = label,
                    mediaRefId = mediaId
                )
                repository.saveMediaAttachment(
                    MediaAttachmentEntity(
                        mediaId = mediaId,
                        messageId = msg.messageId,
                        conversationId = peer,
                        mimeType = "audio/mp4",
                        originalDisplayName = "voice_note.m4a",
                        encryptedFileName = stored.encryptedFileName,
                        byteSize = stored.byteSize,
                        durationMs = durationMs,
                        sha256Digest = stored.sha256Digest,
                        transferState = "COMPLETE",
                        bytesTransferred = stored.byteSize
                    )
                )
                webRtcManager.sendChatMessage(peer, msg)
            }
        } else {
            val started = voiceNoteManager.startRecording()
            _isRecordingVoice.value = started
            if (!started) _statusBanner.value = "Microphone unavailable. Check permission."
        }
    }

    fun cancelVoiceRecording() {
        voiceNoteManager.cancelRecording()
        _isRecordingVoice.value = false
    }

    private val _voicePlaybackSpeed = MutableStateFlow(1.0f)
    val voicePlaybackSpeed: StateFlow<Float> = _voicePlaybackSpeed.asStateFlow()

    fun cycleVoicePlaybackSpeed() {
        val next = when (_voicePlaybackSpeed.value) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _voicePlaybackSpeed.value = next
        voiceNoteManager.setPlaybackSpeed(next)
    }

    fun togglePlayVoiceNote(message: MessageEntity) {
        if (_playingMessageId.value == message.messageId) {
            voiceNoteManager.stopPlayback()
            _playingMessageId.value = null
            return
        }
        val mediaId = message.mediaRefId ?: return
        viewModelScope.launch {
            val attachment = repository.getMediaAttachment(mediaId) ?: return@launch
            val decrypted = mediaVault.readDecryptedBytes(attachment.encryptedFileName) ?: return@launch
            _playingMessageId.value = message.messageId
            voiceNoteManager.playDecryptedBytes(decrypted, _voicePlaybackSpeed.value) {
                _playingMessageId.value = null
            }
        }
    }

    fun toggleReaction(messageId: String, emoji: String) {
        val selfId = identity.value?.userId ?: return
        val peer = _peerId.value
        viewModelScope.launch {
            repository.toggleReaction(messageId, emoji, selfId)
            webRtcManager.sendReaction(peer, messageId, emoji)
        }
    }

    fun deleteMessage(messageId: String, forEveryone: Boolean) {
        val peer = _peerId.value
        viewModelScope.launch {
            repository.deleteMessage(messageId, forEveryone)
            if (forEveryone) {
                webRtcManager.sendDeleteForEveryone(peer, messageId)
            }
        }
    }

    fun setDisappearingTimer(seconds: Int) {
        val peer = _peerId.value
        if (peer.isBlank()) return
        viewModelScope.launch { repository.setDisappearingTimer(peer, seconds) }
    }

    fun parseReactions(rawJson: String): Map<String, List<String>> =
        repository.parseReactions(rawJson)

    fun computeSafetyNumber(): String? {
        val self = identity.value ?: return null
        val peer = contact.value ?: return null
        if (peer.publicKeySpki.isBlank()) return null
        return CryptoEngine.computeSafetyNumber(self.publicKeySpki, peer.publicKeySpki)
    }

    fun toggleVerifyPeer() {
        val c = contact.value ?: return
        viewModelScope.launch { repository.setContactVerified(c.peerId, !c.isVerified) }
    }

    fun toggleBlockPeer() {
        val c = contact.value ?: return
        viewModelScope.launch { repository.setContactBlocked(c.peerId, !c.isBlocked) }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    override fun onCleared() {
        closeConversation()
        super.onCleared()
    }
}
