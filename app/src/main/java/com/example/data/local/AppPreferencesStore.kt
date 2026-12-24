package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.GitHubUpdateChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.digichatDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "digichat_ui_prefs"
)

enum class ThemeMode {
    SYSTEM_ADAPTIVE,
    LIGHT,
    DARK,
    AMOLED
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM_ADAPTIVE,
    val glassEffectsEnabled: Boolean = true,
    val reducedMotionEnabled: Boolean = false,
    val adaptiveChatColors: Boolean = true,
    val screenshotBlocked: Boolean = true, // Screenshot restrictions ON by default
    val hideInRecents: Boolean = true,
    val hideNotificationPreviews: Boolean = true,
    val incognitoKeyboard: Boolean = true,
    val compressMediaByDefault: Boolean = true,
    val autoDeleteDays: Int = 0,
    val signalingWssUrl: String = "",
    val allowInsecureLocalWs: Boolean = false,
    val stunUrls: String = "stun:stun.l.google.com:19302",
    val turnUrls: String = "",
    val forceTurnRelay: Boolean = false,
    val autoReconnect: Boolean = true,
    val githubRepoSlug: String = GitHubUpdateChecker.DEFAULT_GITHUB_REPO_SLUG,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val selectedAppIcon: String = AppIconVariant.CLASSIC.id,
    val selectedMood: String = "open_to_chat",
    val selectedRingStyle: String = "aurora",
    val selectedAvatarPreset: String = "initials",
    val customAvatarUri: String = "",
    val profileBio: String = "",
    val notificationSoundUri: String = "",
    val notificationSoundTitle: String = "System Default",
    val autoLockSeconds: Int = 0,
    val cloudPinHash: String = "",
    val cloudPinSalt: String = "",
    val cloudBiometricEnabled: Boolean = true,
    val lockedConversationIds: Set<String> = emptySet(),
    val pinnedConversationIds: Set<String> = emptySet(),
    val archivedConversationIds: Set<String> = emptySet(),
    val unreadConversationIds: Set<String> = emptySet(),
    val wallpapersByConversation: Map<String, String> = emptyMap(),
    val bestAudioQualityCalls: Boolean = true,
    val antiSpamEnabled: Boolean = true,
    val lastBackgroundedMs: Long = 0L
)

