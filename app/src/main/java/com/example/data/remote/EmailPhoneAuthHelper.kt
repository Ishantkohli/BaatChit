package com.example.data.remote

import android.app.Activity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.PhoneMultiFactorInfo
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

sealed class EmailAuthOutcome {
    data object Success : EmailAuthOutcome()
    data class MfaRequired(val resolver: MultiFactorResolver, val phoneHint: PhoneMultiFactorInfo) : EmailAuthOutcome()
    data class Error(val message: String) : EmailAuthOutcome()
}

suspend fun signInWithEmail(email: String, password: String): EmailAuthOutcome {
    return try {
        Firebase.auth.signInWithEmailAndPassword(email.trim(), password).await()
        EmailAuthOutcome.Success
    } catch (mfa: FirebaseAuthMultiFactorException) {
        val phoneHint = mfa.resolver.hints.filterIsInstance<PhoneMultiFactorInfo>().firstOrNull()
        if (phoneHint != null) {
            EmailAuthOutcome.MfaRequired(mfa.resolver, phoneHint)
        } else {
            EmailAuthOutcome.Error("Additional multi-factor verification is required for this account.")
        }
    } catch (e: Exception) {
        EmailAuthOutcome.Error(e.localizedMessage ?: "Email sign-in failed. Please check your details.")
    }
}

suspend fun registerWithEmail(displayName: String, email: String, password: String): EmailAuthOutcome {
    return try {
        val result = Firebase.auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val cleanName = displayName.trim()
        if (cleanName.isNotEmpty()) {
            val req = UserProfileChangeRequest.Builder()
                .setDisplayName(cleanName)
                .build()
            result.user?.updateProfile(req)?.await()
        }
        EmailAuthOutcome.Success
    } catch (e: Exception) {
        EmailAuthOutcome.Error(e.localizedMessage ?: "Could not create account. Please try again.")
    }
}

suspend fun sendBaatChitPasswordReset(email: String): Result<Unit> {
    return try {
        Firebase.auth.sendPasswordResetEmail(email.trim()).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }
}

fun startPhoneVerification(
    activity: Activity,
    phoneNumberE164: String,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onAutoVerified: () -> Unit,
    onError: (String) -> Unit
) {
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            Firebase.auth.signInWithCredential(credential)
                .addOnSuccessListener { onAutoVerified() }
                .addOnFailureListener { e ->
                    onError(e.localizedMessage ?: "Automatic phone verification failed.")
                }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            onError(e.localizedMessage ?: "Phone verification failed. Check the number with country code (e.g. +91...).")
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            onCodeSent(verificationId, token)
        }
    }

    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setPhoneNumber(phoneNumberE164.trim())
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(callbacks)

    if (resendToken != null) {
        builder.setForceResendingToken(resendToken)
    }
    PhoneAuthProvider.verifyPhoneNumber(builder.build())
}

suspend fun verifyPhoneOtp(verificationId: String, smsCode: String): Result<Unit> {
    return try {
        val credential = PhoneAuthProvider.getCredential(verificationId, smsCode.trim())
        Firebase.auth.signInWithCredential(credential).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }
}

fun sendMfaSmsChallenge(
    activity: Activity,
    resolver: MultiFactorResolver,
    phoneHint: PhoneMultiFactorInfo,
    onCodeSent: (verificationId: String) -> Unit,
    onError: (String) -> Unit
) {
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) = Unit
        override fun onVerificationFailed(e: FirebaseException) {
            onError(e.localizedMessage ?: "Failed to send SMS verification code.")
        }

        override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
            onCodeSent(verificationId)
        }
    }
    val options = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setActivity(activity)
        .setMultiFactorHint(phoneHint)
        .setMultiFactorSession(resolver.session)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setCallbacks(callbacks)
        .build()
    PhoneAuthProvider.verifyPhoneNumber(options)
}

suspend fun resolveMfaSmsSignIn(
    resolver: MultiFactorResolver,
    verificationId: String,
    smsCode: String
): Result<Unit> {
    return try {
        val cred = PhoneAuthProvider.getCredential(verificationId, smsCode.trim())
        val assertion = com.google.firebase.auth.PhoneMultiFactorGenerator.getAssertion(cred)
        resolver.resolveSignIn(assertion).await()
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }
}
