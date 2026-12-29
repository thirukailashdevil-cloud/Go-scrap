package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*

class AdminRepository(private val api: GoScrapApi) {
    suspend fun getDashboard(): Result<AdminDashboardDto> = runCatching { api.adminDashboard() }
    suspend fun listUsers(role: String? = null, q: String? = null): Result<List<UserDto>> =
        runCatching { api.adminUsers(role, q) }
    suspend fun listAgentsSummary(): Result<List<AgentSummaryDto>> =
        runCatching { api.adminAgentsSummary() }
    suspend fun createStaffUser(req: CreateStaffUserRequestDto): Result<UserDto> = runCatching { api.adminCreateUser(req) }
    suspend fun updateUserStatus(id: String, isActive: Boolean): Result<UserDto> =
        runCatching { api.adminUpdateUserStatus(id, UpdateUserStatusRequestDto(isActive)) }
    suspend fun listAuditLogs(limit: Int = 50): Result<List<AuditLogDto>> = runCatching { api.adminAuditLogs(limit) }
    suspend fun listAgentRequests(status: String? = null): Result<List<AgentRegistrationRequestDto>> =
        runCatching { api.adminAgentRequests(status) }
    suspend fun getAgentRequest(id: String): Result<AgentRegistrationRequestDto> =
        runCatching { api.adminAgentRequestDetail(id) }
    suspend fun getAgentRequestDocuments(id: String): Result<AgentSignedDocsResponseDto> =
        runCatching { api.adminAgentRequestDocuments(id) }
    suspend fun approveAgentRequest(id: String): Result<ApproveAgentResponseDto> =
        runCatching { api.adminApproveAgentRequest(id) }
    suspend fun rejectAgentRequest(id: String, reason: String): Result<AgentRegistrationRequestDto> =
        runCatching { api.adminRejectAgentRequest(id, RejectAgentRequestDto(reason)) }
    suspend fun requestAgentCorrection(id: String, notes: String): Result<AgentRegistrationRequestDto> =
        runCatching { api.adminRequestAgentCorrection(id, RequestAgentCorrectionDto(notes)) }
    suspend fun listNotifications(): Result<List<NotificationDto>> =
        runCatching { api.adminNotifications() }
}
