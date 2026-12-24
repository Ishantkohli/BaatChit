package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppPreferences
import com.example.data.local.AppPreferencesStore
import com.example.data.local.LocalIdentityEntity
import com.example.data.repository.DigiChatRepository
import com.example.network.SignalingClient
import com.example.network.SignalingState
import com.example.network.WebRtcManager
import com.example.security.AppLockManager
import com.example.security.CryptoEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppStateViewModel @Inject constructor(
    private val repository: DigiChatRepository,
    private val preferencesStore: AppPreferencesStore,
    val appLockManager: AppLockManager,
    private val signalingClient: SignalingClient,
    private val webRtcManager: WebRtcManager
) : ViewModel() {

    val identity: StateFlow<LocalIdentityEntity?> = repository.identity
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val preferences: StateFlow<AppPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val signalingState: StateFlow<SignalingState> = signalingClient.state
    val incomingCallEvent = webRtcManager.incomingCallEvent
    val isLocked: StateFlow<Boolean> = appLockManager.isLocked
    val lockoutUntilMs: StateFlow<Long> = appLockManager.lockoutUntilMs
    val failedAttempts: StateFlow<Int> = appLockManager.failedAttempts

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _preferencesLoaded = MutableStateFlow(false)
    val preferencesLoaded: StateFlow<Boolean> = _preferencesLoaded.asStateFlow()

    private val _pinError = MutableStateFlow<String?>(null)
    val pinError: StateFlow<String?> = _pinError.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = preferencesStore.preferences.first()
            _preferencesLoaded.value = true
            val id = repository.getIdentity()
            if (id != null && id.onboardingComplete) {
                // Enforce lock on cold start since user chose mandatory PIN/biometric protection
                appLockManager.lockNow()
                repository.purgeExpiredMessages()
                if (prefs.autoDeleteDays > 0) {
                    repository.applyAutoDeleteRetention(prefs.autoDeleteDays)
                }
                webRtcManager.startSignalingIfConfigured(prefs, id.userId, id.publicKeySpki)
            }
            _isInitialized.value = true
        }

        // Keep signaling aligned when identity or preferences change
        viewModelScope.launch {
            combine(identity, preferences) { id, prefs -> id to prefs }
                .collect { (id, prefs) ->
                    if (id != null && id.onboardingComplete && !isLocked.value) {
                        webRtcManager.startSignalingIfConfigured(prefs, id.userId, id.publicKeySpki)
                    }
                }
        }
    }

    fun onAppBackgrounded() {
        val now = System.currentTimeMillis()
        viewModelScope.launch { preferencesStore.setLastBackgroundedMs(now) }
        if (identity.value != null) {
            appLockManager.onAppBackgrounded()
        }
    }

    fun onAppResumed() {
        val id = identity.value
        val activeTimeout = id?.autoLockSeconds ?: preferences.value.autoLockSeconds
        appLockManager.onAppResumed(
            hasPinConfigured = id != null && id.pinHashBase64.isNotEmpty(),
            autoLockSeconds = activeTimeout
        )
    }

    fun saveInitialCloudLock(
        pin: String,
        biometricEnabled: Boolean,
        autoLockSeconds: Int,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val salt = CryptoEngine.generateRandomBytes(16)
            val hash = CryptoEngine.hashPin(pin, salt)
            preferencesStore.setCloudPin(
                hashHex = CryptoEngine.toHex(hash),
                saltHex = CryptoEngine.toHex(salt)
            )
            hash.fill(0)
            preferencesStore.setCloudBiometricEnabled(biometricEnabled)
            preferencesStore.setAutoLockSeconds(autoLockSeconds)
            preferencesStore.setScreenshotBlocked(true)
            preferencesStore.setLastBackgroundedMs(0L)
            runCatching {
                if (identity.value != null) {
                    repository.updatePin(pin)
                    repository.setBiometricEnabled(biometricEnabled)
                    repository.setAutoLockSeconds(autoLockSeconds)
                }
            }
            onComplete()
        }
    }

    fun verifyAndUnlock(pin: String) {
        val waitSec = appLockManager.remainingLockoutSeconds()
        if (waitSec > 0) {
            _pinError.value = "Too many attempts. Try again in ${waitSec}s."
            return
        }
        viewModelScope.launch {
            val ok = repository.verifyPin(pin)
            if (ok) {
                _pinError.value = null
                appLockManager.unlock()
                val id = repository.getIdentity()
                val prefs = repository.getPreferencesSnapshot()
                if (id != null) {
                    webRtcManager.startSignalingIfConfigured(prefs, id.userId, id.publicKeySpki)
                }
            } else {
                val penalty = appLockManager.registerFailedAttempt()
                repository.logAudit("LOCK_EVENT", "Failed PIN unlock attempt", "WARNING")
                _pinError.value = if (penalty > 0) {
                    "Incorrect PIN. Locked for ${penalty}s."
                } else {
                    "Incorrect PIN. Please try again."
                }
            }
        }
    }

    fun clearPinError() {
        _pinError.value = null
    }

    fun canUseBiometrics(): Boolean = appLockManager.canUseBiometrics()

    fun createIdentity(
        displayName: String,
        pin: String,
        enableBiometric: Boolean,
        avatarUri: Uri?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                val entity = repository.createIdentity(displayName, pin, enableBiometric, avatarUri)
                appLockManager.unlock()
                val prefs = repository.getPreferencesSnapshot()
                webRtcManager.startSignalingIfConfigured(prefs, entity.userId, entity.publicKeySpki)
            }.onSuccess { onSuccess() }
                .onFailure { onError(it.message ?: "Failed to create identity") }
        }
    }
}
