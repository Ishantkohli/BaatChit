package com.example.data.local

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

enum class AppIconVariant(val id: String, val label: String, val subtitle: String, val aliasSuffix: String) {
    CLASSIC("classic", "BaatChit Classic", "Default custom app icon", ".MainActivityDefault"),
    AURORA("aurora", "Ice Aurora", "Translucent slate & sky-blue bubble", ".MainActivityAurora"),
    AMOLED("amoled", "AMOLED Minimal", "Pure black & neon cyan outline", ".MainActivityAmoled"),
    EMERALD("emerald", "Emerald Vault", "Deep forest & security shield", ".MainActivityEmerald");

    companion object {
        fun fromId(id: String): AppIconVariant = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

object AppIconSwitcher {
    fun applyIcon(context: Context, selected: AppIconVariant) {
        val pm = context.packageManager
        val pkg = context.packageName
        for (variant in AppIconVariant.entries) {
            val component = ComponentName(pkg, "$pkg${variant.aliasSuffix}")
            val state = if (variant == selected) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}

/**
 * Lightweight premium haptics helper honoring Android API levels and reduced motion mode.
 */
object HapticsHelper {
    fun tick(context: Context, reducedMotion: Boolean = false) {
        if (reducedMotion) return
        vibrate(context, 12L, 80)
    }

    fun confirm(context: Context, reducedMotion: Boolean = false) {
        if (reducedMotion) return
        vibrate(context, 22L, 140)
    }

    fun burst(context: Context, reducedMotion: Boolean = false) {
        if (reducedMotion) return
        val vibrator = getVibrator(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(
                        longArrayOf(0, 18, 45, 28, 45, 16),
                        intArrayOf(0, 120, 0, 200, 0, 140),
                        -1
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(40L)
            }
        }
    }

    fun warning(context: Context, hapticFeedback: HapticFeedback? = null) {
        hapticFeedback?.performHapticFeedback(HapticFeedbackType.LongPress)
        vibrate(context, 38L, 190)
    }

    private fun vibrate(context: Context, millis: Long, amplitude: Int) {
        val vibrator = getVibrator(context) ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(millis, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(millis)
            }
        }
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
