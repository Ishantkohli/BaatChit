package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.local.ThemeMode

private val DigiChatLightScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightBackground,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = DangerCrimson
)

private val DigiChatDarkScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DangerCrimsonDark
)

private val DigiChatAmoledScheme = DigiChatDarkScheme.copy(
    background = AmoledBackground,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceVariant,
    surfaceContainerLowest = AmoledBackground,
    surfaceContainerLow = AmoledSurface,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    primary = DarkSecondary
)

val DigiChatShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Immutable
data class DigiChatExtendedColors(
    val isDark: Boolean,
    val glassEnabled: Boolean,
    val reducedMotion: Boolean,
    val glassSurface: Color,
    val glassBorder: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color,
    val incomingBubble: Color,
    val onIncomingBubble: Color,
    val verified: Color,
    val warning: Color,
    val danger: Color,
    val online: Color
)

val LocalDigiChatColors = staticCompositionLocalOf {
    DigiChatExtendedColors(
        isDark = true,
        glassEnabled = true,
        reducedMotion = false,
        glassSurface = Color(0xCC1C242D),
        glassBorder = Color(0x557DD3FC),
        outgoingBubble = Color(0xFF12374C),
        onOutgoingBubble = Color(0xFFECF2F7),
        incomingBubble = Color(0xFF182028),
        onIncomingBubble = Color(0xFFECF2F7),
        verified = VerifiedEmeraldDark,
        warning = WarningAmberDark,
        danger = DangerCrimsonDark,
        online = OnlineGlow
    )
}

@Composable
fun DigiChatTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM_ADAPTIVE,
    glassEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM_ADAPTIVE -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }

    val colorScheme = when (themeMode) {
        ThemeMode.LIGHT -> DigiChatLightScheme
        ThemeMode.DARK -> DigiChatDarkScheme
        ThemeMode.AMOLED -> DigiChatAmoledScheme
        ThemeMode.SYSTEM_ADAPTIVE -> if (systemDark) DigiChatDarkScheme else DigiChatLightScheme
    }

    val extended = when {
        !useDark -> DigiChatExtendedColors(
            isDark = false,
            glassEnabled = glassEnabled,
            reducedMotion = reducedMotion,
            glassSurface = Color(0xD9FFFFFF),
            glassBorder = Color(0xFFD5E0EA),
            outgoingBubble = Color(0xFF1E4E68),
            onOutgoingBubble = Color(0xFFFFFFFF),
            incomingBubble = Color(0xFFFFFFFF),
            onIncomingBubble = Color(0xFF0F172A),
            verified = VerifiedEmerald,
            warning = WarningAmber,
            danger = DangerCrimson,
            online = OnlineGlow
        )
        themeMode == ThemeMode.AMOLED -> DigiChatExtendedColors(
            isDark = true,
            glassEnabled = glassEnabled,
            reducedMotion = reducedMotion,
            glassSurface = Color(0xCC06090D),
            glassBorder = Color(0x5522D3EE),
            outgoingBubble = Color(0xFF093640),
            onOutgoingBubble = Color(0xFFECF2F7),
            incomingBubble = Color(0xFF0D1116),
            onIncomingBubble = Color(0xFFECF2F7),
            verified = VerifiedEmeraldDark,
            warning = WarningAmberDark,
            danger = DangerCrimsonDark,
            online = OnlineGlow
        )
        else -> DigiChatExtendedColors(
            isDark = true,
            glassEnabled = glassEnabled,
            reducedMotion = reducedMotion,
            glassSurface = Color(0xCC182028),
            glassBorder = Color(0x457DD3FC),
            outgoingBubble = Color(0xFF12374C),
            onOutgoingBubble = Color(0xFFECF2F7),
            incomingBubble = Color(0xFF1A222B),
            onIncomingBubble = Color(0xFFECF2F7),
            verified = VerifiedEmeraldDark,
            warning = WarningAmberDark,
            danger = DangerCrimsonDark,
            online = OnlineGlow
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalDigiChatColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DigiChatTypography,
            shapes = DigiChatShapes,
            content = content
        )
    }
}
