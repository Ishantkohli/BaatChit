package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.MessageEntity
import com.example.network.SignalingState
import com.example.ui.components.GlassCard
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SecurityBadgePill
import com.example.ui.components.SettingsRow
import com.example.ui.theme.LocalDigiChatColors
import com.example.ui.viewmodel.ConversationListItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    conversations: List<ConversationListItem>,
    archivedCount: Int,
    pendingRequests: List<ContactEntity>,
    callLogs: List<CallLogEntity>,
    messageSearchResults: List<MessageEntity>,
    searchQuery: String,
    signalingState: SignalingState,
    pendingOfflineCount: Int,
    selfDisplayName: String,
    onSearchChange: (String) -> Unit,
    onOpenConversation: (String) -> Unit,
    onStartCall: (String) -> Unit,
    onOpenAddContact: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenArchived: () -> Unit,
    onOpenPrivacyDashboard: () -> Unit,
    onOpenMediaGallery: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenAppearanceSettings: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onToggleArchive: (String, Boolean) -> Unit,
    onToggleLock: (String, Boolean) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onAcceptPending: (String) -> Unit,
    onClearCallLogs: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Chats, 1=Calls, 2=Privacy/Settings
    var sheetConversation by remember { mutableStateOf<ConversationListItem?>(null) }
    val ext = LocalDigiChatColors.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        val mainContent: @Composable (Modifier) -> Unit = { mod ->
            Column(
                modifier = mod
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = when (selectedTab) {
                                    0 -> "DigiChat"
                                    1 -> "Calls"
                                    else -> "Privacy & Hub"
                                },
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            SignalingDotBadge(signalingState)
                        }
                        Text(
                            text = selfDisplayName.ifBlank { "Local Encrypted Vault" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onOpenQrScanner, modifier = Modifier.testTag("home_qr_button")) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR code")
                    }
                    IconButton(onClick = onOpenProfile, modifier = Modifier.testTag("home_profile_button")) {
                        PeerAvatar(name = selfDisplayName.ifBlank { "D" }, size = 34.dp)
                    }
                }

                if (selectedTab == 0) {
                    // Search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search chats & encrypted messages") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("home_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (pendingOfflineCount > 0) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp),
                            borderColor = ext.warning.copy(alpha = 0.45f)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = ext.warning, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "$pendingOfflineCount pending locally — waiting for peer online",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (pendingRequests.isNotEmpty()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pendingRequests.forEach { req ->
                                GlassCard(shape = RoundedCornerShape(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        PeerAvatar(req.displayName, size = 40.dp)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Request from ${req.displayName}", style = MaterialTheme.typography.titleSmall)
                                            Text(req.peerId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = { onAcceptPending(req.peerId) }) { Text("Accept") }
                                    }
                                }
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (archivedCount > 0 && searchQuery.isEmpty()) {
                            item("archived_row") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenArchived)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text("Archived Chats", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                        Text("$archivedCount", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }

                        if (conversations.isEmpty() && messageSearchResults.isEmpty()) {
                            item("empty_chats") {
                                EmptyChatsState(onOpenAddContact = onOpenAddContact, onOpenQrScanner = onOpenQrScanner)
                            }
                        } else {
                            items(conversations, key = { it.conversation.conversationId }) { item ->
                                val conv = item.conversation
                                val name = item.contact?.displayName ?: conv.peerId
                                GlassCard(
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .combinedClickable(
                                            onClick = { onOpenConversation(conv.peerId) },
                                            onLongClick = { sheetConversation = item }
                                        )
                                        .testTag("chat_item_${conv.peerId}")
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        PeerAvatar(
                                            name = name,
                                            size = 48.dp,
                                            isOnline = item.contact?.isOnline == true,
                                            isVerified = item.contact?.isVerified == true
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Text(
                                                    text = name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (conv.isPinned) {
                                                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                }
                                                if (conv.isLocked) {
                                                    Icon(Icons.Rounded.Lock, contentDescription = "Locked chat", tint = ext.warning, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = conv.lastMessagePreview.ifBlank { "End-to-end encrypted" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = formatTimeShort(conv.lastMessageTimestamp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (conv.unreadCount > 0) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary)
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${conv.unreadCount}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (messageSearchResults.isNotEmpty()) {
                            item("msg_hits_header") {
                                Text(
                                    text = "Matching encrypted messages",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                )
                            }
                            items(messageSearchResults, key = { it.messageId }) { msg ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenConversation(msg.conversationId) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(msg.bodyText, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(formatTimeShort(msg.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else if (selectedTab == 1) {
                    // Local Call History Tab
                    Column(modifier = Modifier.weight(1f)) {
                        if (callLogs.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onClearCallLogs) { Text("Clear history") }
                            }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (callLogs.isEmpty()) {
                                item("empty_calls") {
                                    GlassCard(modifier = Modifier.fillMaxWidth().padding(top = 36.dp)) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Icon(Icons.Outlined.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text("No local call history", style = MaterialTheme.typography.titleMedium)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                "Encrypted WebRTC voice calls are logged strictly on this device and never recorded.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(callLogs, key = { it.callId }) { log ->
                                    GlassCard(shape = RoundedCornerShape(18.dp), onClick = { onStartCall(log.peerId) }) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            PeerAvatar(log.peerDisplayName, size = 44.dp)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(log.peerDisplayName, style = MaterialTheme.typography.titleSmall)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    val icon = when {
                                                        log.outcome == "MISSED" -> Icons.AutoMirrored.Rounded.CallMissed
                                                        log.direction == "OUTGOING" -> Icons.AutoMirrored.Rounded.CallMade
                                                        else -> Icons.AutoMirrored.Rounded.CallReceived
                                                    }
                                                    val tint = if (log.outcome == "MISSED") ext.danger else ext.verified
                                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                                                    Text(
                                                        "${log.outcome.lowercase().replaceFirstChar { it.uppercase() }} · ${log.durationSeconds}s${if (log.usedTurnRelay) " · TURN" else " · P2P"}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { onStartCall(log.peerId) }) {
                                                Icon(Icons.Rounded.Call, contentDescription = "Call back", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Privacy & Settings Hub Tab
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            GlassCard(shape = RoundedCornerShape(22.dp), onClick = onOpenPrivacyDashboard) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(ext.verified.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = ext.verified, modifier = Modifier.size(26.dp))
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Privacy Dashboard", style = MaterialTheme.typography.titleMedium)
                                        Text("SQLCipher AES-256 · Zero cloud storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    SecurityBadgePill("ACTIVE", tint = ext.verified)
                                }
                            }
                        }
                        item {
                            GlassCard(shape = RoundedCornerShape(22.dp)) {
                                SettingsRow(Icons.Rounded.Lock, "Security Settings", "PIN, biometrics, FLAG_SECURE, backup & wipe", onClick = onOpenSecuritySettings)
                                SettingsRow(Icons.Rounded.Archive, "Media & Documents", "Encrypted local vault gallery", onClick = onOpenMediaGallery)
                                SettingsRow(Icons.Rounded.Schedule, "Storage Management", "DB size, retention & cache cleanup", onClick = onOpenStorageSettings)
                                SettingsRow(Icons.Rounded.Settings, "Appearance Settings", "Adaptive Light/Dark, AMOLED & glass", onClick = onOpenAppearanceSettings)
                                SettingsRow(Icons.Rounded.QrCodeScanner, "Network & Connection", "Ktor WSS URL, STUN/TURN & diagnostics", onClick = onOpenNetworkSettings)
                                SettingsRow(Icons.Rounded.PersonAdd, "About DigiChat", "Architecture, zero-storage policy & limits", onClick = onOpenAbout)
                            }
                        }
                    }
                }
            }
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                if (selectedTab == 0) {
                    FloatingActionButton(
                        onClick = onOpenAddContact,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .then(if (!useRail) Modifier else Modifier)
                            .testTag("home_fab_add_contact")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add contact")
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                            label = { Text("Chats") },
                            modifier = Modifier.testTag("nav_chats")
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.Call else Icons.Outlined.Call, contentDescription = null) },
                            label = { Text("Calls") },
                            modifier = Modifier.testTag("nav_calls")
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(if (selectedTab == 2) Icons.Rounded.Shield else Icons.Outlined.Shield, contentDescription = null) },
                            label = { Text("Privacy") },
                            modifier = Modifier.testTag("nav_privacy")
                        )
                    }
                }
            }
        ) { innerPadding ->
            if (useRail) {
                Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    NavigationRail(
                        containerColor = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(if (selectedTab == 0) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                            label = { Text("Chats") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(if (selectedTab == 1) Icons.Rounded.Call else Icons.Outlined.Call, contentDescription = null) },
                            label = { Text("Calls") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(if (selectedTab == 2) Icons.Rounded.Shield else Icons.Outlined.Shield, contentDescription = null) },
                            label = { Text("Privacy") }
                        )
                    }
                    mainContent(Modifier.weight(1f))
                }
            } else {
                mainContent(Modifier.padding(bottom = innerPadding.calculateBottomPadding()))
            }
        }
    }

    sheetConversation?.let { target ->
        ModalBottomSheet(onDismissRequest = { sheetConversation = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                SettingsRow(
                    icon = Icons.Rounded.PushPin,
                    title = if (target.conversation.isPinned) "Unpin conversation" else "Pin conversation",
                    onClick = {
                        onTogglePin(target.conversation.peerId, target.conversation.isPinned)
                        sheetConversation = null
                    }
                )
                SettingsRow(
                    icon = Icons.Rounded.Archive,
                    title = if (target.conversation.isArchived) "Unarchive conversation" else "Archive conversation",
                    onClick = {
                        onToggleArchive(target.conversation.peerId, target.conversation.isArchived)
                        sheetConversation = null
                    }
                )
                SettingsRow(
                    icon = Icons.Rounded.Lock,
                    title = if (target.conversation.isLocked) "Remove chat lock" else "Lock this chat",
                    onClick = {
                        onToggleLock(target.conversation.peerId, target.conversation.isLocked)
                        sheetConversation = null
                    }
                )
                SettingsRow(
                    icon = Icons.Rounded.Delete,
                    title = "Delete local conversation",
                    iconTint = ext.danger,
                    onClick = {
                        onDeleteConversation(target.conversation.peerId)
                        sheetConversation = null
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyChatsState(onOpenAddContact: () -> Unit, onOpenQrScanner: () -> Unit) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_chats_1798137631099) else null
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 340.dp)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, LocalDigiChatColors.current.glassBorder, RoundedCornerShape(24.dp))
        ) {
            AsyncImage(
                model = R.drawable.img_empty_chats_1798137631099,
                contentDescription = "No private chats yet",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text("Your encrypted vault is ready", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Connect directly using a DigiChat ID, invitation link, or QR code.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenAddContact)
            ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Contact", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpenQrScanner)
            ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan QR", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SignalingDotBadge(state: SignalingState) {
    val ext = LocalDigiChatColors.current
    val (color, label) = when (state) {
        is SignalingState.Connected -> ext.online to "WSS"
        is SignalingState.Connecting, is SignalingState.Reconnecting -> ext.warning to "SYNC"
        is SignalingState.Error -> ext.danger to "ERR"
        else -> MaterialTheme.colorScheme.outline to "LOCAL"
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

internal fun formatTimeShort(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
}
