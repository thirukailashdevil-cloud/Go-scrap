package com.zovial.goscrap.ui.pickups

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.remote.dto.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PickupUiState(
    val isRefreshing: Boolean = false,
    val isSubmitting: Boolean = false,
    val pickups: List<PickupDto> = emptyList(),
    val materials: List<MaterialDto> = emptyList(),
    val slots: List<PickupSlotDto> = emptyList(),
    val addresses: List<AddressDto> = emptyList(),
    val error: String? = null,
    val successMessage: String? = null,
)

class PickupViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(PickupUiState())
    val uiState: StateFlow<PickupUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, error = null)
            val materials = container.catalogRepository.getMaterials().getOrDefault(_uiState.value.materials)
            val slots = container.catalogRepository.getSlots().getOrDefault(_uiState.value.slots)
            val addresses = container.catalogRepository.listAddresses().getOrDefault(_uiState.value.addresses)

            container.pickupRepository.fetchMyPickups()
                .onSuccess { list ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        pickups = list,
                        materials = materials,
                        slots = slots,
                        addresses = addresses,
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isRefreshing = false,
                        materials = materials,
                        slots = slots,
                        addresses = addresses,
                        error = PbHelpers.parseErrorMessage(err, "Could not load pickups"),
                    )
                }
        }
    }

    fun submitPickup(
        materialWeights: Map<String, Double>,
        selectedAddressId: String?,
        addressSnapshot: String,
        citySnapshot: String,
        pincodeSnapshot: String,
        slotId: String?,
        timeWindowLabel: String,
        preferredDate: String,
        notes: String,
        photoUris: List<Uri>,
        onSuccess: () -> Unit,
    ) {
        val validItems = materialWeights.filterValues { it > 0.0 }
        when {
            validItems.isEmpty() ->
                _uiState.value = _uiState.value.copy(error = "Select at least one material and weight (kg).")
            selectedAddressId == null && (addressSnapshot.isBlank() || citySnapshot.isBlank() || pincodeSnapshot.isBlank()) ->
                _uiState.value = _uiState.value.copy(error = "Provide a pickup address, city, and pincode.")
            else -> viewModelScope.launch {
                _uiState.value = _uiState.value.copy(isSubmitting = true, error = null, successMessage = null)
                val req = CreatePickupRequestDto(
                    addressId = selectedAddressId,
                    addressSnapshot = if (selectedAddressId == null) addressSnapshot.trim() else null,
                    citySnapshot = if (selectedAddressId == null) citySnapshot.trim() else null,
                    pincodeSnapshot = if (selectedAddressId == null) pincodeSnapshot.trim() else null,
                    slotId = slotId,
                    timeWindowLabel = timeWindowLabel,
                    scheduledDate = "${preferredDate}T09:00:00.000Z",
                    customerNotes = notes.trim().ifBlank { null },
                    items = validItems.map { (matId, kg) ->
                        PickupItemRequestDto(materialId = matId, estimatedWeightKg = kg)
                    },
                )
                container.pickupRepository.createPickup(req, photoUris)
                    .onSuccess { created ->
                        _uiState.value = _uiState.value.copy(
                            isSubmitting = false,
                            successMessage = "Pickup ${created.pickupCode} booked (Est. ₹${created.estimatedValueInr.toInt()}).",
                        )
                        refresh()
                        onSuccess()
                    }
                    .onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isSubmitting = false,
                            error = PbHelpers.parseErrorMessage(err, "Failed to book pickup"),
                        )
                    }
            }
        }
    }

    fun cancelPickup(id: String) {
        viewModelScope.launch {
            container.pickupRepository.cancelPickup(id, "Cancelled by customer")
                .onSuccess {
                    _uiState.value = _uiState.value.copy(successMessage = "Pickup cancelled.")
                    refresh()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not cancel pickup"),
                    )
                }
        }
    }

    fun submitReview(pickupId: String, rating: Int, comment: String) {
        viewModelScope.launch {
            container.pickupRepository.submitReview(pickupId, rating, comment.ifBlank { null })
                .onSuccess {
                    _uiState.value = _uiState.value.copy(successMessage = "Thank you for your review!")
                    refresh()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        error = PbHelpers.parseErrorMessage(err, "Could not submit review"),
                    )
                }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, successMessage = null)
    }
}
