package com.example

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ui.navigation.DigiChatRoute
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddContactScreen
import com.example.ui.screens.AppLockOverlay
import com.example.ui.screens.AppearanceSettingsScreen
import com.example.ui.screens.ArchivedChatsScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.CreateIdentityScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.MediaDocumentsScreen
import com.example.ui.screens.NetworkSettingsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivacyDashboardScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SecuritySettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StorageManagementScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.screens.VoiceCallingScreen
import com.example.ui.theme.DigiChatTheme
import com.example.ui.viewmodel.AppStateViewModel
import com.example.ui.viewmodel.ConversationViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.VoiceCallViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private var pendingInviteDeepLink: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingInviteDeepLink = extractInviteLink(intent)

        setContent {
            val appVm: AppStateViewModel = hiltViewModel()
            val prefs by appVm.preferences.collectAsStateWithLifecycle()
            val identity by appVm.identity.collectAsStateWithLifecycle()
            val isLocked by appVm.isLocked.collectAsStateWithLifecycle()
            val pinError by appVm.pinError.collectAsStateWithLifecycle()
            val isInitialized by appVm.isInitialized.collectAsStateWithLifecycle()

            // Reserve FLAG_SECURE strictly for explicit screenshot/recording blocking so screen
            // mirroring and streaming emulators remain visible by default. Use API 33+
            // setRecentsScreenshotEnabled for recents thumbnail redaction without blanking display.
            LaunchedEffect(prefs.screenshotBlocked, prefs.hideInRecents) {
                if (prefs.screenshotBlocked) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(!prefs.hideInRecents)
                }
            }

            // Auto-lock lifecycle hook
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> appVm.onAppBackgrounded()
                        Lifecycle.Event.ON_START -> appVm.onAppResumed()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            DigiChatTheme(
                themeMode = prefs.themeMode,
                glassEnabled = prefs.glassEffectsEnabled
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DigiChatNavGraph(
                        appVm = appVm,
                        isInitialized = isInitialized,
                        hasIdentity = identity != null,
                        pendingDeepLink = pendingInviteDeepLink,
                        onDeepLinkConsumed = { pendingInviteDeepLink = null }
                    )

                    Crossfade(targetState = isLocked && identity != null, label = "lock_gate") { locked ->
                        if (locked) {
                            AppLockOverlay(
                                biometricEnabled = identity?.biometricEnabled == true && appVm.canUseBiometrics(),
                                errorText = pinError,
                                onVerifyPin = { pin -> appVm.verifyAndUnlock(pin) },
                                onBiometricTrigger = { activity ->
                                    appVm.appLockManager.promptBiometric(
                                        activity = activity,
                                        onSuccess = { appVm.clearPinError() },
                                        onError = { /* user can fall back to PIN */ }
                                    )
                                },
                                onClearError = { appVm.clearPinError() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingInviteDeepLink = extractInviteLink(intent)
    }

    private fun extractInviteLink(intent: Intent?): String? {
        val data = intent?.data ?: return null
        return if (data.scheme.equals("digichat", ignoreCase = true) &&
            data.host.equals("invite", ignoreCase = true)
        ) {
            data.toString()
        } else null
    }
}

@Composable
private fun DigiChatNavGraph(
    appVm: AppStateViewModel,
    isInitialized: Boolean,
    hasIdentity: Boolean,
    pendingDeepLink: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val prefs by appVm.preferences.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        appVm.incomingCallEvent.collect { peerId ->
            navController.navigate(DigiChatRoute.IncomingCall(peerId)) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = DigiChatRoute.Splash
    ) {
        composable<DigiChatRoute.Splash> {
            SplashScreen(
                isInitialized = isInitialized,
                hasIdentity = hasIdentity,
                onNavigate = { exists ->
                    val dest = if (exists) DigiChatRoute.Home else DigiChatRoute.Onboarding
                    navController.navigate(dest) {
                        popUpTo(DigiChatRoute.Splash) { inclusive = true }
                    }
                }
            )
        }

        composable<DigiChatRoute.Onboarding> {
            OnboardingScreen(
                onFinish = {
                    navController.navigate(DigiChatRoute.CreateIdentity) {
                        popUpTo(DigiChatRoute.Onboarding) { inclusive = true }
                    }
                }
            )
        }

        composable<DigiChatRoute.CreateIdentity> {
            CreateIdentityScreen(
                canUseBiometrics = appVm.canUseBiometrics(),
                onCreate = { name, pin, biometric, avatar, onErr ->
                    appVm.createIdentity(
                        displayName = name,
                        pin = pin,
                        enableBiometric = biometric,
                        avatarUri = avatar,
                        onSuccess = {
                            navController.navigate(DigiChatRoute.Home) {
                                popUpTo(DigiChatRoute.CreateIdentity) { inclusive = true }
                            }
                        },
                        onError = onErr
                    )
                }
            )
        }

        composable<DigiChatRoute.Home> {
            val vm: HomeViewModel = hiltViewModel()
            val conversations by vm.activeConversations.collectAsStateWithLifecycle()
            val archived by vm.archivedConversations.collectAsStateWithLifecycle()
            val pending by vm.pendingIncomingContacts.collectAsStateWithLifecycle()
            val callLogs by vm.callLogs.collectAsStateWithLifecycle()
            val searchHits by vm.messageSearchResults.collectAsStateWithLifecycle()
            val query by vm.searchQuery.collectAsStateWithLifecycle()
            val sigState by vm.signalingState.collectAsStateWithLifecycle()
            val offlineCount by vm.pendingOfflineCount.collectAsStateWithLifecycle()
            val id by vm.identity.collectAsStateWithLifecycle()

            LaunchedEffect(pendingDeepLink) {
                if (pendingDeepLink != null) {
                    vm.addContactFromInviteLink(pendingDeepLink) { peerId ->
                        navController.navigate(DigiChatRoute.Conversation(peerId))
                    }
                    onDeepLinkConsumed()
                }
            }

            HomeScreen(
                conversations = conversations,
                archivedCount = archived.size,
                pendingRequests = pending,
                callLogs = callLogs,
                messageSearchResults = searchHits,
                searchQuery = query,
                signalingState = sigState,
                pendingOfflineCount = offlineCount,
                selfDisplayName = id?.displayName ?: "",
                onSearchChange = vm::setSearchQuery,
                onOpenConversation = { peerId -> navController.navigate(DigiChatRoute.Conversation(peerId)) },
                onStartCall = { peerId -> navController.navigate(DigiChatRoute.VoiceCall(peerId, false)) },
                onOpenAddContact = { navController.navigate(DigiChatRoute.AddContact) },
                onOpenQrScanner = { navController.navigate(DigiChatRoute.QrScanner) },
                onOpenProfile = { navController.navigate(DigiChatRoute.UserProfile(null)) },
                onOpenArchived = { navController.navigate(DigiChatRoute.ArchivedChats) },
                onOpenPrivacyDashboard = { navController.navigate(DigiChatRoute.PrivacyDashboard) },
                onOpenMediaGallery = { navController.navigate(DigiChatRoute.MediaDocuments(null)) },
                onOpenSecuritySettings = { navController.navigate(DigiChatRoute.SecuritySettings) },
                onOpenStorageSettings = { navController.navigate(DigiChatRoute.StorageManagement) },
                onOpenAppearanceSettings = { navController.navigate(DigiChatRoute.AppearanceSettings) },
                onOpenNetworkSettings = { navController.navigate(DigiChatRoute.NetworkSettings) },
                onOpenAbout = { navController.navigate(DigiChatRoute.About) },
                onTogglePin = vm::togglePinned,
                onToggleArchive = vm::toggleArchived,
                onToggleLock = vm::toggleChatLocked,
                onDeleteConversation = vm::deleteConversation,
                onAcceptPending = vm::acceptPendingContact,
                onClearCallLogs = vm::clearCallLogs
            )
        }

        composable<DigiChatRoute.Conversation> { entry ->
            val route = entry.toRoute<DigiChatRoute.Conversation>()
            val vm: ConversationViewModel = hiltViewModel()
            val id by vm.identity.collectAsStateWithLifecycle()
            val contact by vm.contact.collectAsStateWithLifecycle()
            val conv by vm.conversation.collectAsStateWithLifecycle()
            val messages by vm.messages.collectAsStateWithLifecycle()
            val connectedPeers by vm.connectedPeers.collectAsStateWithLifecycle()
            val typingPeers by vm.typingPeers.collectAsStateWithLifecycle()
            val reply by vm.replyTarget.collectAsStateWithLifecycle()
            val edit by vm.editingTarget.collectAsStateWithLifecycle()
            val recording by vm.isRecordingVoice.collectAsStateWithLifecycle()
            val playingId by vm.playingMessageId.collectAsStateWithLifecycle()
            val banner by vm.statusBanner.collectAsStateWithLifecycle()
            val sigState by vm.signalingState.collectAsStateWithLifecycle()

            ConversationScreen(
                peerId = route.peerId,
                selfUserId = id?.userId ?: "",
                contact = contact,
                messages = messages,
                isPeerConnected = route.peerId in connectedPeers,
                isPeerTyping = route.peerId in typingPeers,
                signalingState = sigState,
                disappearingSeconds = conv?.disappearingSeconds ?: 0,
                incognitoKeyboard = prefs.incognitoKeyboard,
                replyTarget = reply,
                editingTarget = edit,
                isRecordingVoice = recording,
                playingMessageId = playingId,
                statusBanner = banner,
                safetyNumber = vm.computeSafetyNumber(),
                parseReactions = vm::parseReactions,
                onOpen = { vm.openConversation(route.peerId) },
                onClose = vm::closeConversation,
                onBack = { navController.popBackStack() },
                onStartCall = { navController.navigate(DigiChatRoute.VoiceCall(route.peerId, false)) },
                onOpenPeerProfile = { navController.navigate(DigiChatRoute.UserProfile(route.peerId)) },
                onOpenMediaGallery = { navController.navigate(DigiChatRoute.MediaDocuments(route.peerId)) },
                onOpenNetworkSettings = { navController.navigate(DigiChatRoute.NetworkSettings) },
                onRetryConnect = vm::retryConnect,
                onDraftChanged = vm::onDraftChanged,
                onSendText = vm::sendText,
                onSendMedia = vm::sendMediaFromUri,
                onToggleVoiceRecord = vm::toggleVoiceRecording,
                onCancelVoiceRecord = vm::cancelVoiceRecording,
                onTogglePlayVoice = vm::togglePlayVoiceNote,
                onSetReply = vm::setReplyTarget,
                onSetEdit = vm::setEditingTarget,
                onToggleReaction = vm::toggleReaction,
                onDeleteMessage = vm::deleteMessage,
                onSetDisappearing = vm::setDisappearingTimer,
                onToggleVerify = vm::toggleVerifyPeer,
                onClearBanner = vm::clearBanner
            )
        }

        composable<DigiChatRoute.VoiceCall> { entry ->
            val route = entry.toRoute<DigiChatRoute.VoiceCall>()
            val vm: VoiceCallViewModel = hiltViewModel()
            val callState by vm.callState.collectAsStateWithLifecycle()

            VoiceCallingScreen(
                peerId = route.peerId,
                isIncoming = route.isIncoming,
                callState = callState,
                onStartCall = { vm.startCall(route.peerId) },
                onToggleMute = vm::toggleMute,
                onCycleAudioRoute = vm::cycleAudioRoute,
                onHangUp = vm::hangUp,
                onClose = { navController.popBackStack() }
            )
        }

        composable<DigiChatRoute.IncomingCall> { entry ->
            val route = entry.toRoute<DigiChatRoute.IncomingCall>()
            val vm: VoiceCallViewModel = hiltViewModel()
            val callState by vm.callState.collectAsStateWithLifecycle()

            IncomingCallScreen(
                peerId = route.peerId,
                peerName = callState.peerDisplayName,
                onAccept = {
                    vm.acceptCall(route.peerId)
                    navController.navigate(DigiChatRoute.VoiceCall(route.peerId, true)) {
                        popUpTo(DigiChatRoute.IncomingCall(route.peerId)) { inclusive = true }
                    }
                },
                onDecline = {
                    vm.declineCall(route.peerId)
                    navController.popBackStack()
                }
            )
        }

        composable<DigiChatRoute.AddContact> {
            val vm: HomeViewModel = hiltViewModel()
            val id by vm.identity.collectAsStateWithLifecycle()
            val feedback by vm.contactFeedback.collectAsStateWithLifecycle()

            AddContactScreen(
                myInviteLink = vm.buildMyInviteLink(),
                myUserId = id?.userId ?: "",
                feedback = feedback,
                onBack = { navController.popBackStack() },
                onOpenQrScanner = { navController.navigate(DigiChatRoute.QrScanner) },
                onAddById = { peerId, alias ->
                    vm.addContactById(peerId, alias) { addedId ->
                        navController.navigate(DigiChatRoute.Conversation(addedId))
                    }
                },
                onAddByInvite = { link ->
                    vm.addContactFromInviteLink(link) { addedId ->
                        navController.navigate(DigiChatRoute.Conversation(addedId))
                    }
                },
                onClearFeedback = vm::clearFeedback
            )
        }

        composable<DigiChatRoute.QrScanner> {
            val vm: HomeViewModel = hiltViewModel()
            val id by vm.identity.collectAsStateWithLifecycle()

            QrScannerScreen(
                myInviteLink = vm.buildMyInviteLink(),
                myUserId = id?.userId ?: "",
                myFingerprint = id?.keyFingerprint ?: "",
                onBack = { navController.popBackStack() },
                onScannedInvite = { raw ->
                    vm.addContactFromInviteLink(raw) { addedId ->
                        navController.navigate(DigiChatRoute.Conversation(addedId)) {
                            popUpTo(DigiChatRoute.QrScanner) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable<DigiChatRoute.UserProfile> { entry ->
            val route = entry.toRoute<DigiChatRoute.UserProfile>()
            val homeVm: HomeViewModel = hiltViewModel()
            val settingsVm: SettingsViewModel = hiltViewModel()
            val id by settingsVm.identity.collectAsStateWithLifecycle()
            val contacts by homeVm.allContacts.collectAsStateWithLifecycle()
            val peer = route.peerId?.let { pid -> contacts.firstOrNull { it.peerId == pid } }

            UserProfileScreen(
                selfIdentity = id,
                peerContact = peer,
                onBack = { navController.popBackStack() },
                onUpdateSelfName = { settingsVm.updateProfile(it) },
                onToggleVerifyPeer = { peer?.let { homeVm.markVerified(it.peerId, !it.isVerified) } },
                onToggleBlockPeer = { peer?.let { homeVm.blockContact(it.peerId, !it.isBlocked) } }
            )
        }

        composable<DigiChatRoute.MediaDocuments> { entry ->
            val route = entry.toRoute<DigiChatRoute.MediaDocuments>()
            val vm: SettingsViewModel = hiltViewModel()
            val allMedia by vm.allMedia.collectAsStateWithLifecycle()
            val scoped = if (route.conversationId != null) {
                allMedia.filter { it.conversationId == route.conversationId }
            } else allMedia

            MediaDocumentsScreen(
                attachments = scoped,
                onBack = { navController.popBackStack() }
            )
        }

        composable<DigiChatRoute.ArchivedChats> {
            val vm: HomeViewModel = hiltViewModel()
            val archived by vm.archivedConversations.collectAsStateWithLifecycle()

            ArchivedChatsScreen(
                archived = archived,
                onBack = { navController.popBackStack() },
                onOpenConversation = { navController.navigate(DigiChatRoute.Conversation(it)) },
                onUnarchive = { vm.toggleArchived(it, true) }
            )
        }

        composable<DigiChatRoute.PrivacyDashboard> {
            val vm: SettingsViewModel = hiltViewModel()
            val id by vm.identity.collectAsStateWithLifecycle()
            val stats by vm.storageStats.collectAsStateWithLifecycle()
            val events by vm.auditEvents.collectAsStateWithLifecycle()
            val offline by vm.pendingOfflineCount.collectAsStateWithLifecycle()

            PrivacyDashboardScreen(
                preferences = prefs,
                identity = id,
                storageStats = stats,
                auditEvents = events,
                pendingOfflineCount = offline,
                onBack = { navController.popBackStack() },
                onOpenSecuritySettings = { navController.navigate(DigiChatRoute.SecuritySettings) }
            )
        }

        composable<DigiChatRoute.SecuritySettings> {
            val vm: SettingsViewModel = hiltViewModel()
            val id by vm.identity.collectAsStateWithLifecycle()
            val feedback by vm.feedback.collectAsStateWithLifecycle()

            SecuritySettingsScreen(
                preferences = prefs,
                identity = id,
                feedback = feedback,
                onBack = { navController.popBackStack() },
                onSetScreenshotBlocked = vm::setScreenshotBlocked,
                onSetHideInRecents = vm::setHideInRecents,
                onSetHideNotifPreviews = vm::setHideNotificationPreviews,
                onSetIncognitoKeyboard = vm::setIncognitoKeyboard,
                onSetBiometric = vm::setBiometricEnabled,
                onSetAutoLockSeconds = vm::setAutoLockSeconds,
                onChangePin = vm::changePin,
                onExportBackup = vm::exportEncryptedBackup,
                onWipeAll = {
                    vm.wipeAllDataAndKeys {
                        navController.navigate(DigiChatRoute.Onboarding) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                },
                onClearFeedback = vm::clearFeedback
            )
        }

        composable<DigiChatRoute.StorageManagement> {
            val vm: SettingsViewModel = hiltViewModel()
            val stats by vm.storageStats.collectAsStateWithLifecycle()
            val total by vm.totalMessageCount.collectAsStateWithLifecycle()
            val feedback by vm.feedback.collectAsStateWithLifecycle()

            StorageManagementScreen(
                stats = stats,
                preferences = prefs,
                totalMessages = total,
                feedback = feedback,
                onBack = { navController.popBackStack() },
                onSetCompressMedia = vm::setCompressMedia,
                onSetAutoDeleteDays = vm::setAutoDeleteDays,
                onClearMediaCache = vm::clearMediaCache
            )
        }

        composable<DigiChatRoute.AppearanceSettings> {
            val vm: SettingsViewModel = hiltViewModel()
            AppearanceSettingsScreen(
                preferences = prefs,
                onBack = { navController.popBackStack() },
                onSelectTheme = vm::setThemeMode,
                onToggleGlass = vm::setGlassEnabled
            )
        }

        composable<DigiChatRoute.NetworkSettings> {
            val vm: SettingsViewModel = hiltViewModel()
            val sigState by vm.signalingState.collectAsStateWithLifecycle()
            val latency by vm.signalingLatencyMs.collectAsStateWithLifecycle()
            val probing by vm.isProbing.collectAsStateWithLifecycle()
            val probeResult by vm.probeResult.collectAsStateWithLifecycle()
            val feedback by vm.feedback.collectAsStateWithLifecycle()

            NetworkSettingsScreen(
                preferences = prefs,
                signalingState = sigState,
                latencyMs = latency,
                isProbing = probing,
                probeResult = probeResult,
                feedback = feedback,
                onBack = { navController.popBackStack() },
                onSave = vm::saveNetworkConfig,
                onProbe = vm::probeSignalingServer
            )
        }

        composable<DigiChatRoute.About> {
            AboutScreen(onBack = { navController.popBackStack() })
        }
    }
}
