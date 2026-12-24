package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.GlassCard
import com.example.ui.components.SecurityBadgePill
import com.example.ui.theme.LocalDigiChatColors

@Composable
fun SetupAppLockScreen(
    canUseBiometrics: Boolean,
    initialAutoLockSeconds: Int = 0,
    onSaveLock: (pin: String, biometricEnabled: Boolean, autoLockSeconds: Int) -> Unit
) {
    val ext = LocalDigiChatColors.current
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var biometricEnabled by remember { mutableStateOf(canUseBiometrics) }
    var autoLockSeconds by remember { mutableIntStateOf(initialAutoLockSeconds) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val timeoutOptions = listOf(
        0 to "Immediately when closing or leaving app",
        30 to "After 30 seconds",
        60 to "After 1 minute",
        300 to "After 5 minutes"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = "Protect BaatChit",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = "Protect Your BaatChit",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Set your App Lock PIN and Biometric unlock to secure your messages, locked chats, and Emergency Lock. Screenshots are always blocked automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        SecurityBadgePill(
            label = "SCREENSHOTS ALWAYS BLOCKED",
            icon = Icons.Rounded.Lock,
            tint = ext.verified
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("1. Create App Lock PIN (4–8 digits)", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = {
                    if (it.length <= 8 && it.all { c -> c.isDigit() }) {
                        pin = it
                        errorText = null
                    }
                },
                label = { Text("Enter PIN") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("setup_pin_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = confirmPin,
                onValueChange = {
                    if (it.length <= 8 && it.all { c -> c.isDigit() }) {
                        confirmPin = it
                        errorText = null
                    }
                },
                label = { Text("Confirm PIN") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("setup_pin_confirm_input")
            )
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canUseBiometrics) { biometricEnabled = !biometricEnabled }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("2. Biometric Lock", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (canUseBiometrics) "Unlock instantly with fingerprint or face"
                        else "No fingerprint or face enrolled on this device yet (you can enable it later)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = biometricEnabled && canUseBiometrics,
                    onCheckedChange = { biometricEnabled = it },
                    enabled = canUseBiometrics,
                    modifier = Modifier.testTag("setup_biometric_switch")
                )
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("3. Automatic App Lock Timeout", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(modifier = Modifier.height(6.dp))
            timeoutOptions.forEach { (sec, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { autoLockSeconds = sec }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = autoLockSeconds == sec,
                        onClick = { autoLockSeconds = sec },
                        modifier = Modifier.testTag("setup_autolock_$sec")
                    )
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (errorText != null) {
            Text(
                text = errorText ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = ext.danger,
                textAlign = TextAlign.Center
            )
        }

        Button(
            onClick = {
                when {
                    pin.length < 4 -> errorText = "Please enter a PIN of at least 4 digits."
                    pin != confirmPin -> errorText = "PINs do not match."
                    else -> onSaveLock(pin, biometricEnabled && canUseBiometrics, autoLockSeconds)
                }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("setup_lock_submit_button")
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enable Lock & Continue", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
