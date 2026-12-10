package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*

class CatalogRepository(private val api: GoScrapApi) {
    suspend fun getMaterials(all: Boolean = false): Result<List<MaterialDto>> = runCatching {
        api.listMaterials(all = if (all) true else null)
    }

    suspend fun getSlots(): Result<List<PickupSlotDto>> = runCatching {
        api.listSlots()
    }

    suspend fun getServiceAreas(): Result<List<ServiceAreaDto>> = runCatching {
        api.listServiceAreas()
    }

    suspend fun estimate(items: List<EstimateItemRequestDto>, pincode: String?): Result<EstimateResponseDto> =
        runCatching { api.estimate(EstimateRequestDto(items = items, pincode = pincode)) }

    suspend fun upsertMaterial(req: UpsertMaterialRequestDto): Result<MaterialDto> = runCatching {
        api.upsertMaterial(req)
    }

    suspend fun listAddresses(): Result<List<AddressDto>> = runCatching {
        api.listAddresses()
    }

    suspend fun createAddress(req: CreateAddressRequestDto): Result<AddressDto> = runCatching {
        api.createAddress(req)
    }

    suspend fun setDefaultAddress(id: String): Result<AddressDto> = runCatching {
        api.setDefaultAddress(id)
    }

    suspend fun deleteAddress(id: String): Result<Unit> = runCatching {
        api.deleteAddress(id)
        Unit
    }
}
