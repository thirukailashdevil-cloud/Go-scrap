package com.zovial.goscrap.ui.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.NotificationEntity
import com.zovial.goscrap.data.remote.dto.SupportTicketDto
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isSaving: Boolean = false,
    val isLoadingTickets: Boolean = false,
    val tickets: List<SupportTicketDto> = emptyList(),
    val error: String? = null,
    val supportError: String? = null,
    val notificationsError: String? = null,
    val successMessage: String? = null,
)

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    val notifications: StateFlow<List<NotificationEntity>> = container.notificationRepository.observeNotifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotifications: StateFlow<Int> = container.notificationRepository.observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    fun refreshProfile() {
        viewModelScope.launch {
            container.authRepository.fetchProfile()
        }
    }

    fun updateProfile(name: String, phone: String, address: String, city: String) {
        if (name.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Name cannot be empty.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, successMessage = null)
            container.authRepository.updateProfile(name, phone, address, city)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isSaving = false, successMessage = "Profile updated.")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to update profile"),
                    )
                }
        }
    }

    fun uploadAvatar(uri: Uri) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, successMessage = null)
            container.authRepository.uploadAvatar(uri)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isSaving = false, successMessage = "Profile picture updated.")
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to upload avatar"),
                    )
                }
        }
    }

    fun refreshNotifications() {
        viewModelScope.launch {
            container.notificationRepository.refresh()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(notificationsError = null)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        notificationsError = PbHelpers.parseErrorMessage(err, "Could not sync notifications"),
                    )
                }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            container.notificationRepository.markRead(id)
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { container.authRepository.setDarkTheme(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.authRepository.setNotificationsEnabled(enabled) }
    }

    fun loadSupportTickets() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingTickets = true, supportError = null)
            container.supportRepository.listTickets()
                .onSuccess { items ->
                    _uiState.value = _uiState.value.copy(isLoadingTickets = false, tickets = items)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingTickets = false,
                        supportError = PbHelpers.parseErrorMessage(err, "Could not load support tickets"),
                    )
                }
        }
    }

    fun submitSupportTicket(subject: String, category: String, message: String) {
        if (subject.isBlank() || message.isBlank()) {
            _uiState.value = _uiState.value.copy(supportError = "Subject and message are required.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, supportError = null, successMessage = null)
            container.supportRepository.submitTicket(subject, category, message)
                .onSuccess { created ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        tickets = listOf(created) + _uiState.value.tickets,
                        successMessage = "Support ticket submitted.",
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        supportError = PbHelpers.parseErrorMessage(err, "Failed to submit support ticket"),
                    )
                }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            container.sseClient.stop()
            container.authRepository.logout()
            onDone()
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, supportError = null, notificationsError = null, successMessage = null)
    }
}
