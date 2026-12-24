package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.local.AppPreferences
import com.example.data.local.AvatarPreset
import com.example.data.local.HapticsHelper
import com.example.data.local.ProfileRingStyle
import com.example.data.local.UserMood
import com.example.data.remote.CloudConversation
import com.example.data.remote.CloudUserProfile
import com.example.data.remote.DirectoryEntry
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.RetentionOption
import com.example.ui.components.AnimatedRingAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.RetentionPeriodDialog
import com.example.ui.components.SecurityBadgePill
import com.example.ui.theme.LocalDigiChatColors
import com.example.ui.viewmodel.CloudUiState
import kotlin.math.roundToInt

@Composable
fun BaatChitCloudHomeScreen(
    currentUserId: String,
    preferences: AppPreferences,
    myProfile: CloudUserProfile?,
    conversationsState: CloudUiState<List<CloudConversation>>,
    pendingNewChatPeer: DirectoryEntry?,
    isLookingUpPeer: Boolean,
    feedback: String?,
    availableUpdate: GitHubReleaseInfo?,
    updateBannerDismissed: Boolean,
    onDismissUpdateBanner: () -> Unit,
    onLookupPeer: (String) -> Unit,
    onClearPendingPeer: () -> Unit,
    onStartChatWithRetention: (DirectoryEntry, Int) -> Unit,
    onOpenSelfChat: () -> Unit,
    onOpenConversation: (CloudConversation) -> Unit,
    onTogglePin: (String) -> Unit,
    onToggleArchive: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onMarkUnread: (String, Boolean) -> Unit,
    onEmergencyLock: () -> Unit,
    onOpenProfileCustomization: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAboutAndUpdates: () -> Unit,
    onSignOut: () -> Unit,
    onClearFeedback: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current
    var showNewChatDialog by remember { mutableStateOf(false) }
    var peerIdInput by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }

    val myMood = UserMood.fromId(preferences.selectedMood)
    val myRing = ProfileRingStyle.fromId(preferences.selectedRingStyle)
    val myAvatar = AvatarPreset.fromId(preferences.selectedAvatarPreset)

    pendingNewChatPeer?.let { peer ->
        RetentionPeriodDialog(
            initialDays = RetentionOption.DEFAULT_DAYS,
            confirmLabel = "Start Chat",
            onDismiss = onClearPendingPeer,
            onConfirm = { days ->
                showNewChatDialog = false
                peerIdInput = ""
                onStartChatWithRetention(peer, days)
            }
        )
    }

    if (showNewChatDialog) {
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = { Text("Start New Conversation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the other person's BaatChit ID to connect.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = peerIdInput,
                        onValueChange = { peerIdInput = it.uppercase() },
                        label = { Text("BaatChit ID") },
                        placeholder = { Text("DG-XXXX-XXXX-XXXX-XXXX") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("new_chat_peer_id_input")
                    )
                    if (feedback != null) {
                        Text(feedback, style = MaterialTheme.typography.bodySmall, color = ext.danger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onLookupPeer(peerIdInput) },
                    enabled = !isLookingUpPeer && peerIdInput.isNotBlank(),
                    modifier = Modifier.testTag("new_chat_find_button")
                ) {
                    if (isLookingUpPeer) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Next")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewChatDialog = false; onClearFeedback() }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    HapticsHelper.tick(context, ext.reducedMotion)
                    onClearFeedback()
                    showNewChatDialog = true
                },
                icon = { Icon(Icons.Rounded.AddComment, contentDescription = null) },
                text = { Text("New Chat") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(bottom = 72.dp).testTag("cloud_new_chat_fab")
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                // Translucent Liquid Glass Header
                Surface(
                    color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AnimatedRingAvatar(
                            name = myProfile?.displayName ?: "Me",
                            size = 44.dp,
                            ringStyle = myRing,
                            avatarPreset = myAvatar,
                            customAvatarUri = preferences.customAvatarUri,
                            mood = myMood,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onOpenProfileCustomization() }
                                .testTag("home_profile_avatar")
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BaatChit",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${myMood.emoji} ${myMood.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = myMood.color
                            )
                        }
                        IconButton(
                            onClick = {
                                HapticsHelper.warning(context)
                                onEmergencyLock()
                            },
                            modifier = Modifier.testTag("home_emergency_lock_button")
                        ) {
                            Icon(Icons.Rounded.Emergency, contentDescription = "Emergency lock", tint = ext.danger)
                        }
                        IconButton(onClick = onOpenQrScanner, modifier = Modifier.testTag("home_qr_button")) {
                            Icon(Icons.Rounded.QrCode, contentDescription = "QR code", tint = MaterialTheme.colorScheme.onSurface)
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("home_menu_button")) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
                            }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Profile & Customization") },
                                    leadingIcon = { Icon(Icons.Rounded.Person, null) },
                                    onClick = { menuExpanded = false; onOpenProfileCustomization() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Appearance & Sounds") },
                                    leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                                    onClick = { menuExpanded = false; onOpenAppearance() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Security & App Lock") },
                                    leadingIcon = { Icon(Icons.Rounded.Security, null) },
                                    onClick = { menuExpanded = false; onOpenSecurity() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Updates & About (v1.0)") },
                                    leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null) },
                                    onClick = { menuExpanded = false; onOpenAboutAndUpdates() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sign Out") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ExitToApp, null, tint = ext.danger) },
                                    onClick = { menuExpanded = false; onSignOut() }
                                )
                            }
                        }
                    }
                }

                // GitHub Releases Update Banner
                if (availableUpdate != null && !updateBannerDismissed) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Update available: ${availableUpdate.tagName}", style = MaterialTheme.typography.titleSmall)
                                Text(availableUpdate.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = {
                                val target = availableUpdate.apkDownloadUrl ?: availableUpdate.htmlUrl
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                            }) { Text("Update") }
                            IconButton(onClick = onDismissUpdateBanner) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // My BaatChit ID + Notes to Self Quick Strip
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (myProfile != null) {
                        GlassCard(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("BaatChit ID", myProfile.baatChitId))
                                HapticsHelper.tick(context, ext.reducedMotion)
                            }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Your ID (tap copy)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        myProfile.baatChitId,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy ID", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    GlassCard(
                        shape = RoundedCornerShape(18.dp),
                        onClick = {
                            HapticsHelper.tick(context, ext.reducedMotion)
                            onOpenSelfChat()
                        },
                        modifier = Modifier.testTag("home_self_chat_card")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.EditNote, contentDescription = null, tint = ext.verified, modifier = Modifier.size(20.dp))
                            Text("Notes to Self", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Active / Archived Filter Row
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showArchived,
                        onClick = { showArchived = false },
                        label = { Text("Chats") }
                    )
                    FilterChip(
                        selected = showArchived,
                        onClick = { showArchived = true },
                        label = { Text("Archived (${preferences.archivedConversationIds.size})") },
                        leadingIcon = { Icon(Icons.Rounded.Archive, null, modifier = Modifier.size(16.dp)) }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        "Swipe rows to pin / archive",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Conversations list
                when (conversationsState) {
                    is CloudUiState.Loading -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is CloudUiState.Error -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            GlassCard {
                                Text("Connection issue", style = MaterialTheme.typography.titleMedium, color = ext.danger)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(conversationsState.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    is CloudUiState.Success -> {
                        val filtered = conversationsState.data
                            .filter { conv ->
                                val isArch = conv.id in preferences.archivedConversationIds
                                if (showArchived) isArch else !isArch
                            }
                            .sortedWith(
                                compareByDescending<CloudConversation> { it.isSelfChat(currentUserId) }
                                    .thenByDescending { it.id in preferences.pinnedConversationIds }
                                    .thenByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt }
                            )

                        if (filtered.isEmpty()) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        if (showArchived) "No archived chats" else "Start your first BaatChit",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        if (showArchived) "Swipe left on any conversation to archive it."
                                        else "Tap New Chat and enter a friend's BaatChit ID, or tap Notes to Self for private reminders.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 92.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filtered, key = { it.id }) { conv ->
                                    SwipeableConversationRow(
                                        conv = conv,
                                        currentUserId = currentUserId,
                                        isPinned = conv.id in preferences.pinnedConversationIds,
                                        isArchived = conv.id in preferences.archivedConversationIds,
                                        isLocked = conv.id in preferences.lockedConversationIds,
                                        isUnread = conv.id in preferences.unreadConversationIds,
                                        onClick = { onOpenConversation(conv) },
                                        onTogglePin = { onTogglePin(conv.id) },
                                        onToggleArchive = { onToggleArchive(conv.id) },
                                        onToggleUnread = { onMarkUnread(conv.id, conv.id !in preferences.unreadConversationIds) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating Translucent Liquid Glass Bottom Navigation Bar
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = if (ext.glassEnabled) ext.glassSurface.copy(alpha = 0.9f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, ext.glassBorder),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassNavItem(Icons.AutoMirrored.Rounded.Chat, "Chats", selected = true) { showArchived = false }
                    GlassNavItem(Icons.Rounded.EditNote, "Notes", selected = false, onClick = onOpenSelfChat)
                    GlassNavItem(Icons.Rounded.Person, "Profile", selected = false, onClick = onOpenProfileCustomization)
                    GlassNavItem(Icons.Rounded.Security, "Security", selected = false, onClick = onOpenSecurity)
                }
            }
        }
    }
}

@Composable
private fun GlassNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun SwipeableConversationRow(
    conv: CloudConversation,
    currentUserId: String,
    isPinned: Boolean,
    isArchived: Boolean,
    isLocked: Boolean,
    isUnread: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleUnread: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current
    val peerName = conv.peerDisplayName(currentUserId)
    val days = conv.retentionDaysInt()
    val isSelf = conv.isSelfChat(currentUserId)
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Box(modifier = Modifier.fillMaxWidth()) {
        // Swipe background hints
        Row(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    when {
                        dragOffset > 25f -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        dragOffset < -25f -> ext.warning.copy(alpha = 0.25f)
                        else -> Color.Transparent
                    }
                )
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(Icons.Rounded.PushPin, contentDescription = "Pin", tint = MaterialTheme.colorScheme.primary)
            Icon(
                if (isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                contentDescription = "Archive",
                tint = ext.warning
            )
        }

        GlassCard(
            shape = RoundedCornerShape(18.dp),
            onClick = onClick,
            borderColor = if (isUnread) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else null,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragOffset.roundToInt(), 0) }
                .pointerInput(conv.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragOffset > 140f) {
                                HapticsHelper.tick(context, ext.reducedMotion)
                                onTogglePin()
                            } else if (dragOffset < -140f) {
                                HapticsHelper.tick(context, ext.reducedMotion)
                                onToggleArchive()
                            }
                            dragOffset = 0f
                        },
                        onDragCancel = { dragOffset = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragOffset = (dragOffset + dragAmount).coerceIn(-210f, 210f)
                        }
                    )
                }
                .testTag("cloud_conv_${conv.id}")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedRingAvatar(
                    name = peerName,
                    size = 48.dp,
                    ringStyle = if (isSelf) ProfileRingStyle.EMERALD else ProfileRingStyle.ICE_BLUE,
                    avatarPreset = if (isSelf) AvatarPreset.SHIELD else AvatarPreset.INITIALS
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = peerName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isPinned) Icon(Icons.Rounded.PushPin, "Pinned", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        if (isLocked) Icon(Icons.Rounded.Lock, "Locked chat", tint = ext.verified, modifier = Modifier.size(14.dp))
                        if (isUnread) {
                            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                        SecurityBadgePill(
                            label = "${days}d",
                            icon = Icons.Rounded.AutoDelete,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isLocked) "Locked conversation · tap to unlock" else conv.lastMessagePreview.ifBlank { "End-to-end encrypted" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onToggleUnread, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.MarkChatUnread,
                                contentDescription = "Mark unread",
                                tint = if (isUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
