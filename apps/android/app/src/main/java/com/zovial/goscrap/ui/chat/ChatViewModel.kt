package com.zovial.goscrap.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.CachedUserEntity
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ChatUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMorePages: Boolean = false,
    val currentPage: Int = 1,
    val searchResults: List<CachedUserEntity> = emptyList(),
    val isSearchingUsers: Boolean = false,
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

    fun searchMembers(query: String) {
        // Support & pickup chats are provisioned cleanly via NestJS without exposing user directory to customers.
        _uiState.value = _uiState.value.copy(
            isSearchingUsers = false,
            searchResults = listOf(
                CachedUserEntity(
                    id = "support",
                    name = "GoScrap Support Desk",
                    avatarUrl = "",
                    city = "Chennai",
                    isOnline = true,
                    lastSeen = "",
                    updatedAt = System.currentTimeMillis(),
                ),
            ),
        )
    }

    fun openConversationWithUser(peerId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val targetPeer = if (peerId == "support") null else peerId
            container.chatRepository.openSupportOrPickupConversation(recipientUserId = targetPeer)
                .onSuccess { convId ->
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    onReady(convId)
                }
                .onFailure { err ->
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

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        container.chatRepository.observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        container.chatRepository.observeMessages(conversationId)

    fun loadInitialMessages(conversation: ConversationEntity) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.chatRepository.loadMessages(conversation.id)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isLoading = false)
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
        // Initial load fetches latest 100 messages from PostgreSQL.
    }

    fun markIncomingMessageRead(message: MessageEntity, myUserId: String) {
        if (message.senderId != myUserId && message.status != "READ") {
            viewModelScope.launch {
                container.chatRepository.markConversationRead(message.conversationId)
            }
        }
    }

    fun onTyping(conversation: ConversationEntity) {
        // Socket.IO typing indicator hook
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

    fun toggleBlock(peerId: String) {
        _uiState.value = _uiState.value.copy(infoMessage = "Use support tickets to escalate participant issues.")
    }

    fun reportUser(peerId: String, conversationId: String, reason: String, details: String) {
        viewModelScope.launch {
            container.pickupRepository.createComplaint(
                subject = "Chat report: $reason",
                description = "Conversation $conversationId ($peerId): $details",
            ).onSuccess {
                _uiState.value = _uiState.value.copy(infoMessage = "Report submitted to GoScrap Admin.")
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
