package com.zovial.goscrap.ui.agent

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.remote.dto.PickupDto
import com.zovial.goscrap.data.remote.dto.VerifyItemRequestDto
import com.zovial.goscrap.data.remote.dto.VerifyPickupRequestDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AgentUiState(
    val isLoading: Boolean = false,
    val isActing: Boolean = false,
    val pickups: List<PickupDto> = emptyList(),
    val error: String? = null,
    val successMessage: String? = null,
)

class AgentViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            container.pickupRepository.fetchAssignedPickups()
                .onSuccess { list ->
                    _uiState.value = _uiState.value.copy(isLoading = false, pickups = list)
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = PbHelpers.parseErrorMessage(err, "Failed to load assigned pickups"),
                    )
                }
        }
    }

    fun accept(pickupId: String) = performAction("Pickup accepted") {
        container.pickupRepository.acceptPickup(pickupId)
    }

    fun start(pickupId: String) = performAction("Pickup started") {
        container.pickupRepository.startPickup(pickupId)
    }

    fun verify(pickupId: String, itemWeights: Map<String, Double>, notes: String) =
        performAction("Weights verified") {
            container.pickupRepository.verifyPickup(
                pickupId,
                VerifyPickupRequestDto(
                    items = itemWeights.map { (id, kg) ->
                        VerifyItemRequestDto(pickupItemId = id, verifiedWeightKg = kg)
                    },
                    agentNotes = notes.ifBlank { null },
                ),
            )
        }

    fun uploadWastePhoto(pickupId: String, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isActing = true, error = null, successMessage = null)
            container.pickupRepository.uploadAgentWastePhoto(pickupId, uri, "Verified waste photo")
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isActing = false, successMessage = "Waste photo uploaded.")
                    refresh()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isActing = false,
                        error = PbHelpers.parseErrorMessage(err, "Photo upload failed"),
                    )
                }
        }
    }

    fun complete(pickupId: String) = performAction("Pickup completed!") {
        container.pickupRepository.completePickup(pickupId)
    }

    private fun performAction(msg: String, block: suspend () -> Result<PickupDto>) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isActing = true, error = null, successMessage = null)
            block()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isActing = false, successMessage = msg)
                    refresh()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isActing = false,
                        error = PbHelpers.parseErrorMessage(err, "Action failed"),
                    )
                }
        }
    }
}
