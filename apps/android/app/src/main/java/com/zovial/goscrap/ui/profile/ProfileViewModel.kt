package com.zovial.goscrap.ui.profile

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.NotificationEntity
import com.zovial.goscrap.data.remote.dto.AddressDto
import com.zovial.goscrap.data.remote.dto.ComplaintDto
import com.zovial.goscrap.data.remote.dto.CreateAddressRequestDto
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ProfileUiState(
    val isSaving: Boolean = false,
    val isLoadingTickets: Boolean = false,
    val tickets: List<ComplaintDto> = emptyList(),
    val addresses: List<AddressDto> = emptyList(),
    val error: String? = null,
    val supportError: String? = null,
    val notificationsError: String? = null,
    val successMessage: String? = null,
)

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    val notifications: StateFlow<List<NotificationEntity>> = container.notificationRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotifications: StateFlow<Int> = container.notificationRepository.observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    fun refreshProfile() {
        viewModelScope.launch {
            container.authRepository.fetchProfile()
            loadAddresses()
        }
    }

    fun updateProfile(name: String, phone: String) {
        if (name.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Name cannot be empty.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, successMessage = null)
            container.authRepository.updateProfile(name, phone)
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

    fun loadAddresses() {
        viewModelScope.launch {
            container.catalogRepository.listAddresses()
                .onSuccess { list ->
                    _uiState.value = _uiState.value.copy(addresses = list)
                }
        }
    }

    fun createAddress(label: String, line1: String, city: String, pincode: String) {
        if (line1.isBlank() || city.isBlank() || pincode.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Address line, city and pincode are required.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null, successMessage = null)
            container.catalogRepository.createAddress(
                CreateAddressRequestDto(
                    label = label.ifBlank { "Home" },
                    addressLine1 = line1.trim(),
                    city = city.trim(),
                    pincode = pincode.trim(),
                    isDefault = true,
                ),
            ).onSuccess {
                _uiState.value = _uiState.value.copy(isSaving = false, successMessage = "Address saved.")
                loadAddresses()
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = PbHelpers.parseErrorMessage(err, "Could not save address"),
                )
            }
        }
    }

    fun setDefaultAddress(id: String) {
        viewModelScope.launch {
            container.catalogRepository.setDefaultAddress(id)
                .onSuccess { loadAddresses() }
        }
    }

    fun deleteAddress(id: String) {
        viewModelScope.launch {
            container.catalogRepository.deleteAddress(id)
                .onSuccess { loadAddresses() }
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

    fun setShowOnlineStatus(enabled: Boolean) {
        viewModelScope.launch {
            container.authRepository.updatePrivacyAndNotifications(showOnlineStatus = enabled)
        }
    }

    fun setShowLastSeen(enabled: Boolean) {
        viewModelScope.launch {
            container.authRepository.updatePrivacyAndNotifications(showLastSeen = enabled)
        }
    }

    fun removeSavedAccount(email: String) {
        viewModelScope.launch {
            container.authRepository.removeSavedAccount(email)
        }
    }

    fun logoutAllDevices(onDone: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, error = null)
            container.chatRepository.stopRealtime()
            container.authRepository.logoutAllDevices()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isSaving = false)
                    onDone()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSaving = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to log out from all devices"),
                    )
                }
        }
    }

    fun loadSupportTickets() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingTickets = true, supportError = null)
            container.pickupRepository.listMyComplaints()
                .onSuccess { items ->
                    _uiState.value = _uiState.value.copy(isLoadingTickets = false, tickets = items)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingTickets = false,
                        supportError = PbHelpers.parseErrorMessage(err, "Could not load complaints"),
                    )
                }
        }
    }

    fun submitSupportTicket(subject: String, category: String, message: String) {
        if (subject.isBlank() || message.isBlank()) {
            _uiState.value = _uiState.value.copy(supportError = "Subject and description are required.")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, supportError = null, successMessage = null)
            container.pickupRepository.createComplaint(
                subject = "[$category] $subject",
                description = message,
            ).onSuccess { created ->
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    tickets = listOf(created) + _uiState.value.tickets,
                    successMessage = "Ticket ${created.ticketCode} submitted.",
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    supportError = PbHelpers.parseErrorMessage(err, "Failed to submit ticket"),
                )
            }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            container.chatRepository.stopRealtime()
            container.authRepository.logout()
            onDone()
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, supportError = null, notificationsError = null, successMessage = null)
    }
}
