package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.ConversationEntity
import com.example.data.local.LocalIdentityEntity
import com.example.data.local.MessageEntity
import com.example.data.repository.DigiChatRepository
import com.example.network.SignalingClient
import com.example.network.SignalingState
import com.example.security.PayloadValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationListItem(
    val conversation: ConversationEntity,
    val contact: ContactEntity?
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: DigiChatRepository,
    private val signalingClient: SignalingClient
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val identity: StateFlow<LocalIdentityEntity?> = repository.identity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val signalingState: StateFlow<SignalingState> = signalingClient.state

    val pendingOfflineCount: StateFlow<Int> = repository.pendingOfflineCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingIncomingContacts: StateFlow<List<ContactEntity>> = repository.pendingIncomingContacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allContacts: StateFlow<List<ContactEntity>> = repository.contacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeConversations: StateFlow<List<ConversationListItem>> = combine(
        repository.activeConversations,
        repository.contacts,
        _searchQuery
    ) { convs, contacts, query ->
        val contactMap = contacts.associateBy { it.peerId }
        val q = query.trim().lowercase()
        convs.map { ConversationListItem(it, contactMap[it.peerId]) }
            .filter { item ->
                if (q.isEmpty()) true
                else {
                    item.contact?.displayName?.lowercase()?.contains(q) == true ||
                        item.conversation.peerId.lowercase().contains(q) ||
                        item.conversation.lastMessagePreview.lowercase().contains(q)
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedConversations: StateFlow<List<ConversationListItem>> = combine(
        repository.archivedConversations,
        repository.contacts
    ) { convs, contacts ->
        val contactMap = contacts.associateBy { it.peerId }
        convs.map { ConversationListItem(it, contactMap[it.peerId]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messageSearchResults: StateFlow<List<MessageEntity>> = _searchQuery
        .flatMapLatest { query ->
            val trimmed = query.trim()
            if (trimmed.length >= 2) repository.searchAllMessages(trimmed) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _contactFeedback = MutableStateFlow<String?>(null)
    val contactFeedback: StateFlow<String?> = _contactFeedback.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearFeedback() {
        _contactFeedback.value = null
    }

    fun togglePinned(peerId: String, currentlyPinned: Boolean) {
        viewModelScope.launch { repository.setConversationPinned(peerId, !currentlyPinned) }
    }

    fun toggleArchived(peerId: String, currentlyArchived: Boolean) {
        viewModelScope.launch { repository.setConversationArchived(peerId, !currentlyArchived) }
    }

    fun toggleChatLocked(peerId: String, currentlyLocked: Boolean) {
        viewModelScope.launch { repository.setConversationLocked(peerId, !currentlyLocked) }
    }

    fun deleteConversation(peerId: String) {
        viewModelScope.launch { repository.deleteConversation(peerId) }
    }

    fun deleteCallLog(callId: String) {
        viewModelScope.launch { repository.deleteCallLog(callId) }
    }

    fun clearCallLogs() {
        viewModelScope.launch { repository.clearAllCallLogs() }
    }

    fun addContactById(peerId: String, alias: String, onAdded: (String) -> Unit) {
        viewModelScope.launch {
            val clean = peerId.trim().uppercase()
            if (!PayloadValidator.isValidUserId(clean)) {
                _contactFeedback.value = "Enter a valid DigiChat ID (DG-XXXX-XXXX-XXXX-XXXX)."
                return@launch
            }
            val selfId = repository.getIdentity()?.userId
            if (clean == selfId) {
                _contactFeedback.value = "You cannot add your own DigiChat ID."
                return@launch
            }
            runCatching {
                val contact = repository.addOrRequestContact(
                    peerId = clean,
                    displayName = alias.ifBlank { clean.take(12) },
                    publicKeySpki = "",
                    trustState = ContactEntity.TRUST_ACCEPTED
                )
                signalingClient.queryPresence(contact.peerId)
                contact
            }.onSuccess {
                _contactFeedback.value = "Contact added locally. Pair keys via QR or invite link for full verification."
                onAdded(it.peerId)
            }.onFailure {
                _contactFeedback.value = it.message ?: "Could not add contact."
            }
        }
    }

    fun addContactFromInviteLink(rawLink: String, onAdded: (String) -> Unit) {
        viewModelScope.launch {
            val parsed = PayloadValidator.parseInviteLink(rawLink)
            if (parsed == null) {
                _contactFeedback.value = "Invalid invitation link or QR payload."
                return@launch
            }
            val selfId = repository.getIdentity()?.userId
            if (parsed.userId == selfId) {
                _contactFeedback.value = "That invitation belongs to your own device."
                return@launch
            }
            runCatching {
                repository.addOrRequestContact(
                    peerId = parsed.userId,
                    displayName = parsed.displayName,
                    publicKeySpki = parsed.publicKeySpki,
                    trustState = ContactEntity.TRUST_ACCEPTED
                )
            }.onSuccess {
                _contactFeedback.value = "Added ${it.displayName} with verified identity key."
                onAdded(it.peerId)
            }.onFailure {
                _contactFeedback.value = it.message ?: "Failed to import invitation."
            }
        }
    }

    fun acceptPendingContact(peerId: String) {
        viewModelScope.launch { repository.acceptContact(peerId) }
    }

    fun blockContact(peerId: String, blocked: Boolean) {
        viewModelScope.launch { repository.setContactBlocked(peerId, blocked) }
    }

    fun markVerified(peerId: String, verified: Boolean) {
        viewModelScope.launch { repository.setContactVerified(peerId, verified) }
    }

    fun buildMyInviteLink(): String? {
        val id = identity.value ?: return null
        return PayloadValidator.buildInviteLink(id.userId, id.publicKeySpki, id.displayName)
    }
}
