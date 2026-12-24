package com.example.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages mandatory app lock state, PIN rate limiting / exponential lockout,
 * background auto-lock timing, and AndroidX BiometricPrompt integration.
 */
@Singleton
class AppLockManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    private val _lockoutUntilMs = MutableStateFlow(0L)
    val lockoutUntilMs: StateFlow<Long> = _lockoutUntilMs.asStateFlow()

    private var lastBackgroundedAtMs: Long = 0L

    fun lockNow() {
        _isLocked.value = true
    }

    fun unlock() {
        _isLocked.value = false
        _failedAttempts.value = 0
        _lockoutUntilMs.value = 0L
        lastBackgroundedAtMs = 0L
    }

    fun onAppBackgrounded() {
        lastBackgroundedAtMs = System.currentTimeMillis()
    }

    fun onAppResumed(hasPinConfigured: Boolean, autoLockSeconds: Int) {
        if (!hasPinConfigured) {
            _isLocked.value = false
            return
        }
        val bgAt = lastBackgroundedAtMs
        if (bgAt == 0L) return
        val elapsedMs = System.currentTimeMillis() - bgAt
        if (autoLockSeconds == 0 || elapsedMs >= autoLockSeconds * 1000L) {
            _isLocked.value = true
        }
    }

    fun remainingLockoutSeconds(): Int {
        val remain = _lockoutUntilMs.value - System.currentTimeMillis()
        return if (remain > 0) ((remain + 999) / 1000).toInt() else 0
    }

    fun registerFailedAttempt(): Int {
        val next = _failedAttempts.value + 1
        _failedAttempts.value = next
        val delaySeconds = when {
            next >= 10 -> 300
            next >= 7 -> 60
            next >= 5 -> 30
            next >= 3 -> 10
            else -> 0
        }
        if (delaySeconds > 0) {
            _lockoutUntilMs.value = System.currentTimeMillis() + delaySeconds * 1000L
        }
        return delaySeconds
    }

    fun canUseBiometrics(): Boolean {
        val manager = BiometricManager.from(context)
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        return manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometric(
        activity: FragmentActivity,
        title: String = "Unlock DigiChat",
        subtitle: String = "Verify your identity to access encrypted chats",
        negativeText: String = "Use PIN",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                unlock()
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onError(errString.toString())
            }
        }
        val prompt = BiometricPrompt(activity, executor, callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeText)
            .build()
        prompt.authenticate(info)
    }
}
