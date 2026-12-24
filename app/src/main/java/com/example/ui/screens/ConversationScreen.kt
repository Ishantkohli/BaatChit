package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.ContactEntity
import com.example.data.local.MessageEntity
import com.example.network.SignalingState
import com.example.ui.components.AnimatedVoiceWaveform
import com.example.ui.components.GlassCard
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SettingsRow
import com.example.ui.theme.LocalDigiChatColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    peerId: String,
    selfUserId: String,
    contact: ContactEntity?,
    messages: List<MessageEntity>,
    isPeerConnected: Boolean,
    isPeerTyping: Boolean,
    signalingState: SignalingState,
    disappearingSeconds: Int,
    incognitoKeyboard: Boolean,
    replyTarget: MessageEntity?,
    editingTarget: MessageEntity?,
    isRecordingVoice: Boolean,
    playingMessageId: String?,
    statusBanner: String?,
    safetyNumber: String?,
    parseReactions: (String) -> Map<String, List<String>>,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onBack: () -> Unit,
    onStartCall: () -> Unit,
    onOpenPeerProfile: () -> Unit,
    onOpenMediaGallery: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onRetryConnect: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendMedia: (android.net.Uri, String) -> Unit,
    onToggleVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onTogglePlayVoice: (MessageEntity) -> Unit,
    onSetReply: (MessageEntity?) -> Unit,
    onSetEdit: (MessageEntity?) -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onDeleteMessage: (String, Boolean) -> Unit,
    onSetDisappearing: (Int) -> Unit,
    onToggleVerify: () -> Unit,
    onClearBanner: () -> Unit,
    voicePlaybackSpeed: Float = 1.0f,
    onCyclePlaybackSpeed: () -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current
    var draft by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var deleteDialogTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) onToggleVoiceRecord() }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { onSendMedia(it, MessageEntity.TYPE_IMAGE) } }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { onSendMedia(it, MessageEntity.TYPE_VIDEO) } }

    val docPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { onSendMedia(it, MessageEntity.TYPE_DOCUMENT) } }

    DisposableEffect(peerId) {
        onOpen()
        onDispose { onClose() }
    }

    LaunchedEffect(editingTarget) {
        if (editingTarget != null) draft = editingTarget.bodyText
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && searchQuery.isEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val filteredMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages
        else messages.filter { it.bodyText.contains(searchQuery.trim(), ignoreCase = true) }
    }

    val displayName = contact?.displayName ?: peerId

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding()
    ) {
        // Frosted Top Bar
        Surface(
            color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenPeerProfile).padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PeerAvatar(displayName, size = 38.dp, isOnline = isPeerConnected || contact?.isOnline == true, isVerified = contact?.isVerified == true)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isPeerTyping -> "typing..."
                                    isPeerConnected -> "Direct P2P · E2EE"
                                    signalingState is SignalingState.Unconfigured -> "Setup required · Saved locally"
                                    signalingState is SignalingState.Connecting || signalingState is SignalingState.Reconnecting -> "Connecting to server..."
                                    signalingState is SignalingState.Error || signalingState is SignalingState.Disconnected -> "Server unreachable · Queued"
                                    else -> "Waiting for peer · Queued"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    isPeerConnected || isPeerTyping -> ext.verified
                                    signalingState is SignalingState.Unconfigured || signalingState is SignalingState.Error -> ext.warning
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    IconButton(onClick = onStartCall, modifier = Modifier.testTag("chat_call_button")) {
                        Icon(Icons.Rounded.Call, contentDescription = "Start encrypted voice call", tint = MaterialTheme.colorScheme.primary)
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Chat options",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Search messages") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, onClick = { menuExpanded = false; showSearch = !showSearch })
                            DropdownMenuItem(text = { Text("Verify safety number") }, leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null) }, onClick = { menuExpanded = false; showSafetyDialog = true })
                            DropdownMenuItem(text = { Text("Disappearing timer") }, leadingIcon = { Icon(Icons.Rounded.Timer, null) }, onClick = { menuExpanded = false; showTimerDialog = true })
                            DropdownMenuItem(text = { Text("Media & documents") }, leadingIcon = { Icon(Icons.Rounded.Image, null) }, onClick = { menuExpanded = false; onOpenMediaGallery() })
                        }
                    }
                }
                if (showSearch) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search in conversation") },
                        singleLine = true,
                        trailingIcon = { IconButton(onClick = { searchQuery = ""; showSearch = false }) { Icon(Icons.Rounded.Close, "Close search") } },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
                if (contact?.keyChangedAt != null && contact.isVerified == false) {
                    Surface(color = ext.warning.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth().clickable { showSafetyDialog = true }) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = ext.warning, modifier = Modifier.size(18.dp))
                            Text("Identity key changed! Tap to verify safety number.", style = MaterialTheme.typography.bodySmall, color = ext.warning, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(ext.glassBorder.copy(alpha = 0.35f)))
            }
        }

        if (!isPeerConnected && signalingState is SignalingState.Unconfigured) {
            Surface(
                color = ext.warning.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = ext.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "No signaling server set. Messages stay queued until both phones connect.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenNetworkSettings,
                        modifier = Modifier.testTag("chat_setup_server_button")
                    ) {
                        Text("Setup", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (!isPeerConnected && (signalingState is SignalingState.Error || signalingState is SignalingState.Disconnected)) {
            Surface(
                color = ext.warning.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Can't reach signaling server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRetryConnect,
                        modifier = Modifier.testTag("chat_retry_connect_button")
                    ) {
                        Text("Retry", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(
                        onClick = onOpenNetworkSettings,
                        modifier = Modifier.testTag("chat_server_settings_button")
                    ) {
                        Text("Settings", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (statusBanner != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(statusBanner, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = onClearBanner) { Icon(Icons.Rounded.Close, "Dismiss", modifier = Modifier.size(16.dp)) }
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (filteredMessages.isEmpty()) {
                item("empty_conv") {
                    GlassCard(modifier = Modifier.fillMaxWidth().padding(20.dp), shape = RoundedCornerShape(20.dp)) {
                        Text("End-to-end encrypted", style = MaterialTheme.typography.titleSmall, color = ext.verified)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Messages stay exclusively on your encrypted device. If your peer is offline, outgoing messages queue safely until both devices are reachable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredMessages, key = { it.messageId }) { msg ->
                    val isMine = msg.senderId == selfUserId
                    val reactions = parseReactions(msg.reactionsJson)
                    MessageBubble(
                        message = msg,
                        isMine = isMine,
                        reactions = reactions,
                        isPlaying = playingMessageId == msg.messageId,
                        voicePlaybackSpeed = voicePlaybackSpeed,
                        onLongClick = { selectedMessage = msg },
                        onPlayVoice = { onTogglePlayVoice(msg) },
                        onCyclePlaybackSpeed = onCyclePlaybackSpeed,
                        onReactionTap = { emoji -> onToggleReaction(msg.messageId, emoji) }
                    )
                }
            }
        }

        // Reply / Edit context bar
        if (replyTarget != null || editingTarget != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (editingTarget != null) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (editingTarget != null) "Editing message" else "Replying: ${replyTarget?.bodyText?.take(48) ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onSetReply(null); onSetEdit(null); if (editingTarget != null) draft = "" }) {
                        Icon(Icons.Rounded.Close, "Cancel", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Composer bar
        Surface(
            color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                if (isRecordingVoice) {
                    IconButton(onClick = onCancelVoiceRecord) {
                        Icon(Icons.Rounded.Delete, "Cancel recording", tint = ext.danger)
                    }
                    AnimatedVoiceWaveform(
                        isActive = true,
                        barColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).height(38.dp).padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = onToggleVoiceRecord, modifier = Modifier.testTag("voice_stop_send_button")) {
                        Icon(Icons.Rounded.Stop, "Stop and send voice note", tint = ext.danger)
                    }
                } else {
                    IconButton(onClick = { showAttachSheet = true }, modifier = Modifier.testTag("chat_attach_button")) {
                        Icon(
                            Icons.Rounded.AttachFile,
                            contentDescription = "Attach encrypted file",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it; onDraftChanged(it) },
                        placeholder = { Text(if (disappearingSeconds > 0) "Disappearing message" else "Encrypted message") },
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            autoCorrectEnabled = !incognitoKeyboard
                        ),
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f).testTag("chat_message_input")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    if (draft.isBlank()) {
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (granted) onToggleVoiceRecord() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            modifier = Modifier.testTag("chat_mic_button")
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Record voice note", tint = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val toSend = draft
                                draft = ""
                                onSendText(toSend)
                            },
                            modifier = Modifier.testTag("chat_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send encrypted message", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // Message actions sheet
    selectedMessage?.let { msg ->
        val isMine = msg.senderId == selfUserId
        ModalBottomSheet(onDismissRequest = { selectedMessage = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("👍", "❤️", "😂", "🔥", "👏", "🔒").forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.size(48.dp).clip(CircleShape).clickable {
                                onToggleReaction(msg.messageId, emoji)
                                selectedMessage = null
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                }
                SettingsRow(Icons.AutoMirrored.Rounded.Reply, "Reply", onClick = { onSetReply(msg); selectedMessage = null })
                if (isMine && msg.type == MessageEntity.TYPE_TEXT && msg.deletedScope == MessageEntity.DELETED_NONE) {
                    SettingsRow(Icons.Rounded.Edit, "Edit message", onClick = { onSetEdit(msg); selectedMessage = null })
                }
                SettingsRow(Icons.Rounded.Delete, "Delete message", iconTint = ext.danger, onClick = { deleteDialogTarget = msg; selectedMessage = null })
            }
        }
    }

    deleteDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteDialogTarget = null },
            title = { Text("Delete message?") },
            text = { Text("Note: Deleting for everyone sends a best-effort removal signal and cannot recall copies already saved on another device.") },
            confirmButton = {
                TextButton(onClick = { onDeleteMessage(target.messageId, true); deleteDialogTarget = null }) {
                    Text("Delete for everyone", color = ext.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { onDeleteMessage(target.messageId, false); deleteDialogTarget = null }) {
                    Text("Delete for me")
                }
            }
        )
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                SettingsRow(Icons.Rounded.Image, "Photo (Android Photo Picker)", "Zero storage permissions required", onClick = {
                    showAttachSheet = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
                SettingsRow(Icons.Rounded.PlayArrow, "Video (Android Photo Picker)", "Encrypted locally before transfer", onClick = {
                    showAttachSheet = false
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                })
                SettingsRow(Icons.Rounded.Description, "Document or file", "Stored encrypted via SAF", onClick = {
                    showAttachSheet = false
                    docPicker.launch(arrayOf("*/*"))
                })
            }
        }
    }

    if (showSafetyDialog) {
        AlertDialog(
            onDismissRequest = { showSafetyDialog = false },
            title = { Text("Security Safety Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Compare this number with $displayName in person or on a verified channel:", style = MaterialTheme.typography.bodySmall)
                    GlassCard(shape = RoundedCornerShape(14.dp)) {
                        Text(
                            text = safetyNumber ?: "Awaiting peer public key exchange via QR or invite link.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = if (contact?.isVerified == true) "Currently marked VERIFIED." else "Not yet verified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (contact?.isVerified == true) ext.verified else ext.warning
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onToggleVerify(); showSafetyDialog = false }) {
                    Text(if (contact?.isVerified == true) "Unverify" else "Mark Verified")
                }
            },
            dismissButton = { TextButton(onClick = { showSafetyDialog = false }) { Text("Close") } }
        )
    }

    if (showTimerDialog) {
        val options = listOf(0 to "Off", 30 to "30 seconds", 300 to "5 minutes", 3600 to "1 hour", 86400 to "24 hours", 604800 to "7 days")
        AlertDialog(
            onDismissRequest = { showTimerDialog = false },
            title = { Text("Disappearing Messages") },
            text = {
                Column {
                    Text("New messages auto-delete locally after the timer expires. Recipients may still independently copy visible text.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    options.forEach { (sec, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onSetDisappearing(sec); showTimerDialog = false }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, modifier = Modifier.weight(1f), fontWeight = if (disappearingSeconds == sec) FontWeight.Bold else FontWeight.Normal)
                            if (disappearingSeconds == sec) Icon(Icons.Rounded.Done, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTimerDialog = false }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    isMine: Boolean,
    reactions: Map<String, List<String>>,
    isPlaying: Boolean,
    voicePlaybackSpeed: Float,
    onLongClick: () -> Unit,
    onPlayVoice: () -> Unit,
    onCyclePlaybackSpeed: () -> Unit,
    onReactionTap: (String) -> Unit
) {
    val ext = LocalDigiChatColors.current
    val bubbleColor = if (isMine) ext.outgoingBubble else ext.incomingBubble
    val textColor = if (isMine) ext.onOutgoingBubble else ext.onIncomingBubble
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isMine) 18.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 18.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            tonalElevation = if (isMine) 0.dp else 1.dp,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(shape)
                .combinedClickable(onClick = {}, onLongClick = onLongClick)
                .border(0.5.dp, ext.glassBorder.copy(alpha = 0.25f), shape)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!message.replyPreviewText.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = message.replyPreviewText,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                when {
                    message.deletedScope == MessageEntity.DELETED_FOR_EVERYONE -> {
                        Text("Message deleted", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = textColor.copy(alpha = 0.6f))
                    }
                    message.type == MessageEntity.TYPE_VOICE -> {
                        val speedLabel = when (voicePlaybackSpeed) {
                            1.5f -> "1.5×"
                            2.0f -> "2×"
                            else -> "1×"
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconButton(onClick = onPlayVoice) {
                                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play voice message", tint = textColor)
                            }
                            AnimatedVoiceWaveform(isActive = isPlaying, barColor = textColor, barCount = 14, modifier = Modifier.width(104.dp).height(28.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(10.dp),
                                onClick = onCyclePlaybackSpeed,
                                modifier = Modifier.testTag("voice_speed_chip")
                            ) {
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = message.bodyText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (message.isEdited) {
                        Text("edited", style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.65f))
                    }
                    Text(
                        text = formatTimeShort(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f)
                    )
                    if (isMine) {
                        val (icon, tint) = when (message.status) {
                            MessageEntity.STATUS_READ -> Icons.Rounded.DoneAll to ext.verified
                            MessageEntity.STATUS_DELIVERED -> Icons.Rounded.DoneAll to textColor.copy(alpha = 0.7f)
                            MessageEntity.STATUS_SENT -> Icons.Rounded.Done to textColor.copy(alpha = 0.7f)
                            else -> Icons.Rounded.Schedule to ext.warning
                        }
                        Icon(icon, contentDescription = message.status, tint = tint, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        if (reactions.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                reactions.forEach { (emoji, users) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onReactionTap(emoji) }
                    ) {
                        Text(
                            text = "$emoji ${users.size}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
