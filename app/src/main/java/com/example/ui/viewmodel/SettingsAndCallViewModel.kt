package com.example.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.call.CallForegroundService
import com.example.data.local.AppPreferences
import com.example.data.local.AppPreferencesStore
import com.example.data.local.LocalIdentityEntity
import com.example.data.local.MediaAttachmentEntity
import com.example.data.local.SecurityAuditEventEntity
import com.example.data.local.ThemeMode
import com.example.data.repository.DigiChatRepository
import com.example.network.ActiveCallState
import com.example.network.CallPhase
import com.example.network.SignalingClient
import com.example.network.SignalingState
import com.example.network.WebRtcManager
import com.example.security.EncryptedBackupManager
import com.example.security.PayloadValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class VoiceCallViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val webRtcManager: WebRtcManager,
    private val repository: DigiChatRepository
) : ViewModel() {

    val callState: StateFlow<ActiveCallState> = webRtcManager.callState

    fun startCall(peerId: String) {
        viewModelScope.launch {
            val contact = repository.observeContact(peerId).first()
            val name = contact?.displayName ?: peerId
            webRtcManager.startOutgoingCall(peerId, name)
            startCallService(name)
        }
    }

    fun acceptCall(peerId: String) {
        webRtcManager.acceptIncomingCall(peerId)
        startCallService(callState.value.peerDisplayName.ifBlank { peerId })
    }

    fun declineCall(peerId: String) {
        webRtcManager.declineIncomingCall(peerId)
        stopCallService()
    }

    fun hangUp() {
        webRtcManager.endActiveCall()
        stopCallService()
    }

    fun toggleMute() = webRtcManager.toggleMute()

    fun cycleAudioRoute() {
        val current = callState.value
        val (speaker, label) = when (current.audioRouteLabel) {
            "Earpiece" -> true to "Speaker"
            "Speaker" -> false to "Bluetooth"
            else -> false to "Earpiece"
        }
        webRtcManager.setAudioRoute(speaker, label)
    }

    private fun startCallService(peerName: String) {
        val intent = Intent(context, CallForegroundService::class.java).apply {
            action = CallForegroundService.ACTION_START
            putExtra(CallForegroundService.EXTRA_PEER_NAME, peerName)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun stopCallService() {
        val intent = Intent(context, CallForegroundService::class.java).apply {
            action = CallForegroundService.ACTION_STOP
        }
        runCatching { context.startService(intent) }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DigiChatRepository,
    private val preferencesStore: AppPreferencesStore,
    private val signalingClient: SignalingClient,
    private val webRtcManager: WebRtcManager,
    private val backupManager: EncryptedBackupManager
) : ViewModel() {

    val identity: StateFlow<LocalIdentityEntity?> = repository.identity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val preferences: StateFlow<AppPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    val auditEvents: StateFlow<List<SecurityAuditEventEntity>> = repository.auditEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedia: StateFlow<List<MediaAttachmentEntity>> = repository.allMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalMessageCount: StateFlow<Int> = repository.totalMessageCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val pendingOfflineCount: StateFlow<Int> = repository.pendingOfflineCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val signalingState: StateFlow<SignalingState> = signalingClient.state
    val signalingLatencyMs: StateFlow<Long?> = signalingClient.lastLatencyMs

    private val _storageStats = MutableStateFlow<DigiChatRepository.StorageStats?>(null)
    val storageStats: StateFlow<DigiChatRepository.StorageStats?> = _storageStats.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _probeResult = MutableStateFlow<String?>(null)
    val probeResult: StateFlow<String?> = _probeResult.asStateFlow()

    private val _isProbing = MutableStateFlow(false)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    init {
        refreshStorageStats()
    }

    fun refreshStorageStats() {
        viewModelScope.launch { _storageStats.value = repository.getStorageStats() }
    }

    fun clearFeedback() { _feedback.value = null }

    // Appearance
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferencesStore.setThemeMode(mode) }
    fun setGlassEnabled(enabled: Boolean) = viewModelScope.launch { preferencesStore.setGlassEffectsEnabled(enabled) }

    // Security & Privacy
    fun setScreenshotBlocked(blocked: Boolean) = viewModelScope.launch { preferencesStore.setScreenshotBlocked(blocked) }
    fun setHideInRecents(hide: Boolean) = viewModelScope.launch { preferencesStore.setHideInRecents(hide) }
    fun setHideNotificationPreviews(hide: Boolean) = viewModelScope.launch { preferencesStore.setHideNotificationPreviews(hide) }
    fun setIncognitoKeyboard(enabled: Boolean) = viewModelScope.launch { preferencesStore.setIncognitoKeyboard(enabled) }
    fun setBiometricEnabled(enabled: Boolean) = viewModelScope.launch { repository.setBiometricEnabled(enabled) }
    fun setAutoLockSeconds(seconds: Int) = viewModelScope.launch { repository.setAutoLockSeconds(seconds) }

    fun changePin(newPin: String) {
        viewModelScope.launch {
            runCatching { repository.updatePin(newPin) }
                .onSuccess { _feedback.value = "App lock PIN updated." }
                .onFailure { _feedback.value = it.message ?: "Invalid PIN." }
        }
    }

    fun updateProfile(name: String, avatarUri: Uri? = null) {
        viewModelScope.launch {
            repository.updateProfile(name, avatarUri)
            _feedback.value = "Profile saved locally."
        }
    }

    // Storage
    fun setCompressMedia(compress: Boolean) = viewModelScope.launch { preferencesStore.setCompressMediaByDefault(compress) }
    fun setAutoDeleteDays(days: Int) = viewModelScope.launch {
        preferencesStore.setAutoDeleteDays(days)
        if (days > 0) {
            val removed = repository.applyAutoDeleteRetention(days)
            _feedback.value = "Retention set to $days days ($removed old messages removed)."
        } else {
            _feedback.value = "Automatic chat deletion disabled."
        }
        refreshStorageStats()
    }

    fun clearMediaCache() {
        viewModelScope.launch {
            repository.wipeMediaCacheOnly()
            refreshStorageStats()
            _feedback.value = "Encrypted media cache cleared."
        }
    }

    // Encrypted manual backup
    fun exportEncryptedBackup(passphrase: String) {
        viewModelScope.launch {
            runCatching {
                val id = repository.getIdentity() ?: error("Identity missing")
                val payload = EncryptedBackupManager.BackupPayload(
                    userId = id.userId,
                    displayName = id.displayName,
                    publicKeySpki = id.publicKeySpki,
                    contactsCount = 0,
                    messagesCount = totalMessageCount.value,
                    exportedAtMs = System.currentTimeMillis(),
                    contactsJson = "[]",
                    messagesJson = "[]"
                )
                val file = backupManager.exportEncryptedBackup(passphrase, payload)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(share, "Save encrypted DigiChat backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                repository.logAudit("BACKUP_EVENT", "Exported encrypted manual backup", "INFO")
            }.onSuccess {
                _feedback.value = "Encrypted backup created for manual export."
            }.onFailure {
                _feedback.value = it.message ?: "Backup failed."
            }
        }
    }

    fun wipeAllDataAndKeys(onWiped: () -> Unit) {
        viewModelScope.launch {
            signalingClient.disconnect()
            repository.wipeAllLocalDataAndKeys()
            onWiped()
        }
    }

    // Network
    fun saveNetworkConfig(
        wssUrl: String,
        stunUrls: String,
        turnUrls: String,
        forceRelay: Boolean,
        autoReconnect: Boolean,
        allowInsecureLocalWs: Boolean
    ) {
        viewModelScope.launch {
            if (wssUrl.isNotBlank() && !PayloadValidator.isValidSignalingUrl(wssUrl, allowInsecureLocalWs)) {
                _feedback.value = "Enter a valid wss:// URL (or ws:// on local LAN only with opt-in)."
                return@launch
            }
            preferencesStore.setSignalingWssUrl(wssUrl)
            preferencesStore.setStunUrls(stunUrls)
            preferencesStore.setTurnUrls(turnUrls)
            preferencesStore.setForceTurnRelay(forceRelay)
            preferencesStore.setAutoReconnect(autoReconnect)
            preferencesStore.setAllowInsecureLocalWs(allowInsecureLocalWs)
            val id = repository.getIdentity()
            val updated = repository.getPreferencesSnapshot()
            if (id != null) {
                webRtcManager.startSignalingIfConfigured(updated, id.userId, id.publicKeySpki)
            }
            _feedback.value = "Network settings saved."
        }
    }

    fun probeSignalingServer(url: String, allowLocal: Boolean) {
        viewModelScope.launch {
            _isProbing.value = true
            _probeResult.value = null
            val result = signalingClient.probeHealth(url, allowLocal)
            _probeResult.value = result.getOrElse { "Failed: ${it.message}" }
            _isProbing.value = false
        }
    }
}
