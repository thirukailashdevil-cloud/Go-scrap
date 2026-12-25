package com.zovial.goscrap.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.CachedUserEntity
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.data.remote.dto.PublicCustomerProfileDto
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ChatUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMorePages: Boolean = false,
    val currentPage: Int = 1,
    val searchResults: List<CachedUserEntity> = emptyList(),
    val discoveredCustomer: PublicCustomerProfileDto? = null,
    val hasSearchedCustomer: Boolean = false,
    val isSearchingUsers: Boolean = false,
    val searchError: String? = null,
    val inspectedProfile: PublicCustomerProfileDto? = null,
    val error: String? = null,
    val infoMessage: String? = null,
)

class ChatViewModel(private val container: AppContainer) : ViewModel() {
    val conversations: StateFlow<List<ConversationEntity>> = container.chatRepository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalUnread: StateFlow<Int> = container.chatRepository.observeTotalUnread()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val isSseConnected: StateFlow<Boolean> = container.chatRepository.isSocketConnected

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var lastTypingSentAt = 0L

    fun startRealtime() {
        container.chatRepository.startRealtime()
        refreshConversations()
    }

    fun stopRealtime() {
        container.chatRepository.stopRealtime()
    }

    fun refreshConversations() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.chatRepository.refreshConversations()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Unable to sync conversations"),
                    )
                }
        }
    }

    fun searchCustomerByGoScrapId(rawQuery: String) {
        val cleaned = rawQuery.trim().uppercase().replace(" ", "")
        if (!Regex("^GS-\\d{6,}$").matches(cleaned)) {
            _uiState.value = _uiState.value.copy(
                isSearchingUsers = false,
                hasSearchedCustomer = false,
                discoveredCustomer = null,
                searchError = "Invalid GoScrap ID format. Example: GS-100001",
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSearchingUsers = true,
                hasSearchedCustomer = false,
                discoveredCustomer = null,
                searchError = null,
            )
            container.authRepository.searchCustomerByGoScrapId(cleaned)
                .onSuccess { customer ->
                    _uiState.value = _uiState.value.copy(
                        isSearchingUsers = false,
                        hasSearchedCustomer = true,
                        discoveredCustomer = customer,
                        searchError = null,
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSearchingUsers = false,
                        hasSearchedCustomer = true,
                        discoveredCustomer = null,
                        searchError = PbHelpers.parseErrorMessage(err, "Customer not found"),
                    )
                }
        }
    }

    fun clearDiscoverySearch() {
        _uiState.value = _uiState.value.copy(
            discoveredCustomer = null,
            hasSearchedCustomer = false,
            isSearchingUsers = false,
            searchError = null,
        )
    }

    fun startDirectChatWithGoScrapId(goScrapId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, searchError = null)
            container.chatRepository.openDirectConversationByGoScrapId(goScrapId)
                .onSuccess { convId ->
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    onReady(convId)
                }
                .onFailure { err ->
                    val msg = PbHelpers.parseErrorMessage(err, "Could not start direct chat")
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = msg,
                        searchError = msg,
                    )
                }
        }
    }

    fun openConversationWithUser(peerId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val result = if (peerId == "support") {
                container.chatRepository.openSupportOrPickupConversation(recipientUserId = null)
            } else {
                container.chatRepository.openDirectConversationByUserId(peerId)
            }
            result.onSuccess { convId ->
                _uiState.value = _uiState.value.copy(isLoading = false)
                onReady(convId)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = PbHelpers.parseErrorMessage(err, "Could not start conversation"),
                )
            }
        }
    }

    fun openPickupConversation(pickupId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.chatRepository.openSupportOrPickupConversation(pickupId = pickupId)
                .onSuccess { convId ->
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    onReady(convId)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not open pickup chat"),
                    )
                }
        }
    }

    fun loadPublicProfile(userId: String) {
        if (userId.isBlank()) return
        viewModelScope.launch {
            container.authRepository.getPublicProfile(userId)
                .onSuccess { profile ->
                    _uiState.value = _uiState.value.copy(inspectedProfile = profile)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not load public profile"),
                    )
                }
        }
    }

    fun dismissInspectedProfile() {
        _uiState.value = _uiState.value.copy(inspectedProfile = null)
    }

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        container.chatRepository.observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        container.chatRepository.observeMessages(conversationId)

    fun loadInitialMessages(conversation: ConversationEntity) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.chatRepository.loadMessages(conversation.id)
                .onSuccess { hasMore ->
                    _uiState.value = _uiState.value.copy(isLoading = false, hasMorePages = hasMore)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not load messages"),
                    )
                }
        }
    }

    fun loadMoreMessages(conversationId: String) {
        if (_uiState.value.isLoadingMore) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
            container.chatRepository.loadOlderMessages(conversationId)
                .onSuccess { hasMore ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        hasMorePages = hasMore,
                        currentPage = _uiState.value.currentPage + 1,
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not load older messages"),
                    )
                }
        }
    }

    fun markIncomingMessageRead(message: MessageEntity, myUserId: String) {
        if (message.senderId != myUserId && message.status != "READ") {
            viewModelScope.launch {
                container.chatRepository.markConversationRead(message.conversationId)
            }
        }
    }

    fun onTyping(conversation: ConversationEntity) {
        val now = System.currentTimeMillis()
        if (now - lastTypingSentAt > 1500) {
            lastTypingSentAt = now
            container.chatRepository.sendTyping(conversation.id, true)
        }
    }

    fun sendMessage(
        conversationId: String,
        body: String,
        attachmentUri: Uri?,
        replyTo: MessageEntity?,
    ) {
        viewModelScope.launch {
            container.chatRepository.sendMessage(
                conversationId = conversationId,
                body = body,
                attachmentUri = attachmentUri,
                replyTo = replyTo,
            ).onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    error = PbHelpers.parseErrorMessage(err, "Message delivery failed"),
                )
            }
        }
    }

    fun retryMessage(clientMsgId: String) {
        viewModelScope.launch {
            val all = container.database.messageDao().getUnsentMessages()
            val target = all.firstOrNull { it.clientMsgId == clientMsgId } ?: return@launch
            container.chatRepository.retryMessage(target)
        }
    }

    fun toggleMute(conversationId: String, currentlyMuted: Boolean) {
        if (conversationId.isBlank()) return
        viewModelScope.launch {
            container.chatRepository.toggleConversationMute(
                conversationId = conversationId,
                muted = !currentlyMuted,
            ).onSuccess { nowMuted ->
                _uiState.value = _uiState.value.copy(
                    infoMessage = if (nowMuted) "Notifications muted for this chat." else "Notifications unmuted for this chat.",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    error = PbHelpers.parseErrorMessage(err, "Could not update mute setting"),
                )
            }
        }
    }

    fun togglePin(conversationId: String, currentlyPinned: Boolean) {
        if (conversationId.isBlank()) return
        viewModelScope.launch {
            container.chatRepository.toggleConversationPin(conversationId, !currentlyPinned)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        infoMessage = if (!currentlyPinned) "Chat pinned." else "Chat unpinned.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not update pin"),
                    )
                }
        }
    }

    fun toggleArchive(conversationId: String, currentlyArchived: Boolean) {
        if (conversationId.isBlank()) return
        viewModelScope.launch {
            container.chatRepository.toggleConversationArchive(conversationId, !currentlyArchived)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        infoMessage = if (!currentlyArchived) "Chat archived." else "Chat unarchived.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not archive chat"),
                    )
                }
        }
    }

    fun editMessage(serverId: String, newBody: String) {
        viewModelScope.launch {
            container.chatRepository.editMessage(serverId, newBody)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(infoMessage = "Message edited.")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not edit message"),
                    )
                }
        }
    }

    fun deleteMessage(serverId: String) {
        viewModelScope.launch {
            container.chatRepository.deleteMessage(serverId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(infoMessage = "Message deleted.")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not delete message"),
                    )
                }
        }
    }

    fun toggleReaction(serverId: String, emoji: String) {
        viewModelScope.launch {
            container.chatRepository.toggleReaction(serverId, emoji)
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not react to message"),
                    )
                }
        }
    }

    fun toggleStar(serverId: String) {
        viewModelScope.launch {
            container.chatRepository.toggleStar(serverId)
                .onSuccess { starred ->
                    _uiState.value = _uiState.value.copy(
                        infoMessage = if (starred) "Message starred." else "Star removed.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not update star"),
                    )
                }
        }
    }

    fun forwardMessage(serverId: String, targetConversationId: String) {
        viewModelScope.launch {
            container.chatRepository.forwardMessage(serverId, targetConversationId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(infoMessage = "Message forwarded.")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not forward message"),
                    )
                }
        }
    }

    fun toggleBlock(peerId: String, conversationId: String = "", currentlyBlocked: Boolean = false) {
        if (peerId.isBlank()) return
        viewModelScope.launch {
            val res = if (currentlyBlocked) {
                container.authRepository.unblockUser(peerId)
            } else {
                container.authRepository.blockUser(peerId)
            }
            res.onSuccess {
                val nextBlocked = !currentlyBlocked
                if (conversationId.isNotBlank()) {
                    container.chatRepository.setConversationBlocked(conversationId, nextBlocked)
                }
                _uiState.value.discoveredCustomer?.takeIf { it.id == peerId }?.let { prev ->
                    _uiState.value = _uiState.value.copy(
                        discoveredCustomer = prev.copy(isBlocked = nextBlocked),
                    )
                }
                _uiState.value.inspectedProfile?.takeIf { it.id == peerId }?.let { prev ->
                    _uiState.value = _uiState.value.copy(
                        inspectedProfile = prev.copy(isBlocked = nextBlocked),
                    )
                }
                _uiState.value = _uiState.value.copy(
                    infoMessage = if (nextBlocked) "Customer blocked." else "Customer unblocked.",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    error = PbHelpers.parseErrorMessage(err, "Could not update block status"),
                )
            }
        }
    }

    fun reportUser(peerId: String, conversationId: String, reason: String, details: String) {
        if (peerId.isBlank()) return
        viewModelScope.launch {
            container.authRepository.reportUser(
                userId = peerId,
                reason = reason,
                details = details,
                conversationId = conversationId.takeIf { it.isNotBlank() },
            ).onSuccess {
                _uiState.value = _uiState.value.copy(infoMessage = "Report submitted securely.")
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    error = PbHelpers.parseErrorMessage(err, "Could not submit report"),
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, infoMessage = null)
    }
}
