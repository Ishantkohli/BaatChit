package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AppPreferences
import com.example.data.local.AppPreferencesStore
import com.example.data.remote.FirestoreRelayRepository
import com.example.data.remote.GitHubUpdateChecker
import com.example.data.remote.signOutBaatChit
import com.example.security.CryptoEngine
import com.example.security.KeystoreManager
import com.example.ui.components.BaatChitAnimatedLaunchSplash
import com.example.ui.components.DynamicNotificationPill
import com.example.ui.components.PillNotification
import com.example.ui.navigation.DigiChatRoute
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddContactScreen
import com.example.ui.screens.AppLockOverlay
import com.example.ui.screens.AppearanceSettingsScreen
import com.example.ui.screens.ArchivedChatsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BaatChitCloudConversationScreen
import com.example.ui.screens.BaatChitCloudHomeScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.CreateIdentityScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.MediaDocumentsScreen
import com.example.ui.screens.NetworkSettingsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PrivacyDashboardScreen
import com.example.ui.screens.ProfileCustomizationScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SecuritySettingsScreen
import com.example.ui.screens.SetupAppLockScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StorageManagementScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.screens.VoiceCallingScreen
import com.example.ui.theme.DigiChatTheme
import com.example.ui.viewmodel.AppStateViewModel
import com.example.ui.viewmodel.CloudChatViewModel
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.ConversationViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.VoiceCallViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var relayRepository: FirestoreRelayRepository
    @Inject lateinit var keystoreManager: KeystoreManager
    @Inject lateinit var preferencesStore: AppPreferencesStore
    @Inject lateinit var updateChecker: GitHubUpdateChecker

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
            val preferencesLoaded by appVm.preferencesLoaded.collectAsStateWithLifecycle()

            var showLaunchSplash by remember { mutableStateOf(true) }
            var emergencyLocked by remember { mutableStateOf(false) }
            var checkedColdStartLock by remember { mutableStateOf(false) }
            var cloudPinError by remember { mutableStateOf<String?>(null) }
            var lastBackgroundedMs by remember { mutableLongStateOf(0L) }
            var pendingLockedChatNav by remember { mutableStateOf<(() -> Unit)?>(null) }

            var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            // Screenshot & screen-recording restriction is ALWAYS ON by default (removed from settings).
            LaunchedEffect(prefs.hideInRecents) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(!prefs.hideInRecents)
                }
            }

            // Cold-start auto-lock check (persisted across closing/killing the app)
            LaunchedEffect(preferencesLoaded, currentUser?.uid) {
                if (preferencesLoaded && !checkedColdStartLock) {
                    checkedColdStartLock = true
                    if (currentUser != null && prefs.cloudPinHash.isNotBlank()) {
                        val elapsedSec = if (prefs.lastBackgroundedMs > 0L) {
                            (System.currentTimeMillis() - prefs.lastBackgroundedMs) / 1000L
                        } else Long.MAX_VALUE
                        if (prefs.autoLockSeconds == 0 || elapsedSec >= prefs.autoLockSeconds) {
                            emergencyLocked = true
                        }
                    }
                }
            }

            // Automatic Application Lock after backgrounding / closing app
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, prefs.autoLockSeconds, prefs.cloudPinHash) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            lastBackgroundedMs = System.currentTimeMillis()
                            appVm.onAppBackgrounded()
                        }
                        Lifecycle.Event.ON_START -> {
                            appVm.onAppResumed()
                            if (prefs.cloudPinHash.isNotBlank()) {
                                val bgRef = if (lastBackgroundedMs > 0L) lastBackgroundedMs else prefs.lastBackgroundedMs
                                if (bgRef > 0L) {
                                    val elapsedSec = (System.currentTimeMillis() - bgRef) / 1000L
                                    if (prefs.autoLockSeconds == 0 || elapsedSec >= prefs.autoLockSeconds) {
                                        emergencyLocked = true
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val verifyCloudPin: (String) -> Boolean = { entered ->
                if (prefs.cloudPinHash.isBlank() || prefs.cloudPinSalt.isBlank()) {
                    true
                } else {
                    val saltBytes = hexToBytes(prefs.cloudPinSalt)
                    val hashBytes = hexToBytes(prefs.cloudPinHash)
                    CryptoEngine.verifyPin(entered, saltBytes, hashBytes, CryptoEngine.DEFAULT_PBKDF2_ITERATIONS)
                }
            }

            DigiChatTheme(
                themeMode = prefs.themeMode,
                glassEnabled = prefs.glassEffectsEnabled,
                reducedMotion = prefs.reducedMotionEnabled
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (showLaunchSplash) {
                        BaatChitAnimatedLaunchSplash(onFinished = { showLaunchSplash = false })
                    } else {
                        val signedInUser = currentUser
                        if (signedInUser == null) {
                            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
                        } else if (!preferencesLoaded) {
                            BaatChitAnimatedLaunchSplash(onFinished = {})
                        } else if (prefs.cloudPinHash.isBlank()) {
                            SetupAppLockScreen(
                                canUseBiometrics = appVm.canUseBiometrics(),
                                initialAutoLockSeconds = prefs.autoLockSeconds,
                                onSaveLock = { pin, bioEnabled, timeoutSec ->
                                    appVm.saveInitialCloudLock(pin, bioEnabled, timeoutSec)
                                }
                            )
                        } else {
                            key(signedInUser.uid) {
                                val appCtx = applicationContext
                                val fallbackName = signedInUser.displayName?.takeIf { it.isNotBlank() }
                                    ?: signedInUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                                    ?: signedInUser.phoneNumber?.takeIf { it.isNotBlank() }
                                    ?: "BaatChit User"
                                val cloudVm: CloudChatViewModel = viewModel(
                                    key = signedInUser.uid,
                                    factory = viewModelFactory {
                                        initializer {
                                            CloudChatViewModel(
                                                appContext = appCtx,
                                                currentUserId = signedInUser.uid,
                                                currentUserDisplayName = fallbackName,
                                                relayRepository = relayRepository,
                                                keystoreManager = keystoreManager,
                                                preferencesStore = preferencesStore,
                                                updateChecker = updateChecker
                                            )
                                        }
                                    }
                                )
                                val pill by cloudVm.pillNotification.collectAsStateWithLifecycle()

                                DigiChatNavGraph(
                                    appVm = appVm,
                                    cloudVm = cloudVm,
                                    prefs = prefs,
                                    isInitialized = isInitialized,
                                    hasIdentity = identity != null,
                                    pendingDeepLink = pendingInviteDeepLink,
                                    onDeepLinkConsumed = { pendingInviteDeepLink = null },
                                    onEmergencyLock = {
                                        if (prefs.cloudPinHash.isNotBlank() || identity != null) {
                                            emergencyLocked = true
                                        } else {
                                            cloudVm.showPill(
                                                title = "Set a PIN first",
                                                subtitle = "Open Security & App Lock to enable Emergency Lock",
                                                emoji = "🔐",
                                                accent = Color(0xFFF97316)
                                            )
                                        }
                                    },
                                    onRequireChatUnlock = { proceed ->
                                        if (prefs.cloudPinHash.isBlank()) {
                                            cloudVm.showPill("Set a PIN to protect locked chats", "Open Security & App Lock", "🔒", Color(0xFFF97316))
                                            proceed()
                                        } else {
                                            pendingLockedChatNav = proceed
                                        }
                                    }
                                )

                                // Global Dynamic Notification Pill
                                DynamicNotificationPill(
                                    notification = pill,
                                    onDismiss = cloudVm::dismissPill,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        }
                    }

                    // Individual Chat Lock OR Emergency / Auto App Lock Overlay
                    val showCloudLock = !showLaunchSplash && currentUser != null && (emergencyLocked || pendingLockedChatNav != null)
                    Crossfade(targetState = showCloudLock, label = "cloud_lock_gate") { locked ->
                        if (locked) {
                            AppLockOverlay(
                                biometricEnabled = prefs.cloudBiometricEnabled && appVm.canUseBiometrics(),
                                errorText = cloudPinError,
                                onVerifyPin = { pin ->
                                    if (verifyCloudPin(pin)) {
                                        cloudPinError = null
                                        emergencyLocked = false
                                        pendingLockedChatNav?.invoke()
                                        pendingLockedChatNav = null
                                    } else {
                                        cloudPinError = "Incorrect PIN. Please try again."
                                    }
                                },
                                onBiometricTrigger = { activity ->
                                    appVm.appLockManager.promptBiometric(
                                        activity = activity,
                                        onSuccess = {
                                            cloudPinError = null
                                            emergencyLocked = false
                                            pendingLockedChatNav?.invoke()
                                            pendingLockedChatNav = null
                                        },
                                        onError = { /* allow PIN fallback */ }
                                    )
                                },
                                onClearError = { cloudPinError = null }
                            )
                        }
                    }

                    // Legacy local vault lock overlay (only when legacy Room identity exists)
                    Crossfade(
                        targetState = !showLaunchSplash && !showCloudLock && currentUser != null && isLocked && identity != null,
                        label = "lock_gate"
                    ) { locked ->
                        if (locked) {
                            AppLockOverlay(
                                biometricEnabled = identity?.biometricEnabled == true && appVm.canUseBiometrics(),
                                errorText = pinError,
                                onVerifyPin = { pin -> appVm.verifyAndUnlock(pin) },
                                onBiometricTrigger = { activity ->
                                    appVm.appLockManager.promptBiometric(
                                        activity = activity,
                                        onSuccess = { appVm.clearPinError() },
                                        onError = { /* allow PIN fallback */ }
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

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        if (clean.length % 2 != 0) return ByteArray(0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

@Composable
private fun DigiChatNavGraph(
    appVm: AppStateViewModel,
    cloudVm: CloudChatViewModel,
    prefs: AppPreferences,
    isInitialized: Boolean,
    hasIdentity: Boolean,
    pendingDeepLink: String?,
    onDeepLinkConsumed: () -> Unit,
    onEmergencyLock: () -> Unit,
    onRequireChatUnlock: (() -> Unit) -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        appVm.incomingCallEvent.collect { peerId ->
            navController.navigate(DigiChatRoute.IncomingCall(peerId)) {
                launchSingleTop = true
            }
        }
    }

    val reduced = prefs.reducedMotionEnabled
    NavHost(
        navController = navController,
        startDestination = DigiChatRoute.Home,
        enterTransition = {
            if (reduced) fadeIn(tween(120)) else slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(260))
        },
        exitTransition = {
            if (reduced) fadeOut(tween(100)) else slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(220))
        },
        popEnterTransition = {
            if (reduced) fadeIn(tween(120)) else slideInHorizontally(tween(240)) { -it / 4 } + fadeIn(tween(240))
        },
        popExitTransition = {
            if (reduced) fadeOut(tween(100)) else slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(220))
        }
    ) {
        composable<DigiChatRoute.Splash> {
            SplashScreen(
                isInitialized = isInitialized,
                hasIdentity = hasIdentity,
                onNavigate = {
                    navController.navigate(DigiChatRoute.Home) {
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
            val myProfile by cloudVm.myProfile.collectAsStateWithLifecycle()
            val conversationsState by cloudVm.conversationsState.collectAsStateWithLifecycle()
            val pendingPeer by cloudVm.pendingNewChatPeer.collectAsStateWithLifecycle()
            val isLookingUpPeer by cloudVm.isLookingUpPeer.collectAsStateWithLifecycle()
            val feedback by cloudVm.feedback.collectAsStateWithLifecycle()
            val availableUpdate by cloudVm.availableUpdate.collectAsStateWithLifecycle()
            val updateBannerDismissed by cloudVm.updateBannerDismissed.collectAsStateWithLifecycle()

            LaunchedEffect(pendingDeepLink) {
                if (pendingDeepLink != null) {
                    val parsedId = Regex("DG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}", RegexOption.IGNORE_CASE)
                        .find(pendingDeepLink)?.value?.uppercase()
                    if (parsedId != null) cloudVm.lookupPeerForNewChat(parsedId)
                    onDeepLinkConsumed()
                }
            }

            BaatChitCloudHomeScreen(
                currentUserId = cloudVm.currentUserId,
                preferences = prefs,
                myProfile = myProfile,
                conversationsState = conversationsState,
                pendingNewChatPeer = pendingPeer,
                isLookingUpPeer = isLookingUpPeer,
                feedback = feedback,
                availableUpdate = availableUpdate,
                updateBannerDismissed = updateBannerDismissed,
                onDismissUpdateBanner = cloudVm::dismissUpdateBanner,
                onLookupPeer = cloudVm::lookupPeerForNewChat,
                onClearPendingPeer = cloudVm::clearPendingNewChatPeer,
                onStartChatWithRetention = { peer, days ->
                    cloudVm.startConversationWithRetention(peer, days) { convId, peerUid, peerName, peerPubKey ->
                        navController.navigate(
                            DigiChatRoute.CloudConversationRoute(convId, peerUid, peerName, peerPubKey, days)
                        )
                    }
                },
                onOpenSelfChat = {
                    cloudVm.openSelfChat { convId, myPubKey ->
                        navController.navigate(
                            DigiChatRoute.CloudConversationRoute(
                                conversationId = convId,
                                peerUid = cloudVm.currentUserId,
                                peerName = "Notes to Self",
                                peerPublicKeySpki = myPubKey,
                                retentionDays = 60
                            )
                        )
                    }
                },
                onOpenConversation = { conv ->
                    val openAction = {
                        navController.navigate(
                            DigiChatRoute.CloudConversationRoute(
                                conversationId = conv.id,
                                peerUid = conv.peerUid(cloudVm.currentUserId),
                                peerName = conv.peerDisplayName(cloudVm.currentUserId),
                                peerPublicKeySpki = conv.peerPublicKey(cloudVm.currentUserId),
                                retentionDays = conv.retentionDaysInt()
                            )
                        )
                    }
                    if (conv.id in prefs.lockedConversationIds) {
                        onRequireChatUnlock(openAction)
                    } else {
                        openAction()
                    }
                },
                onTogglePin = cloudVm::togglePinned,
                onToggleArchive = cloudVm::toggleArchived,
                onToggleLock = cloudVm::toggleLocked,
                onMarkUnread = cloudVm::markUnread,
                onEmergencyLock = onEmergencyLock,
                onOpenProfileCustomization = { navController.navigate(DigiChatRoute.ProfileCustomization) },
                onOpenQrScanner = { navController.navigate(DigiChatRoute.QrScanner) },
                onOpenAppearance = { navController.navigate(DigiChatRoute.AppearanceSettings) },
                onOpenSecurity = { navController.navigate(DigiChatRoute.SecuritySettings) },
                onOpenAboutAndUpdates = { navController.navigate(DigiChatRoute.About) },
                onSignOut = { signOutBaatChit(credentialManager, scope) },
                onClearFeedback = cloudVm::clearFeedback
            )
        }

        composable<DigiChatRoute.CloudConversationRoute> { entry ->
            val route = entry.toRoute<DigiChatRoute.CloudConversationRoute>()
            val conversationsState by cloudVm.conversationsState.collectAsStateWithLifecycle()
            val messagesState by cloudVm.activeMessagesState.collectAsStateWithLifecycle()
            val burst by cloudVm.interactionBurst.collectAsStateWithLifecycle()
            val feedback by cloudVm.feedback.collectAsStateWithLifecycle()

            val liveConv = (conversationsState as? CloudUiState.Success)
                ?.data?.firstOrNull { it.id == route.conversationId }
            val liveRetentionDays = liveConv?.retentionDaysInt() ?: route.retentionDays
            val livePeerPubKey = liveConv?.peerPublicKey(cloudVm.currentUserId)?.takeIf { it.isNotBlank() }
                ?: route.peerPublicKeySpki
            val livePeerName = liveConv?.peerDisplayName(cloudVm.currentUserId)?.takeIf { it.isNotBlank() }
                ?: route.peerName

            LaunchedEffect(route.conversationId, livePeerPubKey) {
                if (livePeerPubKey.isNotBlank()) {
                    cloudVm.openConversation(route.conversationId, route.peerUid, livePeerPubKey)
                }
            }

            BaatChitCloudConversationScreen(
                conversationId = route.conversationId,
                peerUid = route.peerUid,
                peerName = livePeerName,
                peerPublicKeySpki = livePeerPubKey,
                retentionDays = liveRetentionDays,
                adaptiveChatColors = prefs.adaptiveChatColors,
                isLocked = route.conversationId in prefs.lockedConversationIds,
                wallpaperValue = prefs.wallpapersByConversation[route.conversationId],
                interactionBurst = burst,
                messagesState = messagesState,
                feedback = feedback,
                onOpen = { cloudVm.openConversation(route.conversationId, route.peerUid, livePeerPubKey) },
                onClose = cloudVm::closeConversation,
                onBack = { navController.popBackStack() },
                onStartVoiceCall = { navController.navigate(DigiChatRoute.VoiceCall(route.peerUid, false)) },
                onSendMessage = { text, replyToId, replyPreview ->
                    cloudVm.sendText(text, liveRetentionDays, replyToId, replyPreview)
                },
                onSendInteraction = { item -> cloudVm.sendInteraction(item, liveRetentionDays) },
                onToggleReaction = { msg, emoji -> cloudVm.toggleReaction(msg.raw, emoji) },
                onUpdateRetentionDays = cloudVm::updateRetentionDays,
                onEditMessage = cloudVm::editMessage,
                onDeleteForEveryone = cloudVm::deleteMessageForEveryone,
                onToggleLockChat = { cloudVm.toggleLocked(route.conversationId) },
                onSetWallpaper = { value -> cloudVm.setWallpaper(route.conversationId, value) },
                onClearBurst = cloudVm::clearInteractionBurst,
                onClearFeedback = cloudVm::clearFeedback
            )
        }

        composable<DigiChatRoute.ProfileCustomization> {
            val myProfile by cloudVm.myProfile.collectAsStateWithLifecycle()
            val settingsVm: SettingsViewModel = hiltViewModel()
            ProfileCustomizationScreen(
                currentName = myProfile?.displayName ?: "",
                preferences = prefs,
                onBack = { navController.popBackStack() },
                onSave = { name, bio, mood, ring, avatar, customUri ->
                    cloudVm.updateProfileCustomization(name, bio, mood, ring, avatar, customUri)
                },
                onSelectAppIcon = { variant -> settingsVm.setSelectedAppIcon(variant.id) }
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
            val voiceSpeed by vm.voicePlaybackSpeed.collectAsStateWithLifecycle()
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
                onClearBanner = vm::clearBanner,
                voicePlaybackSpeed = voiceSpeed,
                onCyclePlaybackSpeed = vm::cycleVoicePlaybackSpeed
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
            val myProfile by cloudVm.myProfile.collectAsStateWithLifecycle()
            val myId = myProfile?.baatChitId ?: ""
            val myLink = if (myId.isNotBlank()) "digichat://invite?id=$myId&pk=${myProfile?.publicKeySpki ?: ""}" else ""
            QrScannerScreen(
                myInviteLink = myLink,
                myUserId = myId,
                myFingerprint = myProfile?.keyFingerprint ?: "",
                onBack = { navController.popBackStack() },
                onScannedInvite = { raw ->
                    val parsedId = Regex("DG-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}", RegexOption.IGNORE_CASE)
                        .find(raw)?.value?.uppercase()
                    navController.popBackStack()
                    if (parsedId != null) cloudVm.lookupPeerForNewChat(parsedId)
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
            val scoped = if (route.conversationId != null) allMedia.filter { it.conversationId == route.conversationId } else allMedia
            MediaDocumentsScreen(attachments = scoped, onBack = { navController.popBackStack() })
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
                onWipeAll = { vm.wipeAllDataAndKeys { signOutBaatChit(credentialManager, scope) } },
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
                onToggleGlass = vm::setGlassEnabled,
                onToggleReducedMotion = vm::setReducedMotion,
                onToggleAdaptiveColors = vm::setAdaptiveChatColors,
                onToggleBestAudio = vm::setBestAudioCalls,
                onToggleAntiSpam = vm::setAntiSpamEnabled,
                onSetNotificationSound = vm::setNotificationSound,
                onOpenProfileCustomization = { navController.navigate(DigiChatRoute.ProfileCustomization) }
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
            val vm: SettingsViewModel = hiltViewModel()
            val latestRelease by vm.latestRelease.collectAsStateWithLifecycle()
            val isCheckingUpdate by vm.isCheckingUpdate.collectAsStateWithLifecycle()
            val updateStatus by vm.updateStatus.collectAsStateWithLifecycle()
            AboutScreen(
                preferences = prefs,
                latestRelease = latestRelease,
                isCheckingUpdate = isCheckingUpdate,
                updateStatus = updateStatus,
                onSetAutoCheck = vm::setAutoCheckUpdates,
                onCheckUpdates = vm::checkForGithubUpdate,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
