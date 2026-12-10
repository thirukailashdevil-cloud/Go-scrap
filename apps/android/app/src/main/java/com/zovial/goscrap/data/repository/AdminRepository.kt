package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*

class AdminRepository(private val api: GoScrapApi) {
    suspend fun getDashboard(): Result<AdminDashboardDto> = runCatching { api.adminDashboard() }
    suspend fun listUsers(role: String? = null): Result<List<UserDto>> = runCatching { api.adminUsers(role) }
    suspend fun createStaffUser(req: CreateStaffUserRequestDto): Result<UserDto> = runCatching { api.adminCreateUser(req) }
    suspend fun updateUserStatus(id: String, isActive: Boolean): Result<UserDto> =
        runCatching { api.adminUpdateUserStatus(id, UpdateUserStatusRequestDto(isActive)) }
    suspend fun listAuditLogs(limit: Int = 50): Result<List<AuditLogDto>> = runCatching { api.adminAuditLogs(limit) }
}
