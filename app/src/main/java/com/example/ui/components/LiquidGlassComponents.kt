package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AdaptiveChatPalette
import com.example.data.local.AvatarPreset
import com.example.data.local.ChatInteraction
import com.example.data.local.ChatWallpaperPreset
import com.example.data.local.ProfileRingStyle
import com.example.data.local.UserMood
import com.example.ui.theme.LocalDigiChatColors
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Animated profile avatar supporting customizable rotating gradient rings,
 * unlocked avatar presets, custom Photo Picker image URI, and mood dot badge.
 */
@Composable
fun AnimatedRingAvatar(
    name: String,
    size: Dp = 48.dp,
    ringStyle: ProfileRingStyle = ProfileRingStyle.AURORA,
    avatarPreset: AvatarPreset = AvatarPreset.INITIALS,
    customAvatarUri: String = "",
    mood: UserMood? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalDigiChatColors.current
    val shouldAnimate = ringStyle.animated && !ext.reducedMotion
    val angle = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "ring_spin")
        val a by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
            label = "ring_angle"
        )
        a
    } else 0f

    val initials = name.trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }

    val ringBrush = Brush.sweepGradient(ringStyle.colors + ringStyle.colors.first())
    val ringThickness = if (size >= 64.dp) 3.dp else 2.2.dp

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        // Rotating gradient ring layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .rotate(angle)
                .clip(CircleShape)
                .background(ringBrush)
        )
        // Inner avatar cutout
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(ringThickness)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.background)
                .padding(2.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(avatarPreset.gradient)),
            contentAlignment = Alignment.Center
        ) {
            val imageModel: Any? = remember(customAvatarUri) {
                when {
                    customAvatarUri.isBlank() -> null
                    customAvatarUri.startsWith("/") -> {
                        val f = java.io.File(customAvatarUri)
                        if (f.exists() && f.length() > 0L) f else null
                    }
                    customAvatarUri.startsWith("file://") -> {
                        val f = Uri.parse(customAvatarUri).path?.let { java.io.File(it) }
                        if (f != null && f.exists() && f.length() > 0L) f else null
                    }
                    else -> Uri.parse(customAvatarUri)
                }
            }
            var imageFailed by remember(customAvatarUri) { androidx.compose.runtime.mutableStateOf(false) }

            if (imageModel != null && !imageFailed) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = "$name profile picture",
                    contentScale = ContentScale.Crop,
                    onError = { imageFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (avatarPreset != AvatarPreset.INITIALS && avatarPreset.badgeEmoji.isNotEmpty()) {
                Text(
                    text = avatarPreset.badgeEmoji,
                    fontSize = (size.value * 0.42f).sp
                )
            } else {
                Text(
                    text = initials,
                    style = if (size >= 64.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        // Mood indicator dot
        if (mood != null) {
            Box(
                modifier = Modifier
                    .size((size.value * 0.30f).coerceAtLeast(13f).dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(mood.color)
            )
        }
    }
}

/**
 * Floating translucent Liquid Glass pill notification for calls, updates, downloads,
 * anti-spam warnings, and security confirmations.
 */
data class PillNotification(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val subtitle: String = "",
    val accent: Color = Color(0xFF38BDF8),
    val emoji: String = "✨",
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

@Composable
fun DynamicNotificationPill(
    notification: PillNotification?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDigiChatColors.current
    LaunchedEffect(notification?.id) {
        if (notification != null) {
            delay(3800L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = notification != null,
        enter = if (ext.reducedMotion) fadeIn() else slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(),
        exit = if (ext.reducedMotion) fadeOut() else slideOutVertically(
            targetOffsetY = { -it },
            animationSpec = tween(220)
        ) + fadeOut(),
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        notification?.let { pill ->
            Surface(
                shape = RoundedCornerShape(50),
                color = if (ext.glassEnabled) ext.glassSurface.copy(alpha = 0.94f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, pill.accent.copy(alpha = 0.55f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss() }
                    .testTag("dynamic_notification_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(pill.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(pill.emoji, fontSize = 17.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pill.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pill.subtitle.isNotBlank()) {
                            Text(
                                text = pill.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pill.actionLabel != null && pill.onAction != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = pill.accent.copy(alpha = 0.22f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    pill.onAction.invoke()
                                    onDismiss()
                                }
                        ) {
                            Text(
                                text = pill.actionLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = pill.accent,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss notification",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating Liquid Glass emoji reaction menu shown on message long-press / tap.
 */
@Composable
fun FloatingReactionMenu(
    onSelectEmoji: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDigiChatColors.current
    Surface(
        shape = RoundedCornerShape(50),
        color = if (ext.glassEnabled) ext.glassSurface else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, ext.glassBorder),
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdaptiveChatPalette.REACTION_EMOJIS.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onSelectEmoji(emoji) }
                        .testTag("reaction_emoji_$emoji"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(emoji, fontSize = 22.sp)
                }
            }
        }
    }
}

/**
 * Lightweight burst animation overlay for interactive chat moments (High Five, Confetti, Flowers, etc.).
 */
@Composable
fun InteractionBurstOverlay(
    interaction: ChatInteraction?,
    burstKey: Long,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDigiChatColors.current
    if (interaction == null) return

    val progress = remember(burstKey) { Animatable(0f) }
    LaunchedEffect(burstKey) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (ext.reducedMotion) 550 else 1350,
                easing = FastOutSlowInEasing
            )
        )
        onFinished()
    }

    val p = progress.value
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Center hero emoji pulse
        val centerScale = if (ext.reducedMotion) 1f else {
            if (p < 0.35f) 0.4f + (p / 0.35f) * 1.15f else 1.55f - ((p - 0.35f) / 0.65f) * 0.55f
        }
        Text(
            text = interaction.emoji,
            fontSize = 72.sp,
            modifier = Modifier
                .scale(centerScale)
                .alpha((1f - ((p - 0.6f).coerceAtLeast(0f) / 0.4f)).coerceIn(0f, 1f))
        )

        // Radial particle ring (skipped in reduced motion mode)
        if (!ext.reducedMotion) {
            val particleCount = 12
            for (i in 0 until particleCount) {
                val angleRad = (2 * Math.PI * i / particleCount).toFloat()
                val radius = (p * 340f).roundToInt()
                val dx = (cos(angleRad) * radius).roundToInt()
                val dy = (sin(angleRad) * radius - p * 80f).roundToInt()
                val emoji = interaction.particleEmojis[i % interaction.particleEmojis.size]
                Text(
                    text = emoji,
                    fontSize = 26.sp,
                    modifier = Modifier
                        .offset { IntOffset(dx, dy) }
                        .scale((0.6f + p * 0.5f).coerceAtMost(1.2f))
                        .alpha((1f - p * 1.05f).coerceIn(0f, 1f))
                )
            }
        }
    }
}

/**
 * Grid picker showing all lightweight interactive animations sendable in chat.
 */
@Composable
fun InteractionPickerContent(
    onPick: (ChatInteraction) -> Unit
) {
    val ext = LocalDigiChatColors.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Send Interaction", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(290.dp)
        ) {
            items(ChatInteraction.entries) { item ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = item.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, item.accent.copy(alpha = if (ext.glassEnabled) 0.45f else 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPick(item) }
                        .testTag("interaction_${item.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(item.emoji, fontSize = 24.sp)
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Renders per-conversation custom wallpaper behind chat messages (built-in gradient or user photo URI).
 */
@Composable
fun ChatWallpaperBackground(
    wallpaperValue: String?,
    modifier: Modifier = Modifier
) {
    if (wallpaperValue.isNullOrBlank() || wallpaperValue == ChatWallpaperPreset.DEFAULT.id) {
        Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    if (wallpaperValue.startsWith("uri:")) {
        val rawUri = wallpaperValue.removePrefix("uri:")
        Box(modifier = modifier.fillMaxSize()) {
            AsyncImage(
                model = Uri.parse(rawUri),
                contentDescription = "Custom chat wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        }
        return
    }
    val preset = ChatWallpaperPreset.fromId(wallpaperValue)
    if (preset.colors.size >= 2) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(preset.colors))
        )
    } else {
        Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
}

/**
 * Short, smooth animated BaatChit launch splash shown briefly when app starts.
 */
@Composable
fun BaatChitAnimatedLaunchSplash(
    onFinished: () -> Unit
) {
    val ext = LocalDigiChatColors.current
    val scale = remember { Animatable(if (ext.reducedMotion) 1f else 0.72f) }
    val alpha = remember { Animatable(if (ext.reducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (!ext.reducedMotion) {
            scale.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
            alpha.animateTo(1f, tween(350))
            delay(500L)
        } else {
            delay(250L)
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .scale(scale.value)
                    .size(116.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .border(2.dp, Brush.sweepGradient(ProfileRingStyle.AURORA.colors), RoundedCornerShape(30.dp))
            ) {
                AsyncImage(
                    model = R.drawable.digichat_app_icon,
                    contentDescription = "BaatChit logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(27.dp))
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            AnimatedVisibility(visible = alpha.value > 0.1f, enter = scaleIn() + fadeIn()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "BaatChit",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "v1.0 · Private Liquid Glass Messenger",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
