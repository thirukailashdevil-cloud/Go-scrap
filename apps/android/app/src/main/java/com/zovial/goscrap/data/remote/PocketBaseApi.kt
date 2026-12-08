package com.zovial.goscrap.data.remote

import com.zovial.goscrap.data.remote.dto.*
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface PocketBaseApi {

    @GET("api/health")
    suspend fun health(): PocketBaseHealthDto

    // --- Auth & Users ---
    @POST("api/collections/users/auth-with-password")
    suspend fun login(@Body body: AuthLoginRequest): AuthResponseDto

    @POST("api/collections/users/auth-refresh")
    suspend fun refreshAuth(): AuthResponseDto

    @POST("api/collections/users/records")
    suspend fun register(@Body body: AuthRegisterRequest): UserDto

    @POST("api/collections/users/request-password-reset")
    suspend fun requestPasswordReset(@Body body: PasswordResetRequest): Response<Unit>

    @GET("api/collections/users/records")
    suspend fun listUsers(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 30,
        @Query("filter") filter: String? = null,
        @Query("sort") sort: String = "name",
    ): PbListResponse<UserDto>

    @GET("api/collections/users/records/{id}")
    suspend fun getUser(@Path("id") id: String): UserDto

    @PATCH("api/collections/users/records/{id}")
    suspend fun updateUserProfile(
        @Path("id") id: String,
        @Body body: UserProfilePatchRequest,
    ): UserDto

    @Multipart
    @PATCH("api/collections/users/records/{id}")
    suspend fun updateUserAvatar(
        @Path("id") id: String,
        @Part avatar: MultipartBody.Part,
    ): UserDto

    // --- Pickup Requests ---
    @GET("api/collections/pickup_requests/records")
    suspend fun listPickups(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 30,
        @Query("sort") sort: String = "-created",
        @Query("filter") filter: String? = null,
    ): PbListResponse<PickupRequestDto>

    @POST("api/collections/pickup_requests/records")
    suspend fun createPickup(@Body body: PickupRequestCreateDto): PickupRequestDto

    @Multipart
    @POST("api/collections/pickup_requests/records")
    suspend fun createPickupWithPhoto(
        @Part("user") user: RequestBody,
        @Part("material_types") materialTypes: RequestBody,
        @Part("address") address: RequestBody,
        @Part("city") city: RequestBody,
        @Part("phone") phone: RequestBody,
        @Part("preferred_date") preferredDate: RequestBody,
        @Part("time_window") timeWindow: RequestBody,
        @Part("notes") notes: RequestBody,
        @Part("status") status: RequestBody,
        @Part photo: MultipartBody.Part,
    ): PickupRequestDto

    @PATCH("api/collections/pickup_requests/records/{id}")
    suspend fun updatePickup(
        @Path("id") id: String,
        @Body body: PickupRequestPatchDto,
    ): PickupRequestDto

    // --- Conversations ---
    @GET("api/collections/conversations/records")
    suspend fun listConversations(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 40,
        @Query("sort") sort: String = "-last_message_at,-updated",
        @Query("expand") expand: String = "participant_a,participant_b",
        @Query("filter") filter: String? = null,
    ): PbListResponse<ConversationDto>

    @POST("api/collections/conversations/records")
    suspend fun createConversation(
        @Body body: ConversationCreateDto,
        @Query("expand") expand: String = "participant_a,participant_b",
    ): ConversationDto

    @PATCH("api/collections/conversations/records/{id}")
    suspend fun patchConversation(
        @Path("id") id: String,
        @Body body: ConversationTypingPatchDto,
    ): ConversationDto

    // --- Messages ---
    @GET("api/collections/messages/records")
    suspend fun listMessages(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 30,
        @Query("sort") sort: String = "-created",
        @Query("filter") filter: String,
    ): PbListResponse<MessageDto>

    @POST("api/collections/messages/records")
    suspend fun createMessage(@Body body: MessageCreateDto): MessageDto

    @Multipart
    @POST("api/collections/messages/records")
    suspend fun createMessageWithAttachment(
        @Part("conversation") conversation: RequestBody,
        @Part("sender") sender: RequestBody,
        @Part("client_msg_id") clientMsgId: RequestBody,
        @Part("body") body: RequestBody,
        @Part("status") status: RequestBody,
        @Part("reply_to") replyTo: RequestBody?,
        @Part attachment: MultipartBody.Part,
    ): MessageDto

    @PATCH("api/collections/messages/records/{id}")
    suspend fun patchMessageStatus(
        @Path("id") id: String,
        @Body body: MessageStatusPatchDto,
    ): MessageDto

    // --- Blocks & Reports ---
    @GET("api/collections/user_blocks/records")
    suspend fun listBlocks(
        @Query("perPage") perPage: Int = 100,
    ): PbListResponse<UserBlockDto>

    @POST("api/collections/user_blocks/records")
    suspend fun blockUser(@Body body: UserBlockCreateDto): UserBlockDto

    @DELETE("api/collections/user_blocks/records/{id}")
    suspend fun unblockUser(@Path("id") id: String): Response<Unit>

    @POST("api/collections/user_reports/records")
    suspend fun reportUser(@Body body: UserReportCreateDto): Response<Unit>

    // --- Notifications ---
    @GET("api/collections/notifications/records")
    suspend fun listNotifications(
        @Query("page") page: Int = 1,
        @Query("perPage") perPage: Int = 50,
        @Query("sort") sort: String = "-created",
    ): PbListResponse<NotificationDto>

    @PATCH("api/collections/notifications/records/{id}")
    suspend fun markNotificationRead(
        @Path("id") id: String,
        @Body body: NotificationReadPatchDto = NotificationReadPatchDto(true),
    ): NotificationDto

    // --- Support Tickets ---
    @GET("api/collections/support_tickets/records")
    suspend fun listSupportTickets(
        @Query("sort") sort: String = "-created",
    ): PbListResponse<SupportTicketDto>

    @POST("api/collections/support_tickets/records")
    suspend fun createSupportTicket(@Body body: SupportTicketCreateDto): SupportTicketDto

    // --- Realtime SSE Subscription ---
    @POST("api/realtime")
    suspend fun registerRealtime(@Body body: RealtimeSubscribeRequest): Response<Unit>
}
