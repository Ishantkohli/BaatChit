package com.example.data.local

import androidx.compose.ui.graphics.Color

/**
 * Mood-based profiles shown across profile cards, conversation headers, and chat lists.
 */
enum class UserMood(
    val id: String,
    val emoji: String,
    val label: String,
    val meaning: String,
    val color: Color
) {
    OPEN_TO_CHAT("open_to_chat", "🟢", "Open to Chat", "Available for conversations", Color(0xFF22C55E)),
    FEELING_MYSTERIOUS("feeling_mysterious", "🟣", "Feeling Mysterious", "Interested in mystery matching", Color(0xFFA855F7)),
    LOOKING_FOR_FRIENDS("looking_for_friends", "🔵", "Looking for Friends", "Interested in meeting new people", Color(0xFF38BDF8)),
    JUST_EXPLORING("just_exploring", "🟡", "Just Exploring", "Browsing the application", Color(0xFFEAB308)),
    DO_NOT_DISTURB("do_not_disturb", "🔴", "Do Not Disturb", "Temporarily unavailable", Color(0xFFEF4444)),
    BUSY("busy", "🟠", "Busy", "Limited availability", Color(0xFFF97316)),
    FEELING_HAPPY("feeling_happy", "🩷", "Feeling Happy", "Open to positive interactions", Color(0xFFEC4899));

    companion object {
        fun fromId(id: String?): UserMood = entries.firstOrNull { it.id == id } ?: OPEN_TO_CHAT
    }
}

/**
 * Customizable animated ring borders around profile pictures.
 */
enum class ProfileRingStyle(
    val id: String,
    val label: String,
    val colors: List<Color>,
    val animated: Boolean = true
) {
    AURORA("aurora", "Aurora Glass", listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFF22D3EE)), true),
    ICE_BLUE("ice_blue", "Ice Prism", listOf(Color(0xFF7DD3FC), Color(0xFF0EA5E9), Color(0xFFE0F2FE)), true),
    EMERALD("emerald", "Encrypted Emerald", listOf(Color(0xFF10B981), Color(0xFF34D399), Color(0xFF059669)), true),
    SUNSET("sunset", "Solar Sunset", listOf(Color(0xFFF97316), Color(0xFFEC4899), Color(0xFFFACC15)), true),
    ROYAL("royal", "Royal Indigo", listOf(Color(0xFF6366F1), Color(0xFFC084FC), Color(0xFF38BDF8)), true),
    NEON_ROSE("neon_rose", "Neon Rose", listOf(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFFDA4AF)), true),
    NONE("none", "Minimal Hairline", listOf(Color(0x44FFFFFF), Color(0x22FFFFFF)), false);

    companion object {
        fun fromId(id: String?): ProfileRingStyle = entries.firstOrNull { it.id == id } ?: AURORA
    }
}

/**
 * Unlocked decorative avatar presets alongside custom Photo Picker uploads.
 */
enum class AvatarPreset(
    val id: String,
    val label: String,
    val badgeEmoji: String,
    val gradient: List<Color>
) {
    INITIALS("initials", "Classic Initials", "", listOf(Color(0xFF1E4E68), Color(0xFF0F293A))),
    ASTRONAUT("astronaut", "Orbiter", "🧑‍🚀", listOf(Color(0xFF312E81), Color(0xFF1E1B4B))),
    CAT("cat", "Night Fox", "🦊", listOf(Color(0xFF9A3412), Color(0xFF431407))),
    CRYSTAL("crystal", "Prism", "💎", listOf(Color(0xFF0E7490), Color(0xFF164E63))),
    BOT("bot", "Cyber Bot", "🤖", listOf(Color(0xFF1D4ED8), Color(0xFF1E3A8A))),
    LOTUS("lotus", "Lotus", "🪷", listOf(Color(0xFFBE185D), Color(0xFF831843))),
    SHIELD("shield", "Vault", "🛡️", listOf(Color(0xFF047857), Color(0xFF064E3B))),
    SPARK("spark", "Nova", "✨", listOf(Color(0xFF6D28D9), Color(0xFF4C1D95)));

    companion object {
        fun fromId(id: String?): AvatarPreset = entries.firstOrNull { it.id == id } ?: INITIALS
    }
}

