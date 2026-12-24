package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AdaptiveChatPalette
import com.example.data.local.AvatarPreset
import com.example.data.local.ChatInteraction
import com.example.data.local.ChatWallpaperPreset
import com.example.data.local.HapticsHelper
import com.example.data.local.ProfileRingStyle
import com.example.security.AntiSpamGuard
import com.example.ui.components.AnimatedRingAvatar
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.FloatingReactionMenu
import com.example.ui.components.GlassCard
import com.example.ui.components.InteractionBurstOverlay
import com.example.ui.components.InteractionPickerContent
import com.example.ui.components.RetentionPeriodDialog
import com.example.ui.components.SettingsRow
import com.example.ui.theme.LocalDigiChatColors
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.DecryptedCloudMessage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BaatChitCloudConversationScreen(
    conversationId: String,
    peerUid: String,
    peerName: String,
    peerPublicKeySpki: String,
    retentionDays: Int,
    adaptiveChatColors: Boolean,
    isLocked: Boolean,
    wallpaperValue: String?,
    interactionBurst: Pair<ChatInteraction, Long>?,
    messagesState: CloudUiState<List<DecryptedCloudMessage>>,
    feedback: String?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onBack: () -> Unit,
    onStartVoiceCall: () -> Unit,
    onSendMessage: (text: String, replyToId: String?, replyPreview: String?) -> Unit,
    onSendInteraction: (ChatInteraction) -> Unit,
    onToggleReaction: (DecryptedCloudMessage, String) -> Unit,
    onUpdateRetentionDays: (Int) -> Unit,
    onEditMessage: (messageId: String, sentAtMs: Long, newText: String) -> Unit,
    onDeleteForEveryone: (String) -> Unit,
    onToggleLockChat: () -> Unit,
    onSetWallpaper: (String) -> Unit,
    onClearBurst: () -> Unit,
    onClearFeedback: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current
    val accent = remember(peerUid, ext.isDark, adaptiveChatColors) {
        if (adaptiveChatColors) AdaptiveChatPalette.forSeed(peerUid + peerName, ext.isDark)
        else AdaptiveChatPalette.ConversationAccent(
            primary = if (ext.isDark) Color(0xFF7DD3FC) else Color(0xFF1E4E68),
            outgoingBubble = ext.outgoingBubble,
            outgoingBorder = ext.glassBorder
        )
    }

    var draft by remember { mutableStateOf("") }
    var showRetentionDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showInteractionSheet by remember { mutableStateOf(false) }
    var showWallpaperSheet by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<DecryptedCloudMessage?>(null) }
    var editingTarget by remember { mutableStateOf<DecryptedCloudMessage?>(null) }
    var selectedMsg by remember { mutableStateOf<DecryptedCloudMessage?>(null) }
    val listState = rememberLazyListState()

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            onSetWallpaper("uri:$uri")
            showWallpaperSheet = false
        }
    }

    DisposableEffect(conversationId) {
        onOpen()
        onDispose { onClose() }
    }

    LaunchedEffect(editingTarget) {
        if (editingTarget != null) draft = editingTarget?.plainBody ?: ""
    }

    val messageCount = (messagesState as? CloudUiState.Success)?.data?.size ?: 0
    LaunchedEffect(messageCount) {
        if (messageCount > 0) listState.animateScrollToItem(messageCount - 1)
    }

    if (showRetentionDialog) {
        RetentionPeriodDialog(
            initialDays = retentionDays,
            confirmLabel = "Save",
            onDismiss = { showRetentionDialog = false },
            onConfirm = { newDays ->
                showRetentionDialog = false
                if (newDays != retentionDays) onUpdateRetentionDays(newDays)
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Custom Per-Conversation Wallpaper
        ChatWallpaperBackground(wallpaperValue = wallpaperValue)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .navigationBarsPadding()
        ) {
            // Liquid Glass Header
            Surface(
                color = if (ext.glassEnabled) ext.glassSurface.copy(alpha = 0.90f) else MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_chat_back")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        AnimatedRingAvatar(
                            name = peerName,
                            size = 40.dp,
                            ringStyle = ProfileRingStyle.ICE_BLUE,
                            avatarPreset = if (peerName == "Notes to Self") AvatarPreset.SHIELD else AvatarPreset.INITIALS
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f).clickable { showRetentionDialog = true }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = peerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isLocked) Icon(Icons.Rounded.Lock, "Locked", tint = ext.verified, modifier = Modifier.size(14.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.AutoDelete, contentDescription = null, tint = accent.primary, modifier = Modifier.size(13.dp))
                                Text("Auto-delete: $retentionDays days", style = MaterialTheme.typography.bodySmall, color = accent.primary)
                            }
                        }
                        IconButton(onClick = onStartVoiceCall, modifier = Modifier.testTag("cloud_chat_call_button")) {
                            Icon(Icons.Rounded.Call, contentDescription = "HD voice call", tint = accent.primary)
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }, modifier = Modifier.testTag("cloud_chat_more_button")) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Chat options", tint = MaterialTheme.colorScheme.onSurface)
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Auto-delete period ($retentionDays d)") },
                                    leadingIcon = { Icon(Icons.Rounded.AutoDelete, null) },
                                    onClick = { showMenu = false; showRetentionDialog = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Chat wallpaper") },
                                    leadingIcon = { Icon(Icons.Rounded.Wallpaper, null) },
                                    onClick = { showMenu = false; showWallpaperSheet = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isLocked) "Unlock this chat" else "Lock this chat") },
                                    leadingIcon = { Icon(if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null) },
                                    onClick = { showMenu = false; onToggleLockChat() }
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(accent.outgoingBorder.copy(alpha = 0.4f)))
                }
            }

            if (feedback != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(feedback, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = onClearFeedback) { Icon(Icons.Rounded.Close, "Dismiss", modifier = Modifier.size(16.dp)) }
                    }
                }
            }

            // Messages List
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (messagesState) {
                    is CloudUiState.Loading -> androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    is CloudUiState.Error -> Text(messagesState.message, color = ext.danger, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                    is CloudUiState.Success -> {
                        val items = messagesState.data
                        if (items.isEmpty()) {
                            GlassCard(modifier = Modifier.align(Alignment.Center).padding(24.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = ext.verified, modifier = Modifier.size(18.dp))
                                    Text("Encrypted · Auto-deletes in $retentionDays days", style = MaterialTheme.typography.titleSmall, color = ext.verified)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Tap ✨ to send a High Five, Confetti, Wave, or write an encrypted message.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(items, key = { it.raw.id.ifBlank { "${it.raw.sentAtMs}_${it.raw.senderUid}" } }) { msg ->
                                    val visibleState = remember(msg.raw.id) {
                                        androidx.compose.animation.core.MutableTransitionState(ext.reducedMotion).apply {
                                            targetState = true
                                        }
                                    }
                                    androidx.compose.animation.AnimatedVisibility(
                                        visibleState = visibleState,
                                        enter = if (ext.reducedMotion) fadeIn() else fadeIn() + slideInVertically { it / 4 }
                                    ) {
                                        when (msg.raw.type) {
                                            "SYSTEM" -> SystemPillNotice(msg.plainBody)
                                            "INTERACTION" -> InteractionMessageCard(msg, onClick = { selectedMsg = msg })
                                            else -> CloudMessageBubbleV2(
                                                msg = msg,
                                                accent = accent,
                                                onClick = { if (!msg.raw.deletedForAll) selectedMsg = msg },
                                                onSwipeReply = {
                                                    HapticsHelper.tick(context, ext.reducedMotion)
                                                    replyTarget = msg
                                                    editingTarget = null
                                                },
                                                onToggleReaction = { emoji -> onToggleReaction(msg, emoji) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Reply/Edit bar
            if (replyTarget != null || editingTarget != null) {
                Surface(color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (editingTarget != null) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply, null, tint = accent.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        val infoText = if (editingTarget != null) {
                            val rem = AntiSpamGuard.remainingEditMinutes(editingTarget?.raw?.sentAtMs ?: 0L)
                            "Editing message (${rem}m left)"
                        } else {
                            "Replying: ${replyTarget?.plainBody?.take(48) ?: ""}"
                        }
                        Text(infoText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { replyTarget = null; editingTarget = null; draft = "" }) {
                            Icon(Icons.Rounded.Close, "Cancel", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = if (ext.glassEnabled) ext.glassSurface.copy(alpha = 0.92f) else MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = {
                            HapticsHelper.tick(context, ext.reducedMotion)
                            showInteractionSheet = true
                        },
                        modifier = Modifier.testTag("cloud_interaction_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "Send interactive animation", tint = accent.primary)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Encrypted message") },
                        maxLines = 5,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = accent.primary.copy(alpha = 0.6f),
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f).testTag("cloud_message_input")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            val toSend = draft
                            if (toSend.isBlank()) return@IconButton
                            draft = ""
                            val editing = editingTarget
                            if (editing != null) {
                                onEditMessage(editing.raw.id, editing.raw.sentAtMs, toSend)
                                editingTarget = null
                            } else {
                                val reply = replyTarget
                                onSendMessage(toSend, reply?.raw?.id, reply?.plainBody?.take(80))
                                replyTarget = null
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.testTag("cloud_send_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send encrypted message",
                            tint = if (draft.isNotBlank()) accent.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Floating Emoji / Confetti Interaction Burst Overlay
        InteractionBurstOverlay(
            interaction = interactionBurst?.first,
            burstKey = interactionBurst?.second ?: 0L,
            onFinished = onClearBurst
        )
    }

    // Message Action + Floating Reaction Menu Sheet
    selectedMsg?.let { msg ->
        val canEdit = msg.isMine && msg.raw.type == "TEXT" && AntiSpamGuard.canEditMessage(msg.raw.sentAtMs)
        val editMinsLeft = AntiSpamGuard.remainingEditMinutes(msg.raw.sentAtMs)
        ModalBottomSheet(onDismissRequest = { selectedMsg = null }) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FloatingReactionMenu(
                    onSelectEmoji = { emoji ->
                        onToggleReaction(msg, emoji)
                        selectedMsg = null
                    },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                SettingsRow(Icons.AutoMirrored.Rounded.Reply, "Reply", onClick = {
                    replyTarget = msg
                    editingTarget = null
                    selectedMsg = null
                })
                if (msg.isMine && msg.raw.type == "TEXT") {
                    if (canEdit) {
                        SettingsRow(Icons.Rounded.Edit, "Edit message", subtitle = "$editMinsLeft min left in edit window", onClick = {
                            editingTarget = msg
                            replyTarget = null
                            selectedMsg = null
                        })
                    } else {
                        SettingsRow(Icons.Rounded.Edit, "Edit window expired", subtitle = "Messages can only be edited within 20 minutes", iconTint = MaterialTheme.colorScheme.outline)
                    }
                }
                if (msg.isMine) {
                    SettingsRow(Icons.Rounded.Delete, "Delete for everyone", iconTint = ext.danger, onClick = {
                        onDeleteForEveryone(msg.raw.id)
                        selectedMsg = null
                    })
                }
            }
        }
    }

    if (showInteractionSheet) {
        ModalBottomSheet(onDismissRequest = { showInteractionSheet = false }) {
            InteractionPickerContent(
                onPick = { item ->
                    showInteractionSheet = false
                    onSendInteraction(item)
                }
            )
        }
    }

    if (showWallpaperSheet) {
        ModalBottomSheet(onDismissRequest = { showWallpaperSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("Custom Chat Wallpaper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ChatWallpaperPreset.entries) { preset ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                onSetWallpaper(preset.id)
                                showWallpaperSheet = false
                            }
                        ) {
                            val brush = if (preset.colors.size >= 2) Brush.verticalGradient(preset.colors)
                            else Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.background))
                            Box(
                                modifier = Modifier
                                    .size(width = 64.dp, height = 88.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(brush)
                                    .border(
                                        width = if (wallpaperValue == preset.id) 2.dp else 1.dp,
                                        color = if (wallpaperValue == preset.id) MaterialTheme.colorScheme.primary else ext.glassBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(preset.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = { wallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.Wallpaper, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Custom Photo")
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun SystemPillNotice(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Text(text = text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
        }
    }
}

@Composable
private fun InteractionMessageCard(msg: DecryptedCloudMessage, onClick: () -> Unit) {
    val item = ChatInteraction.fromId(msg.raw.encryptedBody)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = (item?.accent ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.18f),
            border = BorderStroke(1.dp, (item?.accent ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.5f)),
            modifier = Modifier.clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick)
        ) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item?.emoji ?: "✨", fontSize = 28.sp)
                Column {
                    Text(item?.label ?: "Interaction", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(formatTimeShort(msg.raw.sentAtMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloudMessageBubbleV2(
    msg: DecryptedCloudMessage,
    accent: AdaptiveChatPalette.ConversationAccent,
    onClick: () -> Unit,
    onSwipeReply: () -> Unit,
    onToggleReaction: (String) -> Unit
) {
    val ext = LocalDigiChatColors.current
    val isMine = msg.isMine
    val bubbleColor = if (isMine) accent.outgoingBubble else ext.incomingBubble
    val textColor = if (isMine) Color.White else ext.onIncomingBubble
    val shape = RoundedCornerShape(
        topStart = 18.dp, topEnd = 18.dp,
        bottomStart = if (isMine) 18.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 18.dp
    )
    var dragX by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(dragX.roundToInt(), 0) }
            .pointerInput(msg.raw.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragX > 90f) onSwipeReply()
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { _, delta ->
                        dragX = (dragX + delta).coerceIn(0f, 120f)
                    }
                )
            },
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            border = BorderStroke(0.8.dp, if (isMine) accent.outgoingBorder else ext.glassBorder.copy(alpha = 0.25f)),
            modifier = Modifier.widthIn(max = 310.dp).clip(shape).clickable(onClick = onClick)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!msg.raw.replyPreview.isNullOrBlank()) {
                    Surface(color = Color.Black.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        Text(
                            text = msg.raw.replyPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = msg.plainBody,
                    style = MaterialTheme.typography.bodyLarge,
                    fontStyle = if (msg.raw.deletedForAll) FontStyle.Italic else FontStyle.Normal,
                    color = if (msg.raw.deletedForAll) textColor.copy(alpha = 0.6f) else textColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (msg.raw.expiresAtMs > 0L && !msg.raw.deletedForAll) {
                        Text(formatRemaining(msg.raw.expiresAtMs), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.65f))
                    }
                    if (msg.raw.edited) Text("edited", style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.65f))
                    Text(formatTimeShort(msg.raw.sentAtMs), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.72f))
                    if (isMine) {
                        val (icon, tint) = when (msg.raw.status) {
                            "READ" -> Icons.Rounded.DoneAll to Color(0xFF38BDF8)
                            "DELIVERED" -> Icons.Rounded.DoneAll to textColor.copy(alpha = 0.75f)
                            else -> Icons.Rounded.Done to textColor.copy(alpha = 0.75f)
                        }
                        Icon(icon, contentDescription = msg.raw.status, tint = tint, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        // Multiple Emoji Reactions Pills
        if (msg.raw.reactions.isNotEmpty()) {
            val grouped = msg.raw.reactions.values.groupingBy { it }.eachCount()
            FlowRow(
                modifier = Modifier.padding(top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.8.dp, ext.glassBorder),
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onToggleReaction(emoji) }
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatRemaining(expiresAtMs: Long): String {
    val diffMs = (expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
    val totalHours = diffMs / 3_600_000L
    val days = totalHours / 24L
    return when {
        days >= 1L -> "${days}d left"
        totalHours >= 1L -> "${totalHours}h left"
        else -> "<1h"
    }
}
