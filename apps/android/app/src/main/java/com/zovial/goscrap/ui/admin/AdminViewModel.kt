package com.zovial.goscrap.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.remote.dto.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AdminUiState(
    val isLoading: Boolean = false,
    val dashboard: AdminDashboardDto = AdminDashboardDto(),
    val pickups: List<PickupDto> = emptyList(),
    val users: List<UserDto> = emptyList(),
    val materials: List<MaterialDto> = emptyList(),
    val complaints: List<ComplaintDto> = emptyList(),
    val auditLogs: List<AuditLogDto> = emptyList(),
    val error: String? = null,
    val successMessage: String? = null,
) {
    val agents: List<UserDto> get() = users.filter { it.role == "PICKUP_AGENT" && it.isActive }
}

class AdminViewModel(private val container: AppContainer) : ViewModel() {
    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val dash = container.adminRepository.getDashboard().getOrDefault(_uiState.value.dashboard)
            val pickups = container.pickupRepository.fetchAllPickups().getOrDefault(_uiState.value.pickups)
            val users = container.adminRepository.listUsers().getOrDefault(_uiState.value.users)
            val materials = container.catalogRepository.getMaterials(all = true).getOrDefault(_uiState.value.materials)
            val complaints = container.pickupRepository.listAllComplaints().getOrDefault(_uiState.value.complaints)
            val logs = container.adminRepository.listAuditLogs(50).getOrDefault(_uiState.value.auditLogs)

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                dashboard = dash,
                pickups = pickups,
                users = users,
                materials = materials,
                complaints = complaints,
                auditLogs = logs,
            )
        }
    }

    fun assignAgent(pickupId: String, agentId: String) {
        viewModelScope.launch {
            container.pickupRepository.assignPickup(pickupId, agentId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(successMessage = "Agent assigned.")
                    refreshAll()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(error = PbHelpers.parseErrorMessage(err, "Assignment failed"))
                }
        }
    }

    fun createAgent(name: String, email: String, phone: String, password: String) {
        viewModelScope.launch {
            container.adminRepository.createStaffUser(
                CreateStaffUserRequestDto(
                    email = email.trim(),
                    password = password,
                    fullName = name.trim(),
                    phone = phone.trim().ifBlank { null },
                    role = "PICKUP_AGENT",
                ),
            ).onSuccess {
                _uiState.value = _uiState.value.copy(successMessage = "Pickup Agent ${it.fullName} created.")
                refreshAll()
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = PbHelpers.parseErrorMessage(err, "Could not create agent"))
            }
        }
    }

    fun toggleUserStatus(userId: String, isActive: Boolean) {
        viewModelScope.launch {
            container.adminRepository.updateUserStatus(userId, isActive)
                .onSuccess { refreshAll() }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(error = PbHelpers.parseErrorMessage(err, "Update failed"))
                }
        }
    }

    fun updateMaterialRate(material: MaterialDto, newRate: Double) {
        viewModelScope.launch {
            container.catalogRepository.upsertMaterial(
                UpsertMaterialRequestDto(
                    categoryId = material.categoryId,
                    code = material.code,
                    name = material.name,
                    unit = material.unit,
                    shortNote = material.shortNote,
                    preparationDetail = material.preparationDetail,
                    baseRatePerUnit = newRate,
                    minWeightKg = material.minWeightKg,
                    isActive = material.isActive,
                ),
            ).onSuccess {
                _uiState.value = _uiState.value.copy(successMessage = "Updated ${material.name} rate to ₹$newRate.")
                refreshAll()
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = PbHelpers.parseErrorMessage(err, "Rate update failed"))
            }
        }
    }

    fun resolveComplaint(complaintId: String, resolution: String) {
        viewModelScope.launch {
            container.pickupRepository.resolveComplaint(complaintId, resolution, "RESOLVED")
                .onSuccess {
                    _uiState.value = _uiState.value.copy(successMessage = "Complaint resolved.")
                    refreshAll()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(error = PbHelpers.parseErrorMessage(err, "Failed to resolve"))
                }
        }
    }
}
