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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.AppPreferences
import com.example.data.local.LocalIdentityEntity
import com.example.data.local.SecurityAuditEventEntity
import com.example.data.repository.DigiChatRepository
import com.example.ui.components.DigiChatTopBar
import com.example.ui.components.GlassCard
import com.example.ui.components.SecurityBadgePill
import com.example.ui.components.SettingsRow
import com.example.ui.theme.LocalDigiChatColors

@Composable
fun PrivacyDashboardScreen(
    preferences: AppPreferences,
    identity: LocalIdentityEntity?,
    storageStats: DigiChatRepository.StorageStats?,
    auditEvents: List<SecurityAuditEventEntity>,
    pendingOfflineCount: Int,
    onBack: () -> Unit,
    onOpenSecuritySettings: () -> Unit
) {
    val ext = LocalDigiChatColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Privacy Dashboard", subtitle = "On-device security posture", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Zero-Storage Posture", style = MaterialTheme.typography.titleMedium)
                        Text("No cloud DB · No analytics · No tracking", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SecurityBadgePill("ENFORCED", Icons.Rounded.Shield, ext.verified)
                }
                Spacer(modifier = Modifier.height(14.dp))
                PostureCheckRow("SQLCipher AES-256 Database", true)
                PostureCheckRow(
                    if (storageStats?.strongBoxSupported == true) "StrongBox Hardware Keystore"
                    else if (storageStats?.hardwareBackedKeystore == true) "TEE Hardware-Backed Keystore"
                    else "Android Keystore Master Key",
                    true
                )
                PostureCheckRow("Android Cloud Backup Disabled", true)
                PostureCheckRow("Device-Transfer Backup Excluded", true)
                PostureCheckRow("App Lock PIN Active", preferences.cloudPinHash.isNotBlank() || identity != null)
                PostureCheckRow("Screenshot Restriction (Always ON)", true)
                PostureCheckRow("Hidden Notification Previews", preferences.hideNotificationPreviews)
                PostureCheckRow("Force TURN Relay (IP Privacy)", preferences.forceTurnRelay)
                if (pendingOfflineCount > 0) {
                    PostureCheckRow("Offline Queue Stored Locally ($pendingOfflineCount)", true)
                }
            }

            GlassCard(borderColor = ext.warning.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Warning, null, tint = ext.warning, modifier = Modifier.size(18.dp))
                    Text("Unavoidable Metadata & Limits", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "• Direct P2P reveals IP addresses to peers unless Force TURN Relay is enabled.\n" +
                        "• Signaling temporarily sees active routing IDs in RAM (10-min TTL).\n" +
                        "• Screenshot blocking and disappearing timers cannot prevent external cameras or copying by recipients.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(onClick = onOpenSecuritySettings, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) {
                Text("Configure Security Controls")
            }

            if (auditEvents.isNotEmpty()) {
                GlassCard {
                    Text("Recent Local Security Events", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    auditEvents.take(8).forEach { ev ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ev.summary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(formatTimeShort(ev.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostureCheckRow(label: String, active: Boolean) {
    val ext = LocalDigiChatColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (active) ext.verified else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(16.dp)
        )
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(if (active) "ON" else "OFF", style = MaterialTheme.typography.labelSmall, color = if (active) ext.verified else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SecuritySettingsScreen(
    preferences: AppPreferences,
    identity: LocalIdentityEntity?,
    feedback: String?,
    onBack: () -> Unit,
    onSetScreenshotBlocked: (Boolean) -> Unit,
    onSetHideInRecents: (Boolean) -> Unit,
    onSetHideNotifPreviews: (Boolean) -> Unit,
    onSetIncognitoKeyboard: (Boolean) -> Unit,
    onSetBiometric: (Boolean) -> Unit,
    onSetAutoLockSeconds: (Int) -> Unit,
    onChangePin: (String) -> Unit,
    onExportBackup: (String) -> Unit,
    onWipeAll: () -> Unit,
    onClearFeedback: () -> Unit
) {
    val ext = LocalDigiChatColors.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showWipeDialog by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var backupPass by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Security Settings", subtitle = "Keys, lock & screen protection", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (feedback != null) {
                GlassCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), onClick = onClearFeedback) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Password,
                    title = "Change App Lock PIN",
                    subtitle = if (preferences.cloudPinHash.isNotBlank() || identity != null) {
                        "Active · protects auto-lock, chat lock & Emergency Lock"
                    } else {
                        "Salted PBKDF2-HMAC-SHA256 (120k iterations)"
                    },
                    onClick = { showPinDialog = true }
                )
                val bioChecked = if (identity != null) identity.biometricEnabled else preferences.cloudBiometricEnabled
                SettingsRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = "Biometric unlock",
                    subtitle = if (bioChecked) "ON · Fingerprint or face alongside PIN" else "OFF · Tap to enable fingerprint or face",
                    onClick = { onSetBiometric(!bioChecked) },
                    trailing = {
                        Switch(
                            checked = bioChecked,
                            onCheckedChange = onSetBiometric,
                            modifier = Modifier.testTag("settings_biometric_switch")
                        )
                    }
                )
                val activeAutoLock = identity?.autoLockSeconds ?: preferences.autoLockSeconds
                SettingsRow(
                    icon = Icons.Rounded.Timer,
                    title = "Auto-lock timeout",
                    subtitle = when (activeAutoLock) {
                        0 -> "Immediately when closing or backgrounding app"
                        30 -> "After 30 seconds"
                        300 -> "After 5 minutes"
                        else -> "After 1 minute"
                    },
                    onClick = { showAutoLockDialog = true },
                    modifier = Modifier.testTag("settings_autolock_row")
                )
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Lock,
                    title = "Hide content in Recent Apps",
                    subtitle = "Prevents OS thumbnail previews",
                    trailing = { Switch(checked = preferences.hideInRecents, onCheckedChange = onSetHideInRecents) }
                )
                SettingsRow(
                    icon = Icons.Rounded.NotificationsOff,
                    title = "Hide notification previews",
                    subtitle = "Shows generic encrypted alert text",
                    trailing = { Switch(checked = preferences.hideNotificationPreviews, onCheckedChange = onSetHideNotifPreviews) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Keyboard,
                    title = "Incognito keyboard mode",
                    subtitle = "Disables autocorrect learning in chats",
                    trailing = { Switch(checked = preferences.incognitoKeyboard, onCheckedChange = onSetIncognitoKeyboard) }
                )
                SettingsRow(
                    icon = Icons.Rounded.CloudOff,
                    title = "Cloud & device-transfer backups",
                    subtitle = "Permanently disabled in Android manifest"
                )
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Backup,
                    title = "Export encrypted manual backup",
                    subtitle = "AES-256-GCM file protected by your passphrase",
                    onClick = { showBackupDialog = true }
                )
            }

            GlassCard(borderColor = ext.danger.copy(alpha = 0.5f)) {
                SettingsRow(
                    icon = Icons.Rounded.DeleteForever,
                    title = "Delete encryption keys & wipe all data",
                    subtitle = "Irreversibly destroys Keystore keys, SQLCipher DB, and vault",
                    iconTint = ext.danger,
                    onClick = { showWipeDialog = true }
                )
            }
        }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set New PIN") },
            text = {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 8 && it.all { c -> c.isDigit() }) newPin = it },
                    label = { Text("4–8 digits") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { onChangePin(newPin); newPin = ""; showPinDialog = false }, enabled = newPin.length >= 4) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAutoLockDialog) {
        val currentTimeout = identity?.autoLockSeconds ?: preferences.autoLockSeconds
        val timeoutOptions = listOf(
            0 to "Immediately when closing or backgrounding app",
            30 to "After 30 seconds",
            60 to "After 1 minute",
            300 to "After 5 minutes"
        )
        AlertDialog(
            onDismissRequest = { showAutoLockDialog = false },
            title = { Text("Auto-lock Timeout") },
            text = {
                Column {
                    timeoutOptions.forEach { (sec, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetAutoLockSeconds(sec)
                                    showAutoLockDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = currentTimeout == sec,
                                onClick = {
                                    onSetAutoLockSeconds(sec)
                                    showAutoLockDialog = false
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAutoLockDialog = false }) { Text("Close") }
            }
        )
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Encrypted Manual Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose a strong passphrase (8+ characters). Without it, this backup cannot be decrypted.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = backupPass,
                        onValueChange = { backupPass = it },
                        label = { Text("Backup passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onExportBackup(backupPass); backupPass = ""; showBackupDialog = false }, enabled = backupPass.length >= 8) { Text("Export") }
            },
            dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text("Cancel") } }
        )
    }

    if (showWipeDialog) {
        AlertDialog(
            onDismissRequest = { showWipeDialog = false },
            title = { Text("Wipe BaatChit Permanently?") },
            text = { Text("This deletes your Android Keystore master key, identity, contacts, messages, call logs, and encrypted media. Because BaatChit has zero local backups, recovery is impossible.") },
            confirmButton = {
                Button(
                    onClick = { showWipeDialog = false; onWipeAll() },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("Wipe Everything") }
            },
            dismissButton = { TextButton(onClick = { showWipeDialog = false }) { Text("Cancel") } }
        )
    }
}
