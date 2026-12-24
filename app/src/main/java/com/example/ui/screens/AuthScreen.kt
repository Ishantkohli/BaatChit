package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.remote.EmailAuthOutcome
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.findActivity
import com.example.data.remote.onGoogleSignInClicked
import com.example.data.remote.registerWithEmail
import com.example.data.remote.resolveMfaSmsSignIn
import com.example.data.remote.sendBaatChitPasswordReset
import com.example.data.remote.sendMfaSmsChallenge
import com.example.data.remote.signInWithEmail
import com.example.data.remote.startPhoneVerification
import com.example.data.remote.verifyPhoneOtp
import com.example.ui.components.GlassCard
import com.example.ui.components.SecurityBadgePill
import com.example.ui.theme.LocalDigiChatColors
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(onAuthSuccess: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val ext = LocalDigiChatColors.current

    // 0 = Email/Password, 1 = Phone OTP
    var authTab by remember { mutableIntStateOf(0) }
    var isRegisterMode by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var isCheckingAuto by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    // Email fields
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    // Phone fields
    var phoneNumber by remember { mutableStateOf("+91") }
    var otpCode by remember { mutableStateOf("") }
    var phoneVerificationId by remember { mutableStateOf<String?>(null) }
    var phoneResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }

    // SMS MFA challenge state
    var pendingMfaResolver by remember { mutableStateOf<MultiFactorResolver?>(null) }
    var pendingMfaVerificationId by remember { mutableStateOf<String?>(null) }
    var mfaSmsCode by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = {
                isCheckingAuto = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingAuto = false
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.digichat_app_icon),
            contentDescription = "BaatChit app logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "BaatChit",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "End-to-end encrypted messaging & HD voice calling.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        SecurityBadgePill(
            label = "END-TO-END ENCRYPTED",
            icon = Icons.Rounded.Lock,
            tint = ext.verified
        )
        Spacer(modifier = Modifier.height(20.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = authTab == 0,
                onClick = {
                    authTab = 0
                    errorMessage = null
                    statusMessage = null
                },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("auth_tab_email")
            ) {
                Text("Email")
            }
            SegmentedButton(
                selected = authTab == 1,
                onClick = {
                    authTab = 1
                    errorMessage = null
                    statusMessage = null
                },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = { Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("auth_tab_phone")
            ) {
                Text("Phone OTP")
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            if (authTab == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isRegisterMode) "Create BaatChit Account" else "Sign in with Email",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = {
                            isRegisterMode = !isRegisterMode
                            errorMessage = null
                            statusMessage = null
                        }) {
                            Text(if (isRegisterMode) "Sign In" else "Register")
                        }
                    }

                    if (isRegisterMode) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("auth_name_input")
                        )
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                    )

                    if (!isRegisterMode) {
                        TextButton(
                            onClick = {
                                if (email.isBlank()) {
                                    errorMessage = "Enter your email address first to receive a reset link."
                                } else {
                                    isLoading = true
                                    errorMessage = null
                                    statusMessage = null
                                    scope.launch {
                                        sendBaatChitPasswordReset(email)
                                            .onSuccess { statusMessage = "Password reset email sent to ${email.trim()}." }
                                            .onFailure { errorMessage = it.localizedMessage ?: "Failed to send reset email." }
                                        isLoading = false
                                    }
                                }
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Forgot password?")
                        }
                    }

                    Button(
                        onClick = {
                            errorMessage = null
                            statusMessage = null
                            when {
                                email.isBlank() || !email.contains("@") -> errorMessage = "Enter a valid email address."
                                password.length < 6 -> errorMessage = "Password must be at least 6 characters."
                                isRegisterMode && displayName.isBlank() -> errorMessage = "Enter your display name."
                                else -> {
                                    isLoading = true
                                    scope.launch {
                                        val outcome = if (isRegisterMode) {
                                            registerWithEmail(displayName, email, password)
                                        } else {
                                            signInWithEmail(email, password)
                                        }
                                        isLoading = false
                                        when (outcome) {
                                            is EmailAuthOutcome.Success -> onAuthSuccess()
                                            is EmailAuthOutcome.Error -> errorMessage = outcome.message
                                            is EmailAuthOutcome.MfaRequired -> {
                                                val activity = context.findActivity()
                                                if (activity == null) {
                                                    errorMessage = "Cannot launch SMS verification without an Activity."
                                                } else {
                                                    pendingMfaResolver = outcome.resolver
                                                    sendMfaSmsChallenge(
                                                        activity = activity,
                                                        resolver = outcome.resolver,
                                                        phoneHint = outcome.phoneHint,
                                                        onCodeSent = { verId ->
                                                            pendingMfaVerificationId = verId
                                                            statusMessage = "SMS verification code sent."
                                                        },
                                                        onError = { msg ->
                                                            pendingMfaResolver = null
                                                            errorMessage = msg
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        enabled = !isLoading && !isCheckingAuto,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_email_submit")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Text(if (isRegisterMode) "Create Account" else "Sign In")
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Sign in with Phone Number",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        label = { Text("Phone number (with country code)") },
                        placeholder = { Text("+919876543210") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(14.dp),
                        enabled = phoneVerificationId == null,
                        modifier = Modifier.fillMaxWidth().testTag("auth_phone_input")
                    )

                    if (phoneVerificationId != null) {
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) otpCode = it },
                            label = { Text("6-digit SMS code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("auth_otp_input")
                        )
                        Button(
                            onClick = {
                                val verId = phoneVerificationId ?: return@Button
                                if (otpCode.length < 6) {
                                    errorMessage = "Enter the 6-digit SMS code."
                                    return@Button
                                }
                                isLoading = true
                                errorMessage = null
                                scope.launch {
                                    verifyPhoneOtp(verId, otpCode)
                                        .onSuccess { onAuthSuccess() }
                                        .onFailure { errorMessage = it.localizedMessage ?: "Invalid verification code." }
                                    isLoading = false
                                }
                            },
                            enabled = !isLoading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_verify_otp_button")
                        ) {
                            if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            else Text("Verify & Continue")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                phoneVerificationId = null
                                otpCode = ""
                                statusMessage = null
                            }) {
                                Text("Change number")
                            }
                            TextButton(onClick = {
                                val activity = context.findActivity() ?: return@TextButton
                                isLoading = true
                                startPhoneVerification(
                                    activity = activity,
                                    phoneNumberE164 = phoneNumber,
                                    resendToken = phoneResendToken,
                                    onCodeSent = { verId, token ->
                                        isLoading = false
                                        phoneVerificationId = verId
                                        phoneResendToken = token
                                        statusMessage = "New OTP sent to $phoneNumber."
                                    },
                                    onAutoVerified = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onError = { msg ->
                                        isLoading = false
                                        errorMessage = msg
                                    }
                                )
                            }) {
                                Text("Resend OTP")
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                val activity = context.findActivity()
                                if (activity == null) {
                                    errorMessage = "Activity unavailable for phone verification."
                                    return@Button
                                }
                                if (!phoneNumber.trim().startsWith("+") || phoneNumber.trim().length < 10) {
                                    errorMessage = "Include your country code, e.g. +919876543210."
                                    return@Button
                                }
                                errorMessage = null
                                statusMessage = null
                                isLoading = true
                                startPhoneVerification(
                                    activity = activity,
                                    phoneNumberE164 = phoneNumber,
                                    onCodeSent = { verId, token ->
                                        isLoading = false
                                        phoneVerificationId = verId
                                        phoneResendToken = token
                                        statusMessage = "OTP sent to ${phoneNumber.trim()}."
                                    },
                                    onAutoVerified = {
                                        isLoading = false
                                        onAuthSuccess()
                                    },
                                    onError = { msg ->
                                        isLoading = false
                                        errorMessage = msg
                                    }
                                )
                            },
                            enabled = !isLoading && !isCheckingAuto,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_send_otp_button")
                        ) {
                            if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            else Text("Send OTP")
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(modifier = Modifier.weight(1f))
            Text("  OR  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = {
                errorMessage = null
                statusMessage = null
                isLoading = true
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onAuthSuccess = {
                        isLoading = false
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        isLoading = false
                        errorMessage = msg
                    },
                    onAuthCancelled = {
                        isLoading = false
                    }
                )
            },
            enabled = !isLoading && !isCheckingAuto,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("google_sign_in_button")
        ) {
            if (isCheckingAuto) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Continue with Google", style = MaterialTheme.typography.titleMedium)
            }
        }

        if (statusMessage != null) {
            Spacer(modifier = Modifier.height(12.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ext.verified.copy(alpha = 0.45f)
            ) {
                Text(statusMessage ?: "", style = MaterialTheme.typography.bodySmall, color = ext.verified)
            }
        }

        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(12.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ext.danger.copy(alpha = 0.45f)
            ) {
                Text(errorMessage ?: "", style = MaterialTheme.typography.bodySmall, color = ext.danger)
            }
        }
    }

    if (pendingMfaResolver != null) {
        AlertDialog(
            onDismissRequest = { pendingMfaResolver = null; pendingMfaVerificationId = null },
            title = { Text("SMS Two-Factor Verification") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the 6-digit SMS code sent to your linked phone number.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = mfaSmsCode,
                        onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) mfaSmsCode = it },
                        label = { Text("SMS Code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pendingMfaVerificationId != null && mfaSmsCode.length == 6,
                    onClick = {
                        val res = pendingMfaResolver ?: return@TextButton
                        val vid = pendingMfaVerificationId ?: return@TextButton
                        isLoading = true
                        scope.launch {
                            resolveMfaSmsSignIn(res, vid, mfaSmsCode)
                                .onSuccess {
                                    pendingMfaResolver = null
                                    pendingMfaVerificationId = null
                                    onAuthSuccess()
                                }
                                .onFailure { errorMessage = it.localizedMessage ?: "Invalid 2FA code." }
                            isLoading = false
                        }
                    }
                ) { Text("Verify") }
            },
            dismissButton = {
                TextButton(onClick = { pendingMfaResolver = null; pendingMfaVerificationId = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
