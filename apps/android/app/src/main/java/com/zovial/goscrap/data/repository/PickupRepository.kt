package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.PickupEntity
import com.zovial.goscrap.data.remote.PocketBaseApi
import com.zovial.goscrap.data.remote.dto.PickupRequestCreateDto
import com.zovial.goscrap.data.remote.dto.PickupRequestDto
import com.zovial.goscrap.data.remote.dto.PickupRequestPatchDto
import com.zovial.goscrap.worker.PickupSyncWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.util.UUID

class PickupRepository(
    private val context: Context,
    private val api: PocketBaseApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
) {
    fun observePickups(userId: String): Flow<List<PickupEntity>> = db.pickupDao().observeForUser(userId)

    suspend fun refreshPickups(): Result<Unit> = runCatching {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return@runCatching
        val resp = api.listPickups(page = 1, perPage = 50)
        val entities = resp.items.map { it.toEntity(syncPending = false) }
        db.pickupDao().upsertAll(entities)
    }

    suspend fun createPickup(
        materials: List<String>,
        address: String,
        city: String,
        phone: String,
        preferredDate: String,
        timeWindow: String,
        notes: String,
        photoUri: Uri?,
    ): Result<PickupEntity> {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return Result.failure(IllegalStateException("Please sign in first"))

        val localId = "local_${UUID.randomUUID()}"
        val localEntity = PickupEntity(
            id = localId,
            userId = session.userId,
            materialsCsv = materials.joinToString(", "),
            address = address.trim(),
            city = city.trim(),
            phone = phone.trim(),
            preferredDate = preferredDate.trim(),
            timeWindow = timeWindow,
            notes = notes.trim(),
            photoUrl = photoUri?.toString().orEmpty(),
            status = "pending",
            syncPending = true,
            createdAt = Instant.now().toString(),
        )
        db.pickupDao().upsert(localEntity)

        return runCatching {
            val remote = uploadPickupToServer(
                userId = session.userId,
                materials = materials,
                address = address.trim(),
                city = city.trim(),
                phone = phone.trim(),
                preferredDate = preferredDate.trim(),
                timeWindow = timeWindow,
                notes = notes.trim(),
                photoUri = photoUri,
            )
            db.pickupDao().deleteById(localId)
            val synced = remote.toEntity(syncPending = false)
            db.pickupDao().upsert(synced)
            synced
        }.recoverCatching { err ->
            // Queue for WorkManager retry if offline or transient network error; surface HTTP 4xx errors.
            if (err is retrofit2.HttpException && err.code() in 400..499) {
                db.pickupDao().deleteById(localId)
                throw err
            }
            enqueuePickupSync()
            localEntity
        }
    }

    suspend fun cancelPickup(pickupId: String): Result<Unit> = runCatching {
        val session = sessionStore.current()
        if (pickupId.startsWith("local_")) {
            db.pickupDao().deleteById(pickupId)
            return@runCatching
        }
        val updated = api.updatePickup(
            pickupId,
            PickupRequestPatchDto(user = session.userId, status = "cancelled"),
        )
        db.pickupDao().upsert(updated.toEntity(syncPending = false))
    }

    suspend fun syncPendingPickups() {
        val pending = db.pickupDao().getPendingSync()
        for (item in pending) {
            runCatching {
                val materials = item.materialsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val photoUri = item.photoUrl.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
                val remote = uploadPickupToServer(
                    userId = item.userId,
                    materials = materials,
                    address = item.address,
                    city = item.city,
                    phone = item.phone,
                    preferredDate = item.preferredDate,
                    timeWindow = item.timeWindow,
                    notes = item.notes,
                    photoUri = photoUri,
                )
                db.pickupDao().deleteById(item.id)
                db.pickupDao().upsert(remote.toEntity(syncPending = false))
            }
        }
    }

    private suspend fun uploadPickupToServer(
        userId: String,
        materials: List<String>,
        address: String,
        city: String,
        phone: String,
        preferredDate: String,
        timeWindow: String,
        notes: String,
        photoUri: Uri?,
    ): PickupRequestDto {
        val photoPart = photoUri?.let { PbHelpers.uriToMultipart(context, it, "photo", "pickup.jpg") }
        if (photoPart == null) {
            return api.createPickup(
                PickupRequestCreateDto(
                    user = userId,
                    materialTypes = materials,
                    address = address,
                    city = city,
                    phone = phone,
                    preferredDate = preferredDate,
                    timeWindow = timeWindow,
                    notes = notes,
                    status = "pending",
                )
            )
        }
        val plain = "text/plain".toMediaType()
        val jsonType = "application/json".toMediaType()
        val materialsJson = Json.encodeToJsonElement(materials).toString()
        return api.createPickupWithPhoto(
            user = userId.toRequestBody(plain),
            materialTypes = materialsJson.toRequestBody(jsonType),
            address = address.toRequestBody(plain),
            city = city.toRequestBody(plain),
            phone = phone.toRequestBody(plain),
            preferredDate = preferredDate.toRequestBody(plain),
            timeWindow = timeWindow.toRequestBody(plain),
            notes = notes.toRequestBody(plain),
            status = "pending".toRequestBody(plain),
            photo = photoPart,
        )
    }

    private fun enqueuePickupSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<PickupSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "goscrap_pickup_sync",
            ExistingWorkPolicy.KEEP,
            req,
        )
    }

    private fun PickupRequestDto.toEntity(syncPending: Boolean): PickupEntity {
        val matList = runCatching {
            materialTypes?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        }.getOrElse { emptyList() }
        return PickupEntity(
            id = id,
            userId = user,
            materialsCsv = matList.joinToString(", "),
            address = address,
            city = city,
            phone = phone,
            preferredDate = preferredDate,
            timeWindow = timeWindow,
            notes = notes,
            photoUrl = PbHelpers.fileUrl(collectionId.ifBlank { "pickup_requests" }, id, photo),
            status = status,
            syncPending = syncPending,
            createdAt = created,
        )
    }
}