@Singleton
class AppPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GLASS_ENABLED = booleanPreferencesKey("glass_enabled")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val ADAPTIVE_CHAT_COLORS = booleanPreferencesKey("adaptive_chat_colors")
        val SCREENSHOT_BLOCKED = booleanPreferencesKey("screenshot_blocked")
        val HIDE_IN_RECENTS = booleanPreferencesKey("hide_in_recents")
        val HIDE_NOTIF_PREVIEWS = booleanPreferencesKey("hide_notif_previews")
        val INCOGNITO_KEYBOARD = booleanPreferencesKey("incognito_keyboard")
        val COMPRESS_MEDIA = booleanPreferencesKey("compress_media")
        val AUTO_DELETE_DAYS = intPreferencesKey("auto_delete_days")
        val SIGNALING_WSS_URL = stringPreferencesKey("signaling_wss_url")
        val ALLOW_INSECURE_LOCAL_WS = booleanPreferencesKey("allow_insecure_local_ws")
        val STUN_URLS = stringPreferencesKey("stun_urls")
        val TURN_URLS = stringPreferencesKey("turn_urls")
        val FORCE_TURN_RELAY = booleanPreferencesKey("force_turn_relay")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val GITHUB_REPO_SLUG = stringPreferencesKey("github_repo_slug")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val SELECTED_APP_ICON = stringPreferencesKey("selected_app_icon")
        val SELECTED_MOOD = stringPreferencesKey("selected_mood")
        val SELECTED_RING_STYLE = stringPreferencesKey("selected_ring_style")
        val SELECTED_AVATAR_PRESET = stringPreferencesKey("selected_avatar_preset")
        val CUSTOM_AVATAR_URI = stringPreferencesKey("custom_avatar_uri")
        val PROFILE_BIO = stringPreferencesKey("profile_bio")
        val NOTIF_SOUND_URI = stringPreferencesKey("notif_sound_uri")
        val NOTIF_SOUND_TITLE = stringPreferencesKey("notif_sound_title")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val CLOUD_PIN_HASH = stringPreferencesKey("cloud_pin_hash")
        val CLOUD_PIN_SALT = stringPreferencesKey("cloud_pin_salt")
        val CLOUD_BIOMETRIC = booleanPreferencesKey("cloud_biometric")
        val LOCKED_CONVS = stringSetPreferencesKey("locked_conv_ids")
        val PINNED_CONVS = stringSetPreferencesKey("pinned_conv_ids")
        val ARCHIVED_CONVS = stringSetPreferencesKey("archived_conv_ids")
        val UNREAD_CONVS = stringSetPreferencesKey("unread_conv_ids")
        val WALLPAPERS_JSON = stringPreferencesKey("wallpapers_json")
        val BEST_AUDIO_CALLS = booleanPreferencesKey("best_audio_calls")
        val ANTI_SPAM_ENABLED = booleanPreferencesKey("anti_spam_enabled")
        val LAST_BACKGROUNDED_MS = longPreferencesKey("last_backgrounded_ms")
    }

    val preferences: Flow<AppPreferences> = context.digichatDataStore.data.map { prefs ->
        val wallpapers = prefs[Keys.WALLPAPERS_JSON]?.let {
            runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull()
        } ?: emptyMap()

        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM_ADAPTIVE,
            glassEffectsEnabled = prefs[Keys.GLASS_ENABLED] ?: true,
            reducedMotionEnabled = prefs[Keys.REDUCED_MOTION] ?: false,
            adaptiveChatColors = prefs[Keys.ADAPTIVE_CHAT_COLORS] ?: true,
            screenshotBlocked = prefs[Keys.SCREENSHOT_BLOCKED] ?: true,
            hideInRecents = prefs[Keys.HIDE_IN_RECENTS] ?: true,
            hideNotificationPreviews = prefs[Keys.HIDE_NOTIF_PREVIEWS] ?: true,
            incognitoKeyboard = prefs[Keys.INCOGNITO_KEYBOARD] ?: true,
            compressMediaByDefault = prefs[Keys.COMPRESS_MEDIA] ?: true,
            autoDeleteDays = prefs[Keys.AUTO_DELETE_DAYS] ?: 0,
            signalingWssUrl = prefs[Keys.SIGNALING_WSS_URL] ?: "",
            allowInsecureLocalWs = prefs[Keys.ALLOW_INSECURE_LOCAL_WS] ?: false,
            stunUrls = prefs[Keys.STUN_URLS] ?: "stun:stun.l.google.com:19302",
            turnUrls = prefs[Keys.TURN_URLS] ?: "",
            forceTurnRelay = prefs[Keys.FORCE_TURN_RELAY] ?: false,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            githubRepoSlug = prefs[Keys.GITHUB_REPO_SLUG]?.takeIf { it.isNotBlank() }
                ?: GitHubUpdateChecker.DEFAULT_GITHUB_REPO_SLUG,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            selectedAppIcon = prefs[Keys.SELECTED_APP_ICON] ?: AppIconVariant.CLASSIC.id,
            selectedMood = prefs[Keys.SELECTED_MOOD] ?: "open_to_chat",
            selectedRingStyle = prefs[Keys.SELECTED_RING_STYLE] ?: "aurora",
            selectedAvatarPreset = prefs[Keys.SELECTED_AVATAR_PRESET] ?: "initials",
            customAvatarUri = prefs[Keys.CUSTOM_AVATAR_URI] ?: "",
            profileBio = prefs[Keys.PROFILE_BIO] ?: "",
            notificationSoundUri = prefs[Keys.NOTIF_SOUND_URI] ?: "",
            notificationSoundTitle = prefs[Keys.NOTIF_SOUND_TITLE] ?: "System Default",
            autoLockSeconds = prefs[Keys.AUTO_LOCK_SECONDS] ?: 0,
            cloudPinHash = prefs[Keys.CLOUD_PIN_HASH] ?: "",
            cloudPinSalt = prefs[Keys.CLOUD_PIN_SALT] ?: "",
            cloudBiometricEnabled = prefs[Keys.CLOUD_BIOMETRIC] ?: true,
            lockedConversationIds = prefs[Keys.LOCKED_CONVS] ?: emptySet(),
            pinnedConversationIds = prefs[Keys.PINNED_CONVS] ?: emptySet(),
            archivedConversationIds = prefs[Keys.ARCHIVED_CONVS] ?: emptySet(),
            unreadConversationIds = prefs[Keys.UNREAD_CONVS] ?: emptySet(),
            wallpapersByConversation = wallpapers,
            bestAudioQualityCalls = prefs[Keys.BEST_AUDIO_CALLS] ?: true,
            antiSpamEnabled = prefs[Keys.ANTI_SPAM_ENABLED] ?: true,
            lastBackgroundedMs = prefs[Keys.LAST_BACKGROUNDED_MS] ?: 0L
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setGlassEffectsEnabled(enabled: Boolean) = edit { it[Keys.GLASS_ENABLED] = enabled }
    suspend fun setReducedMotionEnabled(enabled: Boolean) = edit { it[Keys.REDUCED_MOTION] = enabled }
    suspend fun setAdaptiveChatColors(enabled: Boolean) = edit { it[Keys.ADAPTIVE_CHAT_COLORS] = enabled }
    suspend fun setScreenshotBlocked(blocked: Boolean) = edit { it[Keys.SCREENSHOT_BLOCKED] = blocked }
    suspend fun setHideInRecents(hide: Boolean) = edit { it[Keys.HIDE_IN_RECENTS] = hide }
    suspend fun setHideNotificationPreviews(hide: Boolean) = edit { it[Keys.HIDE_NOTIF_PREVIEWS] = hide }
    suspend fun setIncognitoKeyboard(enabled: Boolean) = edit { it[Keys.INCOGNITO_KEYBOARD] = enabled }
    suspend fun setCompressMediaByDefault(compress: Boolean) = edit { it[Keys.COMPRESS_MEDIA] = compress }
    suspend fun setAutoDeleteDays(days: Int) = edit { it[Keys.AUTO_DELETE_DAYS] = days }
    suspend fun setSignalingWssUrl(url: String) = edit { it[Keys.SIGNALING_WSS_URL] = url.trim() }
    suspend fun setAllowInsecureLocalWs(allow: Boolean) = edit { it[Keys.ALLOW_INSECURE_LOCAL_WS] = allow }
    suspend fun setStunUrls(urls: String) = edit { it[Keys.STUN_URLS] = urls.trim() }
    suspend fun setTurnUrls(urls: String) = edit { it[Keys.TURN_URLS] = urls.trim() }
    suspend fun setForceTurnRelay(force: Boolean) = edit { it[Keys.FORCE_TURN_RELAY] = force }
    suspend fun setAutoReconnect(enabled: Boolean) = edit { it[Keys.AUTO_RECONNECT] = enabled }
    suspend fun setGithubRepoSlug(slug: String) = edit { it[Keys.GITHUB_REPO_SLUG] = slug.trim() }
    suspend fun setAutoCheckUpdates(enabled: Boolean) = edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    suspend fun setLastUpdateCheckMs(ms: Long) = edit { it[Keys.LAST_UPDATE_CHECK_MS] = ms }
    suspend fun setSelectedAppIcon(iconId: String) = edit { it[Keys.SELECTED_APP_ICON] = iconId }
    suspend fun setSelectedMood(moodId: String) = edit { it[Keys.SELECTED_MOOD] = moodId }
    suspend fun setSelectedRingStyle(ringId: String) = edit { it[Keys.SELECTED_RING_STYLE] = ringId }
    suspend fun setSelectedAvatarPreset(presetId: String) = edit { it[Keys.SELECTED_AVATAR_PRESET] = presetId }
    suspend fun setCustomAvatarUri(uri: String) = edit { it[Keys.CUSTOM_AVATAR_URI] = uri }
    suspend fun setProfileBio(bio: String) = edit { it[Keys.PROFILE_BIO] = bio.take(120) }
    suspend fun setNotificationSound(uri: String, title: String) = edit {
        it[Keys.NOTIF_SOUND_URI] = uri
        it[Keys.NOTIF_SOUND_TITLE] = title.ifBlank { "System Default" }
    }
    suspend fun setAutoLockSeconds(seconds: Int) = edit { it[Keys.AUTO_LOCK_SECONDS] = seconds }
    suspend fun setCloudPin(hashHex: String, saltHex: String) = edit {
        it[Keys.CLOUD_PIN_HASH] = hashHex
        it[Keys.CLOUD_PIN_SALT] = saltHex
    }
    suspend fun setCloudBiometricEnabled(enabled: Boolean) = edit { it[Keys.CLOUD_BIOMETRIC] = enabled }
    suspend fun setBestAudioQualityCalls(enabled: Boolean) = edit { it[Keys.BEST_AUDIO_CALLS] = enabled }
    suspend fun setAntiSpamEnabled(enabled: Boolean) = edit { it[Keys.ANTI_SPAM_ENABLED] = enabled }
    suspend fun setLastBackgroundedMs(ms: Long) = edit { it[Keys.LAST_BACKGROUNDED_MS] = ms }

    suspend fun toggleLockedConversation(convId: String) = toggleSet(Keys.LOCKED_CONVS, convId)
    suspend fun togglePinnedConversation(convId: String) = toggleSet(Keys.PINNED_CONVS, convId)
    suspend fun toggleArchivedConversation(convId: String) = toggleSet(Keys.ARCHIVED_CONVS, convId)
    suspend fun setConversationUnread(convId: String, unread: Boolean) = edit { prefs ->
        val cur = prefs[Keys.UNREAD_CONVS] ?: emptySet()
        prefs[Keys.UNREAD_CONVS] = if (unread) cur + convId else cur - convId
    }

    suspend fun setConversationWallpaper(convId: String, wallpaperValue: String) = edit { prefs ->
        val cur = prefs[Keys.WALLPAPERS_JSON]?.let {
            runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull()
        } ?: emptyMap()
        val updated = if (wallpaperValue.isBlank()) cur - convId else cur + (convId to wallpaperValue)
        prefs[Keys.WALLPAPERS_JSON] = json.encodeToString(updated)
    }

    private suspend fun toggleSet(key: Preferences.Key<Set<String>>, item: String) = edit { prefs ->
        val cur = prefs[key] ?: emptySet()
        prefs[key] = if (item in cur) cur - item else cur + item
    }

    suspend fun clearAll() {
        context.digichatDataStore.edit { it.clear() }
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.digichatDataStore.edit { block(it) }
    }
}
