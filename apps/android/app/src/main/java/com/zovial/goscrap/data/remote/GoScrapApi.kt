package com.zovial.goscrap.data.remote

import com.zovial.goscrap.data.remote.dto.*
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.*

interface GoScrapApi {

    @GET("health")
    suspend fun health(): HealthResponseDto

    @GET("health/app-version")
    suspend fun getAppVersion(): AppVersionResponseDto

    // --- Auth & Profile ---
    @GET("auth/config")
    suspend fun authConfig(): AuthConfigResponseDto

    @POST("auth/send-otp")
    suspend fun sendOtp(@Body body: SendOtpRequestDto): SendOtpResponseDto

    @POST("auth/resend-otp")
    suspend fun resendOtp(@Body body: SendOtpRequestDto): SendOtpResponseDto

    @POST("auth/verify-otp")
    suspend fun verifyOtp(@Body body: VerifyOtpRequestDto): OtpVerifyResponseDto

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequestDto): RegisterResponseDto

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequestDto): AuthResponseDto

    @POST("auth/admin/login")
    suspend fun adminLogin(@Body body: AdminLoginRequestDto): AuthResponseDto

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequestDto): MessageResponseDto

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequestDto): MessageResponseDto

    @Multipart
    @POST("agent-registration/documents")
    suspend fun uploadAgentDocument(
        @Part file: MultipartBody.Part,
        @Part("docType") docType: RequestBody,
    ): AgentDocUploadResponseDto

    @POST("agent-registration/request")
    suspend fun submitAgentRegistrationRequest(
        @Body body: CreateAgentRequestDto,
    ): AgentRegistrationRequestDto

    @GET("agent-registration/status")
    suspend fun getAgentRegistrationStatus(
        @Query("email") email: String,
    ): AgentRegistrationStatusDto

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): AuthResponseDto

    @POST("auth/logout")
    suspend fun logout(@Body body: LogoutRequestDto): OkResponseDto

    @POST("auth/logout-all")
    suspend fun logoutAll(): OkResponseDto

    @GET("auth/me")
    suspend fun me(): UserDto

    @PATCH("auth/me")
    suspend fun updateProfile(@Body body: UpdateProfileRequestDto): UserDto

    @Multipart
    @POST("auth/me/avatar")
    suspend fun uploadAvatar(@Part file: MultipartBody.Part): UserDto

    @PATCH("auth/me/fcm-token")
    suspend fun updateFcmToken(@Body body: UpdateFcmTokenRequestDto): OkResponseDto

    // --- Users, Discovery, Blocking & Reporting ---
    @GET("users/me")
    suspend fun usersMe(): UserDto

    @PATCH("users/me")
    suspend fun updateUserSettings(@Body body: UpdateProfileRequestDto): UserDto

    @GET("users/search")
    suspend fun searchCustomerByGoScrapId(@Query("goScrapId") goScrapId: String): PublicCustomerProfileDto

    @GET("users/{id}/public-profile")
    suspend fun getPublicProfile(@Path("id") id: String): PublicCustomerProfileDto

    @GET("users/blocked")
    suspend fun listBlockedUsers(): List<BlockedUserEntryDto>

    @POST("users/{id}/block")
    suspend fun blockUser(@Path("id") id: String): OkResponseDto

    @DELETE("users/{id}/block")
    suspend fun unblockUser(@Path("id") id: String): OkResponseDto

    @POST("users/{id}/report")
    suspend fun reportUser(@Path("id") id: String, @Body body: ReportUserRequestDto): OkResponseDto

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

    @POST("chat/conversations/direct")
    suspend fun createOrGetDirectConversation(@Body body: CreateDirectConversationRequestDto): ChatConversationDto

    @GET("chat/conversations/{id}")
    suspend fun getConversation(@Path("id") conversationId: String): ChatConversationDto

    @GET("chat/conversations/{id}/messages")
    suspend fun listMessages(
        @Path("id") conversationId: String,
        @Query("limit") limit: Int = 50,
        @Query("before") before: String? = null,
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
        @Part("replyToId") replyToId: RequestBody? = null,
    ): ChatMessageDto

    @POST("chat/conversations/{id}/delivered")
    suspend fun markConversationDelivered(@Path("id") conversationId: String): OkResponseDto

    @POST("chat/conversations/{id}/read")
    suspend fun markConversationRead(@Path("id") conversationId: String): OkResponseDto

    @GET("chat/unread-summary")
    suspend fun getUnreadSummary(): UnreadSummaryResponseDto

    @PATCH("chat/conversations/{id}/mute")
    suspend fun updateConversationMute(
        @Path("id") conversationId: String,
        @Body body: MuteConversationRequestDto,
    ): MuteConversationResponseDto

    @POST("chat/conversations/{id}/dismiss")
    suspend fun recordNotificationDismissed(@Path("id") conversationId: String): OkResponseDto

    @PATCH("chat/conversations/{id}/pin")
    suspend fun updateConversationPin(
        @Path("id") conversationId: String,
        @Body body: PinConversationRequestDto,
    ): OkResponseDto

    @PATCH("chat/conversations/{id}/archive")
    suspend fun updateConversationArchive(
        @Path("id") conversationId: String,
        @Body body: ArchiveConversationRequestDto,
    ): OkResponseDto

    @PATCH("chat/conversations/{id}/favourite")
    suspend fun updateConversationFavourite(
        @Path("id") conversationId: String,
        @Body body: FavouriteConversationRequestDto,
    ): OkResponseDto

    @PATCH("chat/conversations/{id}/preferences")
    suspend fun updateConversationPreferences(
        @Path("id") conversationId: String,
        @Body body: UpdateConversationPreferencesRequestDto,
    ): UpdateConversationPreferencesResponseDto

    @GET("chat/conversations/{id}/media")
    suspend fun getConversationMedia(
        @Path("id") conversationId: String,
        @Query("category") category: String,
        @Query("q") query: String? = null,
    ): ConversationMediaResponseDto

    @GET("chat/conversations/{id}/storage")
    suspend fun getConversationStorage(
        @Path("id") conversationId: String,
    ): ConversationStorageResponseDto

    @GET("chat/filters")
    suspend fun listCustomFilters(): List<CustomFilterDto>

    @POST("chat/filters")
    suspend fun createCustomFilter(
        @Body body: CreateCustomFilterRequestDto,
    ): CustomFilterDto

    @DELETE("chat/filters/{filterId}")
    suspend fun deleteCustomFilter(@Path("filterId") filterId: String): OkResponseDto

    @GET("chat/link-preview")
    suspend fun getLinkPreview(@Query("url") url: String): LinkPreviewDto

    @GET("chat/stickers/packs")
    suspend fun listStickerPacks(): StickerPacksResponseDto

    @GET("chat/calls/ice-config")
    suspend fun getCallIceConfig(): CallIceConfigResponseDto

    @GET("chat/conversations/{id}/messages/search")
    suspend fun searchConversationMessages(
        @Path("id") conversationId: String,
        @Query("q") query: String,
    ): List<ChatMessageDto>

    @GET("chat/messages/starred")
    suspend fun listStarredMessages(): List<ChatMessageDto>

    @PATCH("chat/messages/{messageId}")
    suspend fun editMessage(
        @Path("messageId") messageId: String,
        @Body body: EditMessageRequestDto,
    ): ChatMessageDto

    @DELETE("chat/messages/{messageId}")
    suspend fun deleteMessage(@Path("messageId") messageId: String): OkResponseDto

    @POST("chat/messages/{messageId}/reactions")
    suspend fun toggleReaction(
        @Path("messageId") messageId: String,
        @Body body: ToggleReactionRequestDto,
    ): ToggleReactionResponseDto

    @POST("chat/messages/{messageId}/star")
    suspend fun toggleStar(@Path("messageId") messageId: String): ToggleStarResponseDto

    @POST("chat/messages/{messageId}/forward")
    suspend fun forwardMessage(
        @Path("messageId") messageId: String,
        @Body body: ForwardMessageRequestDto,
    ): ChatMessageDto

    @POST("chat/device-tokens")
    suspend fun registerDeviceToken(@Body body: RegisterDeviceTokenRequestDto): OkResponseDto

    @DELETE("chat/device-tokens/current")
    suspend fun unregisterCurrentDeviceToken(@Query("deviceId") deviceId: String): OkResponseDto

    // --- Notifications ---
    @GET("notifications")
    suspend fun listNotifications(): List<NotificationDto>

    @POST("notifications/devices/register")
    suspend fun registerNotificationDevice(@Body body: RegisterDeviceTokenRequestDto): OkResponseDto

    @DELETE("notifications/devices/current")
    suspend fun unregisterNotificationDevice(@Query("deviceId") deviceId: String): OkResponseDto

    @PATCH("notifications/{id}/read")
    suspend fun markNotificationRead(@Path("id") id: String): OkResponseDto

    @PATCH("notifications/read-all")
    suspend fun markAllNotificationsRead(): OkResponseDto

    // --- Admin ---
    @GET("admin/dashboard")
    suspend fun adminDashboard(): AdminDashboardDto

    @GET("admin/users")
    suspend fun adminUsers(
        @Query("role") role: String? = null,
        @Query("q") q: String? = null,
    ): List<UserDto>

    @GET("admin/agents/summary")
    suspend fun adminAgentsSummary(): List<AgentSummaryDto>

    @POST("admin/users")
    suspend fun adminCreateUser(@Body body: CreateStaffUserRequestDto): UserDto

    @PATCH("admin/users/{id}/status")
    suspend fun adminUpdateUserStatus(@Path("id") id: String, @Body body: UpdateUserStatusRequestDto): UserDto

    @GET("admin/audit-logs")
    suspend fun adminAuditLogs(@Query("limit") limit: Int = 50): List<AuditLogDto>

    @GET("admin/agent-requests")
    suspend fun adminAgentRequests(
        @Query("status") status: String? = null,
    ): List<AgentRegistrationRequestDto>

    @GET("admin/agent-requests/{id}")
    suspend fun adminAgentRequestDetail(@Path("id") id: String): AgentRegistrationRequestDto

    @GET("admin/agent-requests/{id}/documents")
    suspend fun adminAgentRequestDocuments(@Path("id") id: String): AgentSignedDocsResponseDto

    @POST("admin/agent-requests/{id}/approve")
    suspend fun adminApproveAgentRequest(@Path("id") id: String): ApproveAgentResponseDto

    @POST("admin/agent-requests/{id}/reject")
    suspend fun adminRejectAgentRequest(
        @Path("id") id: String,
        @Body body: RejectAgentRequestDto,
    ): AgentRegistrationRequestDto

    @POST("admin/agent-requests/{id}/request-correction")
    suspend fun adminRequestAgentCorrection(
        @Path("id") id: String,
        @Body body: RequestAgentCorrectionDto,
    ): AgentRegistrationRequestDto

    @GET("admin/notifications")
    suspend fun adminNotifications(): List<NotificationDto>
}
