package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppIconSwitcher
import com.example.data.local.AppIconVariant
import com.example.data.local.AppPreferences
import com.example.data.local.AvatarPreset
import com.example.data.local.HapticsHelper
import com.example.data.local.ProfileRingStyle
import com.example.data.local.UserMood
import com.example.ui.components.AnimatedRingAvatar
import com.example.ui.components.DigiChatTopBar
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalDigiChatColors

@Composable
fun ProfileCustomizationScreen(
    currentName: String,
    preferences: AppPreferences,
    onBack: () -> Unit,
    onSave: (
        displayName: String,
        bio: String,
        moodId: String,
        ringStyleId: String,
        avatarPresetId: String,
        customAvatarUri: String
    ) -> Unit,
    onSelectAppIcon: (AppIconVariant) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current

    var name by remember(currentName) { mutableStateOf(currentName) }
    var bio by remember(preferences.profileBio) { mutableStateOf(preferences.profileBio) }
    var selectedMood by remember(preferences.selectedMood) { mutableStateOf(UserMood.fromId(preferences.selectedMood)) }
    var selectedRing by remember(preferences.selectedRingStyle) { mutableStateOf(ProfileRingStyle.fromId(preferences.selectedRingStyle)) }
    var selectedAvatar by remember(preferences.selectedAvatarPreset) { mutableStateOf(AvatarPreset.fromId(preferences.selectedAvatarPreset)) }
    var customUri by remember(preferences.customAvatarUri) { mutableStateOf(preferences.customAvatarUri) }
    var selectedIcon by remember(preferences.selectedAppIcon) { mutableStateOf(AppIconVariant.fromId(preferences.selectedAppIcon)) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            customUri = uri.toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(
            title = "Profile & Customization",
            subtitle = "Mood, animated rings, avatars & app icon",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live Preview
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AnimatedRingAvatar(
                        name = name.ifBlank { "Me" },
                        size = 82.dp,
                        ringStyle = selectedRing,
                        avatarPreset = selectedAvatar,
                        customAvatarUri = customUri,
                        mood = selectedMood
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name.ifBlank { "BaatChit User" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = selectedMood.color.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, selectedMood.color.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${selectedMood.emoji} ${selectedMood.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = selectedMood.color,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (bio.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Photo")
                    }
                    if (customUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = { customUri = "" },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Reset")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(120) },
                    label = { Text("Bio / About") },
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Mood Selector (All 7 exact moods)
            GlassCard {
                Text("Your Mood", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                UserMood.entries.forEach { mood ->
                    val isSelected = mood == selectedMood
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) mood.color.copy(alpha = 0.16f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (isSelected) mood.color.copy(alpha = 0.55f) else ext.glassBorder.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedMood = mood
                                HapticsHelper.tick(context, ext.reducedMotion)
                            }
                            .testTag("mood_${mood.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mood.emoji, fontSize = 20.sp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mood.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(mood.meaning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected mood", tint = mood.color)
                            }
                        }
                    }
                }
            }

            // Animated Profile Rings
            GlassCard {
                Text("Animated Profile Ring", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(ProfileRingStyle.entries) { ring ->
                        val isSelected = ring == selectedRing
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    selectedRing = ring
                                    HapticsHelper.tick(context, ext.reducedMotion)
                                }
                                .padding(6.dp)
                        ) {
                            AnimatedRingAvatar(
                                name = name.ifBlank { "Me" },
                                size = 56.dp,
                                ringStyle = ring,
                                avatarPreset = selectedAvatar,
                                customAvatarUri = customUri
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = ring.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            // Unlocked Avatar Presets
            GlassCard {
                Text("Exclusive Avatars", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(AvatarPreset.entries) { preset ->
                        val isSelected = preset == selectedAvatar && customUri.isBlank()
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    selectedAvatar = preset
                                    customUri = ""
                                    HapticsHelper.tick(context, ext.reducedMotion)
                                }
                                .padding(6.dp)
                        ) {
                            AnimatedRingAvatar(
                                name = name.ifBlank { "Me" },
                                size = 54.dp,
                                ringStyle = if (isSelected) selectedRing else ProfileRingStyle.NONE,
                                avatarPreset = preset
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(preset.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Custom App Icons
            GlassCard {
                Text("Custom App Icon", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Changes BaatChit's launcher icon on your home screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                AppIconVariant.entries.forEach { variant ->
                    val isSelected = variant == selectedIcon
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                        border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else ext.glassBorder.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedIcon = variant
                                onSelectAppIcon(variant)
                                AppIconSwitcher.applyIcon(context, variant)
                                HapticsHelper.confirm(context, ext.reducedMotion)
                            }
                            .testTag("app_icon_${variant.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (variant) {
                                            AppIconVariant.CLASSIC -> Color(0xFF6D28D9)
                                            AppIconVariant.AURORA -> Color(0xFF0EA5E9)
                                            AppIconVariant.AMOLED -> Color(0xFF000000)
                                            AppIconVariant.EMERALD -> Color(0xFF10B981)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("B", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(variant.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(variant.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Active icon", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    HapticsHelper.confirm(context, ext.reducedMotion)
                    onSave(name, bio, selectedMood.id, selectedRing.id, selectedAvatar.id, customUri)
                    onBack()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_profile_customization_button")
            ) {
                Text("Save Profile Customization", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
