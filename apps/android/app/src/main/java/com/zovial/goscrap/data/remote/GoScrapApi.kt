package com.zovial.goscrap.data.remote

import com.zovial.goscrap.data.remote.dto.*
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.*

interface GoScrapApi {

    @GET("health")
    suspend fun health(): HealthResponseDto

    // --- Auth & Profile ---
    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequestDto): AuthResponseDto

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): AuthResponseDto

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): AuthResponseDto

    @POST("auth/logout")
    suspend fun logout(@Body body: LogoutRequestDto): OkResponseDto

    @GET("auth/me")
    suspend fun me(): UserDto

    @PATCH("auth/me")
    suspend fun updateProfile(@Body body: UpdateProfileRequestDto): UserDto

    @Multipart
    @POST("auth/me/avatar")
    suspend fun uploadAvatar(@Part file: MultipartBody.Part): UserDto

    @PATCH("auth/me/fcm-token")
    suspend fun updateFcmToken(@Body body: UpdateFcmTokenRequestDto): OkResponseDto

    // --- Addresses ---
    @GET("addresses")
    suspend fun listAddresses(): List<AddressDto>

    @POST("addresses")
    suspend fun createAddress(@Body body: CreateAddressRequestDto): AddressDto

    @PATCH("addresses/{id}/default")
    suspend fun setDefaultAddress(@Path("id") id: String): AddressDto

    @DELETE("addresses/{id}")
    suspend fun deleteAddress(@Path("id") id: String): OkResponseDto

    // --- Catalog ---
    @GET("catalog/materials")
    suspend fun listMaterials(@Query("all") all: Boolean? = null): List<MaterialDto>

    @GET("catalog/slots")
    suspend fun listSlots(): List<PickupSlotDto>

    @GET("catalog/service-areas")
    suspend fun listServiceAreas(): List<ServiceAreaDto>

    @POST("catalog/estimate")
    suspend fun estimate(@Body body: EstimateRequestDto): EstimateResponseDto

    @POST("catalog/materials")
    suspend fun upsertMaterial(@Body body: UpsertMaterialRequestDto): MaterialDto

    // --- Pickups ---
    @POST("pickups")
    suspend fun createPickup(@Body body: CreatePickupRequestDto): PickupDto

    @GET("pickups/my")
    suspend fun listMyPickups(): List<PickupDto>

    @GET("pickups/assigned")
    suspend fun listAssignedPickups(@Query("status") status: String? = null): List<PickupDto>

    @GET("pickups")
    suspend fun listAllPickups(@Query("status") status: String? = null): List<PickupDto>

    @GET("pickups/{id}")
    suspend fun getPickupDetail(@Path("id") id: String): PickupDto

    @PATCH("pickups/{id}/cancel")
    suspend fun cancelPickup(@Path("id") id: String, @Body body: CancelPickupRequestDto): PickupDto

    @PATCH("pickups/{id}/assign")
    suspend fun assignPickup(@Path("id") id: String, @Body body: AssignPickupRequestDto): PickupDto

    @PATCH("pickups/{id}/accept")
    suspend fun acceptPickup(@Path("id") id: String): PickupDto

    @PATCH("pickups/{id}/start")
    suspend fun startPickup(@Path("id") id: String): PickupDto

    @PATCH("pickups/{id}/verify")
    suspend fun verifyPickup(@Path("id") id: String, @Body body: VerifyPickupRequestDto): PickupDto

    @PATCH("pickups/{id}/complete")
    suspend fun completePickup(@Path("id") id: String): PickupDto

    @Multipart
    @POST("pickups/{id}/images")
    suspend fun uploadPickupImage(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
        @Query("category") category: String? = null,
        @Query("caption") caption: String? = null,
    ): PickupImageDto

    @POST("pickups/{id}/review")
    suspend fun submitReview(@Path("id") id: String, @Body body: CreateReviewRequestDto): ReviewDto

    // --- Complaints ---
    @POST("complaints")
    suspend fun createComplaint(@Body body: CreateComplaintRequestDto): ComplaintDto

    @GET("complaints/my")
    suspend fun listMyComplaints(): List<ComplaintDto>

    @GET("complaints")
    suspend fun listAllComplaints(): List<ComplaintDto>

    @PATCH("complaints/{id}/resolve")
    suspend fun resolveComplaint(@Path("id") id: String, @Body body: ResolveComplaintRequestDto): ComplaintDto

    // --- Chat ---
    @GET("chat/conversations")
    suspend fun listConversations(): List<ChatConversationDto>

    @POST("chat/conversations")
    suspend fun createOrGetConversation(@Body body: CreateConversationRequestDto): ChatConversationDto

    @GET("chat/conversations/{id}/messages")
    suspend fun listMessages(
        @Path("id") conversationId: String,
        @Query("limit") limit: Int = 50,
    ): List<ChatMessageDto>

    @POST("chat/conversations/{id}/messages")
    suspend fun sendTextMessage(
        @Path("id") conversationId: String,
        @Body body: SendMessageRequestDto,
    ): ChatMessageDto

    @Multipart
    @POST("chat/conversations/{id}/messages")
    suspend fun sendAttachmentMessage(
        @Path("id") conversationId: String,
        @Part("body") body: RequestBody,
        @Part("clientMsgId") clientMsgId: RequestBody,
        @Part file: MultipartBody.Part,
    ): ChatMessageDto

    @POST("chat/conversations/{id}/read")
    suspend fun markConversationRead(@Path("id") conversationId: String): OkResponseDto

    // --- Notifications ---
    @GET("notifications")
    suspend fun listNotifications(): List<NotificationDto>

    @PATCH("notifications/{id}/read")
    suspend fun markNotificationRead(@Path("id") id: String): OkResponseDto

    @PATCH("notifications/read-all")
    suspend fun markAllNotificationsRead(): OkResponseDto

    // --- Admin ---
    @GET("admin/dashboard")
    suspend fun adminDashboard(): AdminDashboardDto

    @GET("admin/users")
    suspend fun adminUsers(@Query("role") role: String? = null): List<UserDto>

    @POST("admin/users")
    suspend fun adminCreateUser(@Body body: CreateStaffUserRequestDto): UserDto

    @PATCH("admin/users/{id}/status")
    suspend fun adminUpdateUserStatus(@Path("id") id: String, @Body body: UpdateUserStatusRequestDto): UserDto

    @GET("admin/audit-logs")
    suspend fun adminAuditLogs(@Query("limit") limit: Int = 50): List<AuditLogDto>
}
