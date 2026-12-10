package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.PickupEntity
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

class PickupRepository(
    private val context: Context,
    private val api: GoScrapApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
) {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeMyPickups(): Flow<List<PickupEntity>> =
        sessionStore.sessionFlow.flatMapLatest { session ->
            if (session.userId.isBlank()) flowOf(emptyList())
            else db.pickupDao().observeForUser(session.userId)
        }

    suspend fun fetchMyPickups(): Result<List<PickupDto>> = runCatching {
        val list = api.listMyPickups()
        cachePickups(list)
        list
    }

    suspend fun fetchAssignedPickups(status: String? = null): Result<List<PickupDto>> = runCatching {
        api.listAssignedPickups(status)
    }

    suspend fun fetchAllPickups(status: String? = null): Result<List<PickupDto>> = runCatching {
        api.listAllPickups(status)
    }

    suspend fun getPickupDetail(id: String): Result<PickupDto> = runCatching {
        api.getPickupDetail(id)
    }

    suspend fun createPickup(
        request: CreatePickupRequestDto,
        photoUris: List<Uri>,
    ): Result<PickupDto> = runCatching {
        val created = api.createPickup(request)
        photoUris.forEachIndexed { idx, uri ->
            val part = PbHelpers.uriToMultipart(context, uri, "file", "pickup_${idx + 1}.jpg")
            if (part != null) {
                runCatching {
                    api.uploadPickupImage(
                        id = created.id,
                        file = part,
                        category = "CUSTOMER_PICKUP",
                    )
                }
            }
        }
        val refreshed = api.getPickupDetail(created.id)
        cachePickups(listOf(refreshed))
        refreshed
    }

    suspend fun cancelPickup(id: String, reason: String? = null): Result<PickupDto> = runCatching {
        api.cancelPickup(id, CancelPickupRequestDto(reason))
    }

    suspend fun assignPickup(id: String, agentId: String, note: String? = null): Result<PickupDto> = runCatching {
        api.assignPickup(id, AssignPickupRequestDto(agentId, note))
    }

    suspend fun acceptPickup(id: String): Result<PickupDto> = runCatching {
        api.acceptPickup(id)
    }

    suspend fun startPickup(id: String): Result<PickupDto> = runCatching {
        api.startPickup(id)
    }

    suspend fun verifyPickup(id: String, request: VerifyPickupRequestDto): Result<PickupDto> = runCatching {
        api.verifyPickup(id, request)
    }

    suspend fun completePickup(id: String): Result<PickupDto> = runCatching {
        api.completePickup(id)
    }

    suspend fun uploadAgentWastePhoto(id: String, uri: Uri, caption: String? = null): Result<PickupImageDto> =
        runCatching {
            val part = PbHelpers.uriToMultipart(context, uri, "file", "waste_photo.jpg")
                ?: error("Could not read image")
            api.uploadPickupImage(id = id, file = part, category = "AGENT_WASTE", caption = caption)
        }

    suspend fun submitReview(pickupId: String, rating: Int, comment: String?): Result<ReviewDto> = runCatching {
        api.submitReview(pickupId, CreateReviewRequestDto(rating, comment))
    }

    suspend fun createComplaint(subject: String, description: String, pickupId: String? = null): Result<ComplaintDto> =
        runCatching { api.createComplaint(CreateComplaintRequestDto(pickupId, subject, description)) }

    suspend fun listMyComplaints(): Result<List<ComplaintDto>> = runCatching {
        api.listMyComplaints()
    }

    suspend fun listAllComplaints(): Result<List<ComplaintDto>> = runCatching {
        api.listAllComplaints()
    }

    suspend fun resolveComplaint(id: String, resolution: String, status: String = "RESOLVED"): Result<ComplaintDto> =
        runCatching { api.resolveComplaint(id, ResolveComplaintRequestDto(resolution, status)) }

    suspend fun syncPendingPickups() {
        // Kept for WorkManager compatibility; all new bookings go directly through NestJS REST.
        runCatching { fetchMyPickups() }
    }

    private suspend fun cachePickups(list: List<PickupDto>) {
        val entities = list.map { p ->
            PickupEntity(
                id = p.id,
                userId = p.customerId,
                materialsCsv = p.items.joinToString(", ") {
                    "${it.material?.name ?: "Scrap"} (${it.estimatedWeightKg} kg)"
                },
                address = p.addressSnapshot,
                city = p.citySnapshot,
                phone = p.customer?.phone.orEmpty(),
                preferredDate = p.scheduledDate.take(10),
                timeWindow = p.timeWindowLabel,
                notes = p.customerNotes.orEmpty(),
                photoUrl = p.images.firstOrNull()?.url.orEmpty(),
                status = p.status,
                syncPending = false,
                createdAt = p.createdAt,
            )
        }
        db.pickupDao().upsertAll(entities)
    }
}
