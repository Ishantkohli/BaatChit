package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
    val screenshotBlocked: Boolean = false,
    val hideInRecents: Boolean = false,
    val hideNotificationPreviews: Boolean = true,
    val incognitoKeyboard: Boolean = true,
    val compressMediaByDefault: Boolean = true,
    val autoDeleteDays: Int = 0, // 0 = disabled
    val signalingWssUrl: String = "",
    val allowInsecureLocalWs: Boolean = false,
    val stunUrls: String = "stun:stun.l.google.com:19302",
    val turnUrls: String = "",
    val forceTurnRelay: Boolean = false,
    val autoReconnect: Boolean = true
)

@Singleton
class AppPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GLASS_ENABLED = booleanPreferencesKey("glass_enabled")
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
    }

    val preferences: Flow<AppPreferences> = context.digichatDataStore.data.map { prefs ->
        AppPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM_ADAPTIVE,
            glassEffectsEnabled = prefs[Keys.GLASS_ENABLED] ?: true,
            screenshotBlocked = prefs[Keys.SCREENSHOT_BLOCKED] ?: false,
            hideInRecents = prefs[Keys.HIDE_IN_RECENTS] ?: false,
            hideNotificationPreviews = prefs[Keys.HIDE_NOTIF_PREVIEWS] ?: true,
            incognitoKeyboard = prefs[Keys.INCOGNITO_KEYBOARD] ?: true,
            compressMediaByDefault = prefs[Keys.COMPRESS_MEDIA] ?: true,
            autoDeleteDays = prefs[Keys.AUTO_DELETE_DAYS] ?: 0,
            signalingWssUrl = prefs[Keys.SIGNALING_WSS_URL] ?: "",
            allowInsecureLocalWs = prefs[Keys.ALLOW_INSECURE_LOCAL_WS] ?: false,
            stunUrls = prefs[Keys.STUN_URLS] ?: "stun:stun.l.google.com:19302",
            turnUrls = prefs[Keys.TURN_URLS] ?: "",
            forceTurnRelay = prefs[Keys.FORCE_TURN_RELAY] ?: false,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setGlassEffectsEnabled(enabled: Boolean) = edit { it[Keys.GLASS_ENABLED] = enabled }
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

    suspend fun clearAll() {
        context.digichatDataStore.edit { it.clear() }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.digichatDataStore.edit { block(it) }
    }
}
