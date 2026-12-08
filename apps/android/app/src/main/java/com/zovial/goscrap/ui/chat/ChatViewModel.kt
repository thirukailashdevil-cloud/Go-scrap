package com.zovial.goscrap.ui.chat

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.CachedUserEntity
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    val isSseConnected: StateFlow<Boolean> = container.sseClient.isConnected

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var typingJob: Job? = null

    fun startRealtime() {
        container.sseClient.start(listOf("conversations", "messages", "notifications", "pickup_requests"))
        refreshConversations()
    }

    fun stopRealtime() {
        container.sseClient.stop()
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
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSearchingUsers = true)
            container.authRepository.searchUsers(query)
                .onSuccess { users ->
                    _uiState.value = _uiState.value.copy(isSearchingUsers = false, searchResults = users)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSearchingUsers = false,
                        error = PbHelpers.parseErrorMessage(err, "Member search failed"),
                    )
                }
        }
    }

    fun openConversationWithUser(peerId: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.chatRepository.getOrCreateConversation(peerId)
                .onSuccess { conv ->
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    onReady(conv.id)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not start conversation"),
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
            _uiState.value = _uiState.value.copy(isLoading = true, currentPage = 1, error = null)
            container.chatRepository.markConversationRead(conversation)
            container.chatRepository.loadMessagesPage(conversation.id, page = 1)
                .onSuccess { totalPages ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        currentPage = 1,
                        hasMorePages = totalPages > 1,
                    )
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
        if (_uiState.value.isLoadingMore || !_uiState.value.hasMorePages) return
        val nextPage = _uiState.value.currentPage + 1
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingMore = true)
            container.chatRepository.loadMessagesPage(conversationId, page = nextPage)
                .onSuccess { totalPages ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        currentPage = nextPage,
                        hasMorePages = nextPage < totalPages,
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false)
                }
        }
    }

    fun markIncomingMessageRead(message: MessageEntity, myUserId: String) {
        val serverId = message.serverId ?: return
        if (message.senderId != myUserId && message.status != "READ") {
            viewModelScope.launch {
                container.chatRepository.markMessageStatus(serverId, "read")
            }
        }
    }

    fun onTyping(conversation: ConversationEntity) {
        if (typingJob?.isActive == true) return
        typingJob = viewModelScope.launch {
            container.chatRepository.sendTypingHeartbeat(conversation)
            delay(3000)
        }
    }

    fun sendMessage(
        conversationId: String,
        body: String,
        attachmentUri: Uri?,
        replyTo: MessageEntity?,
    ) {
        viewModelScope.launch {
            val preview = replyTo?.let { it.body.ifBlank { "Photo attachment" }.take(80) }
            container.chatRepository.sendMessage(
                conversationId = conversationId,
                bodyText = body,
                attachmentUri = attachmentUri,
                replyToServerId = replyTo?.serverId,
                replyPreview = preview,
            ).onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    error = PbHelpers.parseErrorMessage(err, "Message delivery failed"),
                )
            }
        }
    }

    fun retryMessage(clientMsgId: String) {
        viewModelScope.launch {
            container.chatRepository.retryMessage(clientMsgId)
        }
    }

    fun toggleBlock(peerId: String) {
        viewModelScope.launch {
            container.chatRepository.toggleBlockUser(peerId)
                .onSuccess { blocked ->
                    _uiState.value = _uiState.value.copy(
                        infoMessage = if (blocked) "User blocked." else "User unblocked.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Action failed"),
                    )
                }
        }
    }

    fun reportUser(peerId: String, conversationId: String, reason: String, details: String) {
        viewModelScope.launch {
            container.chatRepository.reportUser(peerId, conversationId, reason, details)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(infoMessage = "Report submitted for review.")
                }
                .onFailure { err ->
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
