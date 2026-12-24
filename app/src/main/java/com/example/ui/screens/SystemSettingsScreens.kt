package com.example.ui.screens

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.AppPreferences
import com.example.data.local.ThemeMode
import com.example.data.repository.DigiChatRepository
import com.example.network.SignalingState
import com.example.ui.components.DigiChatTopBar
import com.example.ui.components.GlassCard
import com.example.ui.components.SecurityBadgePill
import com.example.ui.components.SettingsRow
import com.example.ui.theme.LocalDigiChatColors

@Composable
fun StorageManagementScreen(
    stats: DigiChatRepository.StorageStats?,
    preferences: AppPreferences,
    totalMessages: Int,
    feedback: String?,
    onBack: () -> Unit,
    onSetCompressMedia: (Boolean) -> Unit,
    onSetAutoDeleteDays: (Int) -> Unit,
    onClearMediaCache: () -> Unit
) {
    val ext = LocalDigiChatColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Storage Management", subtitle = "On-device encrypted vault", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard {
                Text("Encrypted Storage Breakdown", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                StatRow("SQLCipher Database", formatBytes(stats?.databaseBytes ?: 0L))
                StatRow("Encrypted Media Vault (${stats?.encryptedMediaCount ?: 0} files)", formatBytes(stats?.encryptedMediaBytes ?: 0L))
                StatRow("Stored Messages", "$totalMessages")
                StatRow("Server / Cloud Storage", "0 B (Disabled)")
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Compress,
                    title = "Compress images before encrypting",
                    subtitle = "Reduces P2P transfer time and device space",
                    trailing = { Switch(checked = preferences.compressMediaByDefault, onCheckedChange = onSetCompressMedia) }
                )
                SettingsRow(
                    icon = Icons.Rounded.AutoDelete,
                    title = "Automatic chat deletion",
                    subtitle = if (preferences.autoDeleteDays == 0) "Disabled" else "Delete messages older than ${preferences.autoDeleteDays} days",
                    onClick = {
                        val next = when (preferences.autoDeleteDays) {
                            0 -> 7
                            7 -> 30
                            30 -> 90
                            else -> 0
                        }
                        onSetAutoDeleteDays(next)
                    }
                )
                SettingsRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "Clear encrypted media cache",
                    subtitle = "Removes locally cached attachments only",
                    iconTint = ext.warning,
                    onClick = onClearMediaCache
                )
            }

            if (feedback != null) {
                GlassCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun AppearanceSettingsScreen(
    preferences: AppPreferences,
    onBack: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleGlass: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit = {},
    onToggleAdaptiveColors: (Boolean) -> Unit = {},
    onToggleBestAudio: (Boolean) -> Unit = {},
    onToggleAntiSpam: (Boolean) -> Unit = {},
    onSetNotificationSound: (uri: String, title: String) -> Unit = { _, _ -> },
    onOpenProfileCustomization: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ringtoneLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri: android.net.Uri? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                val title = runCatching {
                    android.media.RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull() ?: "Custom Sound"
                onSetNotificationSound(uri.toString(), title)
            } else {
                onSetNotificationSound("", "Silent")
            }
        }
    }

    val options = listOf(
        Triple(ThemeMode.SYSTEM_ADAPTIVE, "Adaptive System (Default)", "Crisp Light/Slate by day · Deep Graphite/Ice-Blue at night"),
        Triple(ThemeMode.LIGHT, "Crisp Light", "Alabaster canvas with cool slate accents"),
        Triple(ThemeMode.DARK, "Deep Graphite Dark", "Charcoal graphite with ice-blue accents"),
        Triple(ThemeMode.AMOLED, "AMOLED Pure Black", "True black OLED canvas with cyan accents")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Appearance & Sounds", subtitle = "Liquid Glass, icons, audio & motion", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard {
                options.forEach { (mode, title, sub) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = preferences.themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodyLarge)
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.BlurOn,
                    title = "Liquid Glass chrome",
                    subtitle = "Translucent nav bars, frosted panels & floating menus",
                    trailing = { Switch(checked = preferences.glassEffectsEnabled, onCheckedChange = onToggleGlass) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Adaptive Chat Colours",
                    subtitle = "Complementary bubble hues derived per contact",
                    trailing = { Switch(checked = preferences.adaptiveChatColors, onCheckedChange = onToggleAdaptiveColors) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Speed,
                    title = "Reduced Motion Mode",
                    subtitle = "Lightweight animations for low-end devices & accessibility",
                    trailing = { Switch(checked = preferences.reducedMotionEnabled, onCheckedChange = onToggleReducedMotion) }
                )
            }

            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Sync,
                    title = "Custom Notification Sound",
                    subtitle = "Selected: ${preferences.notificationSoundTitle}",
                    onClick = {
                        val intent = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION)
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose BaatChit Alert Sound")
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                        }
                        runCatching { ringtoneLauncher.launch(intent) }
                    }
                )
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "HD Opus Voice Calling (96 kbps)",
                    subtitle = "Best audio quality with FEC packet-loss recovery",
                    trailing = { Switch(checked = preferences.bestAudioQualityCalls, onCheckedChange = onToggleBestAudio) }
                )
                SettingsRow(
                    icon = Icons.Rounded.BlurOn,
                    title = "Anti-Spam Protection",
                    subtitle = "Blocks rapid duplicate bursts & message flooding",
                    trailing = { Switch(checked = preferences.antiSpamEnabled, onCheckedChange = onToggleAntiSpam) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Custom App Icons & Profile Rings",
                    subtitle = "Choose launcher icon, mood & animated avatar frame",
                    onClick = onOpenProfileCustomization
                )
            }
        }
    }
}

