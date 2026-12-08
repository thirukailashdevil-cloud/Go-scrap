package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.remote.PocketBaseApi
import com.zovial.goscrap.data.remote.dto.SupportTicketCreateDto
import com.zovial.goscrap.data.remote.dto.SupportTicketDto

class SupportRepository(
    private val api: PocketBaseApi,
    private val sessionStore: SessionStore,
) {
    suspend fun listTickets(): Result<List<SupportTicketDto>> = runCatching {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return@runCatching emptyList()
        api.listSupportTickets().items
    }

    suspend fun submitTicket(
        subject: String,
        category: String,
        message: String,
    ): Result<SupportTicketDto> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn) { "Please sign in first" }
        api.createSupportTicket(
            SupportTicketCreateDto(
                user = session.userId,
                subject = subject.trim(),
                category = category,
                message = message.trim(),
                status = "open",
            )
        )
    }
}