/**
 * Lightweight interactive chat animations sent inside conversations.
 */
enum class ChatInteraction(
    val id: String,
    val emoji: String,
    val label: String,
    val accent: Color,
    val particleEmojis: List<String>
) {
    HIGH_FIVE("high_five", "🙌", "High Five", Color(0xFF38BDF8), listOf("🙌", "✨", "⚡")),
    FIST_BUMP("fist_bump", "👊", "Fist Bump", Color(0xFFF97316), listOf("👊", "💥", "🔥")),
    WAVE("wave", "👋", "Wave", Color(0xFF22C55E), listOf("👋", "✨", "😊")),
    FLOWERS("flowers", "💐", "Virtual Flowers", Color(0xFFEC4899), listOf("💐", "🌸", "🌺", "🌷")),
    CONFETTI("confetti", "🎉", "Confetti", Color(0xFFA855F7), listOf("🎉", "🎊", "✨", "🎈")),
    HANDSHAKE("handshake", "🤝", "Handshake", Color(0xFF14B8A6), listOf("🤝", "✨", "🌟")),
    CELEBRATION("celebration", "🥳", "Celebration", Color(0xFFEAB308), listOf("🥳", "🍾", "🎉", "⭐")),
    HUG("hug", "🤗", "Virtual Hug", Color(0xFFFB7185), listOf("🤗", "💛", "🩷")),
    APPLAUSE("applause", "👏", "Applause", Color(0xFF60A5FA), listOf("👏", "✨", "🌟")),
    HEART_BURST("heart_burst", "💖", "Spark Hearts", Color(0xFFF43F5E), listOf("💖", "💕", "✨"));

    companion object {
        fun fromId(id: String): ChatInteraction? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Curated per-conversation wallpapers (also supports custom photo URIs prefixed with "uri:").
 */
enum class ChatWallpaperPreset(
    val id: String,
    val label: String,
    val colors: List<Color>
) {
    DEFAULT("default", "Adaptive Glass", emptyList()),
    MIDNIGHT_AURORA("midnight_aurora", "Midnight Aurora", listOf(Color(0xFF07131D), Color(0xFF0D2840), Color(0xFF13142B))),
    OCEAN_SLATE("ocean_slate", "Ocean Slate", listOf(Color(0xFF0B1F2A), Color(0xFF123B4E), Color(0xFF08141C))),
    WARM_DUSK("warm_dusk", "Warm Dusk", listOf(Color(0xFF1F1222), Color(0xFF3A1D2E), Color(0xFF160E18))),
    EMERALD_MIST("emerald_mist", "Emerald Mist", listOf(Color(0xFF061B16), Color(0xFF0F3A2F), Color(0xFF05110E))),
    PURE_OBSIDIAN("pure_obsidian", "Pure AMOLED", listOf(Color(0xFF000000), Color(0xFF03060A), Color(0xFF000000))),
    SAKURA_GLASS("sakura_glass", "Sakura Frost", listOf(Color(0xFF23111F), Color(0xFF381A33), Color(0xFF170D17)));

    companion object {
        fun fromId(id: String?): ChatWallpaperPreset = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

object AdaptiveChatPalette {
    data class ConversationAccent(
        val primary: Color,
        val outgoingBubble: Color,
        val outgoingBorder: Color
    )

    fun forSeed(seed: String, isDark: Boolean): ConversationAccent {
        val hash = seed.fold(17) { acc, ch -> (acc * 31 + ch.code) and 0x7FFF }
        val hue = (hash % 360).toFloat()
        return if (isDark) {
            ConversationAccent(
                primary = Color.hsl(hue, 0.72f, 0.68f),
                outgoingBubble = Color.hsl(hue, 0.45f, 0.21f),
                outgoingBorder = Color.hsl(hue, 0.65f, 0.55f).copy(alpha = 0.42f)
            )
        } else {
            ConversationAccent(
                primary = Color.hsl(hue, 0.62f, 0.36f),
                outgoingBubble = Color.hsl(hue, 0.52f, 0.28f),
                outgoingBorder = Color.hsl(hue, 0.58f, 0.46f).copy(alpha = 0.35f)
            )
        }
    }

    val REACTION_EMOJIS = listOf("❤️", "👍", "😂", "😮", "😢", "🙏", "🔥", "🎉")
}
