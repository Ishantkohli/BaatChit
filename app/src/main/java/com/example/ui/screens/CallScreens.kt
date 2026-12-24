package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.network.ActiveCallState
import com.example.network.CallPhase
import com.example.ui.components.AnimatedVoiceWaveform
import com.example.ui.components.GlassCard
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SecurityBadgePill
import com.example.ui.theme.LocalDigiChatColors

@Composable
fun VoiceCallingScreen(
    peerId: String,
    isIncoming: Boolean,
    callState: ActiveCallState,
    onStartCall: () -> Unit,
    onToggleMute: () -> Unit,
    onCycleAudioRoute: () -> Unit,
    onHangUp: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && !isIncoming && callState.phase == CallPhase.IDLE) onStartCall()
    }

    LaunchedEffect(peerId) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (!isIncoming && callState.phase == CallPhase.IDLE) {
            onStartCall()
        }
    }

    val mins = callState.durationSeconds / 60
    val secs = callState.durationSeconds % 60
    val formattedTimer = "%02d:%02d".format(mins, secs)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SecurityBadgePill(
                    label = if (callState.usingTurnRelay) "DTLS-SRTP · TURN RELAY" else "DTLS-SRTP · DIRECT P2P",
                    icon = Icons.Rounded.Lock,
                    tint = ext.verified
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = when (callState.phase) {
                        CallPhase.DIALING -> "Dialing via WebRTC..."
                        CallPhase.CONNECTING -> "Establishing encrypted audio..."
                        CallPhase.CONNECTED -> formattedTimer
                        CallPhase.RECONNECTING -> "Reconnecting network..."
                        CallPhase.ENDED -> "Call ended"
                        else -> "Preparing secure call..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(136.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, ext.glassBorder, CircleShape)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PeerAvatar(name = callState.peerDisplayName.ifBlank { peerId }, size = 112.dp, isOnline = callState.phase == CallPhase.CONNECTED)
                }
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = callState.peerDisplayName.ifBlank { peerId },
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Opus · AEC · Noise Suppression · ${callState.qualityLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(28.dp))
                AnimatedVoiceWaveform(
                    isActive = callState.phase == CallPhase.CONNECTED && !callState.isMuted,
                    barColor = MaterialTheme.colorScheme.primary,
                    barCount = 28,
                    modifier = Modifier.fillMaxWidth(0.82f).height(52.dp)
                )
                if (callState.errorMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(callState.errorMessage, color = ext.danger, style = MaterialTheme.typography.bodySmall)
                }
            }

            GlassCard(shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = onToggleMute,
                            containerColor = if (callState.isMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (callState.isMuted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("call_mute_button")
                        ) {
                            Icon(if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Toggle mute")
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(if (callState.isMuted) "Muted" else "Mute", style = MaterialTheme.typography.labelSmall)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = onCycleAudioRoute,
                            containerColor = if (callState.isSpeakerOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (callState.isSpeakerOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("call_audio_route_button")
                        ) {
                            Icon(
                                if (callState.audioRouteLabel == "Bluetooth") Icons.Rounded.BluetoothAudio else Icons.AutoMirrored.Rounded.VolumeUp,
                                "Switch audio route"
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(callState.audioRouteLabel, style = MaterialTheme.typography.labelSmall)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = { onHangUp(); onClose() },
                            containerColor = ext.danger,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("call_hangup_button")
                        ) {
                            Icon(Icons.Rounded.CallEnd, "End call")
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("End", style = MaterialTheme.typography.labelSmall, color = ext.danger)
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingCallScreen(
    peerId: String,
    peerName: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val ext = LocalDigiChatColors.current

    Surface(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            SecurityBadgePill(label = "INCOMING ENCRYPTED CALL", icon = Icons.Rounded.PhoneInTalk, tint = ext.verified)

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PeerAvatar(name = peerName.ifBlank { peerId }, size = 120.dp, isOnline = true)
                Spacer(modifier = Modifier.height(22.dp))
                Text(peerName.ifBlank { peerId }, style = MaterialTheme.typography.headlineLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Text(peerId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(10.dp))
                Text("Never recorded · Direct DTLS-SRTP audio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FloatingActionButton(
                        onClick = onDecline,
                        containerColor = ext.danger,
                        contentColor = Color.White,
                        modifier = Modifier.size(68.dp).testTag("incoming_decline_button")
                    ) {
                        Icon(Icons.Rounded.CallEnd, "Decline call", modifier = Modifier.size(30.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Decline", style = MaterialTheme.typography.labelLarge)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FloatingActionButton(
                        onClick = onAccept,
                        containerColor = ext.verified,
                        contentColor = Color.White,
                        modifier = Modifier.size(68.dp).testTag("incoming_accept_button")
                    ) {
                        Icon(Icons.Rounded.Call, "Accept call", modifier = Modifier.size(30.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Accept", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
