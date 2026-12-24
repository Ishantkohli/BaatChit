package com.example.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose routes covering all 18 DigiChat screens.
 */
sealed interface DigiChatRoute {
    @Serializable data object Splash : DigiChatRoute
    @Serializable data object Onboarding : DigiChatRoute
    @Serializable data object CreateIdentity : DigiChatRoute
    @Serializable data object Home : DigiChatRoute
    @Serializable data class Conversation(val peerId: String) : DigiChatRoute
    @Serializable data class CloudConversationRoute(
        val conversationId: String,
        val peerUid: String,
        val peerName: String,
        val peerPublicKeySpki: String = "",
        val retentionDays: Int = 30
    ) : DigiChatRoute
    @Serializable data class VoiceCall(val peerId: String, val isIncoming: Boolean = false) : DigiChatRoute
    @Serializable data class IncomingCall(val peerId: String) : DigiChatRoute
    @Serializable data object AddContact : DigiChatRoute
    @Serializable data object QrScanner : DigiChatRoute
    @Serializable data class UserProfile(val peerId: String? = null) : DigiChatRoute
    @Serializable data class MediaDocuments(val conversationId: String? = null) : DigiChatRoute
    @Serializable data object ArchivedChats : DigiChatRoute
    @Serializable data object PrivacyDashboard : DigiChatRoute
    @Serializable data object SecuritySettings : DigiChatRoute
    @Serializable data object StorageManagement : DigiChatRoute
    @Serializable data object AppearanceSettings : DigiChatRoute
    @Serializable data object ProfileCustomization : DigiChatRoute
    @Serializable data object NetworkSettings : DigiChatRoute
    @Serializable data object About : DigiChatRoute
}