@Composable
fun NetworkSettingsScreen(
    preferences: AppPreferences,
    signalingState: SignalingState,
    latencyMs: Long?,
    isProbing: Boolean,
    probeResult: String?,
    feedback: String?,
    onBack: () -> Unit,
    onSave: (wssUrl: String, stun: String, turn: String, forceRelay: Boolean, autoReconnect: Boolean, allowLocalWs: Boolean) -> Unit,
    onProbe: (url: String, allowLocal: Boolean) -> Unit
) {
    val ext = LocalDigiChatColors.current
    var wssUrl by remember(preferences.signalingWssUrl) { mutableStateOf(preferences.signalingWssUrl) }
    var stunUrls by remember(preferences.stunUrls) { mutableStateOf(preferences.stunUrls) }
    var turnUrls by remember(preferences.turnUrls) { mutableStateOf(preferences.turnUrls) }
    var forceRelay by remember(preferences.forceTurnRelay) { mutableStateOf(preferences.forceTurnRelay) }
    var autoReconnect by remember(preferences.autoReconnect) { mutableStateOf(preferences.autoReconnect) }
    var allowLocalWs by remember(preferences.allowInsecureLocalWs) { mutableStateOf(preferences.allowInsecureLocalWs) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Network & Connection", subtitle = "Self-hosted Ktor WSS & Coturn", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Signaling Status", style = MaterialTheme.typography.titleSmall)
                    val (label, tint) = when (signalingState) {
                        is SignalingState.Connected -> "CONNECTED${latencyMs?.let { " · ${it}ms" } ?: ""}" to ext.online
                        is SignalingState.Connecting -> "CONNECTING" to ext.warning
                        is SignalingState.Reconnecting -> "RETRY #${signalingState.attempt}" to ext.warning
                        is SignalingState.Error -> "ERROR" to ext.danger
                        is SignalingState.Unconfigured -> "LOCAL ONLY" to MaterialTheme.colorScheme.outline
                        is SignalingState.Disconnected -> "OFFLINE" to MaterialTheme.colorScheme.outline
                    }
                    SecurityBadgePill(label, Icons.Rounded.NetworkCheck, tint)
                }
                if (signalingState is SignalingState.Error) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(signalingState.message, style = MaterialTheme.typography.bodySmall, color = ext.danger)
                }
            }

            GlassCard {
                OutlinedTextField(
                    value = wssUrl,
                    onValueChange = { wssUrl = it },
                    label = { Text("Ktor Signaling WSS URL") },
                    placeholder = { Text("wss://signal.yourdomain.com/v1/signal") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("network_wss_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = stunUrls,
                    onValueChange = { stunUrls = it },
                    label = { Text("STUN servers (comma-separated)") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = turnUrls,
                    onValueChange = { turnUrls = it },
                    label = { Text("Custom TURN URLs (optional override)") },
                    placeholder = { Text("Auto-fetched via HMAC /v1/turn-credentials") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    icon = Icons.Rounded.Security,
                    title = "Force TURN relay mode",
                    subtitle = "Hides direct IP addresses from peers",
                    trailing = { Switch(checked = forceRelay, onCheckedChange = { forceRelay = it }) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Sync,
                    title = "Auto-reconnect on network changes",
                    subtitle = "Restarts ICE across Wi-Fi, 4G, and 5G",
                    trailing = { Switch(checked = autoReconnect, onCheckedChange = { autoReconnect = it }) }
                )
                SettingsRow(
                    icon = Icons.Rounded.Storage,
                    title = "Allow ws:// for local LAN testing",
                    subtitle = "Keep OFF in production",
                    trailing = { Switch(checked = allowLocalWs, onCheckedChange = { allowLocalWs = it }) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onProbe(wssUrl, allowLocalWs) },
                        enabled = !isProbing && wssUrl.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        if (isProbing) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(2.dp))
                        else Text("Test Server")
                    }
                    Button(
                        onClick = { onSave(wssUrl, stunUrls, turnUrls, forceRelay, autoReconnect, allowLocalWs) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("network_save_button")
                    ) { Text("Save") }
                }
            }

            if (probeResult != null) {
                GlassCard { Text(probeResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
            if (feedback != null) {
                GlassCard { Text(feedback, style = MaterialTheme.typography.bodySmall, color = ext.verified) }
            }
        }
    }
}

@Composable
fun AboutScreen(
    preferences: AppPreferences = AppPreferences(),
    latestRelease: com.example.data.remote.GitHubReleaseInfo? = null,
    isCheckingUpdate: Boolean = false,
    updateStatus: String? = null,
    onSetAutoCheck: (Boolean) -> Unit = {},
    onCheckUpdates: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ext = LocalDigiChatColors.current
    val defaultRepo = com.example.data.remote.GitHubUpdateChecker.DEFAULT_GITHUB_REPO_SLUG

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(
            title = "About BaatChit",
            subtitle = "v${com.example.BuildConfig.VERSION_NAME} · Updates & Info",
            onBack = onBack
        )

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Official GitHub Releases Update Checker (locked to default repo)
            GlassCard {
                Text("App Updates", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "BaatChit automatically checks the official release channel so you never miss an update.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsRow(
                    icon = Icons.Rounded.Sync,
                    title = "Auto-check on launch",
                    subtitle = "Checks for new BaatChit releases automatically",
                    trailing = {
                        Switch(
                            checked = preferences.autoCheckUpdates,
                            onCheckedChange = onSetAutoCheck
                        )
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onCheckUpdates(defaultRepo) },
                    enabled = !isCheckingUpdate,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("check_updates_button")
                ) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.padding(2.dp)
                        )
                    } else {
                        Text("Check for Updates")
                    }
                }
                if (updateStatus != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        updateStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (latestRelease?.isNewer == true) ext.verified else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (latestRelease != null && latestRelease.isNewer) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Latest: ${latestRelease.title} (${latestRelease.tagName})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (latestRelease.releaseNotes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            latestRelease.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val target = latestRelease.apkDownloadUrl ?: latestRelease.htmlUrl
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(target)
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("download_update_button")
                    ) {
                        Text(if (latestRelease.apkDownloadUrl != null) "Download APK from GitHub" else "Open Release Page")
                    }
                }
            }

            GlassCard {
                Text("BaatChit Messaging & Privacy", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "BaatChit encrypts messages on-device using EC P-256 + AES-256-GCM before relaying through Firebase Firestore. Every conversation has a mutual auto-delete timer (15, 30, 45, or 60 days) starting from the moment each message is sent.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            GlassCard {
                Text("Core Open-Source Stack", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Kotlin · Jetpack Compose · Material 3 · Hilt · Room · SQLCipher · Android Keystore · Firebase Auth & Firestore · WebRTC (DTLS-SRTP/Opus) · CameraX · ZXing · OkHttp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
