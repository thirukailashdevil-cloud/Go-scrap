package com.zovial.goscrap.ui.pickups

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.PickupEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PickupUiState(
    val isRefreshing: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: String? = null,
    val successMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PickupViewModel(private val container: AppContainer) : ViewModel() {
    val pickups: StateFlow<List<PickupEntity>> = container.authRepository.sessionFlow
        .flatMapLatest { session ->
            if (session.userId.isBlank()) flowOf(emptyList())
            else container.pickupRepository.observePickups(session.userId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(PickupUiState())
    val uiState: StateFlow<PickupUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, error = null)
            container.pickupRepository.refreshPickups()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isRefreshing = false)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        error = PbHelpers.parseErrorMessage(err, "Could not load pickup history"),
                    )
                }
        }
    }

    fun submitPickup(
        materials: List<String>,
        address: String,
        city: String,
        phone: String,
        preferredDate: String,
        timeWindow: String,
        notes: String,
        photoUri: Uri?,
        onSuccess: () -> Unit,
    ) {
        when {
            materials.isEmpty() -> _uiState.value = _uiState.value.copy(error = "Select at least one material category.")
            address.isBlank() -> _uiState.value = _uiState.value.copy(error = "Pickup address is required.")
            city.isBlank() -> _uiState.value = _uiState.value.copy(error = "City is required.")
            phone.length < 8 -> _uiState.value = _uiState.value.copy(error = "Enter a valid phone number.")
            preferredDate.isBlank() -> _uiState.value = _uiState.value.copy(error = "Choose a preferred date.")
            timeWindow.isBlank() -> _uiState.value = _uiState.value.copy(error = "Choose a time window.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isSubmitting = true, error = null, successMessage = null)
                container.pickupRepository.createPickup(
                    materials = materials,
                    address = address,
                    city = city,
                    phone = phone,
                    preferredDate = preferredDate,
                    timeWindow = timeWindow,
                    notes = notes,
                    photoUri = photoUri,
                ).onSuccess { entity ->
                    val msg = if (entity.syncPending) {
                        "Saved offline. Pickup request will sync automatically when online."
                    } else {
                        "Pickup request submitted (status: pending)."
                    }
                    _uiState.value = _uiState.value.copy(isSubmitting = false, successMessage = msg)
                    onSuccess()
                }.onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSubmitting = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to submit pickup"),
                    )
                }
            }
        }
    }

    fun cancelPickup(id: String) {
        viewModelScope.launch {
            container.pickupRepository.cancelPickup(id)
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not cancel pickup"),
                    )
                }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, successMessage = null)
    }
}
