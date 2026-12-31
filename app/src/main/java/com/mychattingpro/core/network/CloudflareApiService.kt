package com.mychattingpro.core.network

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface CloudflareApiService {

    @POST("v1/auth/check-phone")
    suspend fun checkPhoneAvailable(@Body body: CheckPhoneRequestDto): CheckPhoneResponseDto

    @POST("v1/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): AuthResponseDto

    @POST("v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): AuthResponseDto

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequestDto): RefreshResponseDto

    @POST("v1/auth/logout")
    suspend fun logout()

    @POST("v1/auth/logout-all")
    suspend fun logoutAllDevices(@Body body: LogoutAllRequestDto): LogoutAllResponseDto

    @POST("v1/auth/pin/change")
    suspend fun changeLoginPin(@Body body: ChangeLoginPinRequestDto): ChangeLoginPinResponseDto

    @POST("v1/auth/recovery-code/generate")
    suspend fun generateRecoveryCode(@Body body: GenerateRecoveryCodeRequestDto): GenerateRecoveryCodeResponseDto

    @POST("v1/auth/pin/reset")
    suspend fun resetLoginPinWithRecoveryCode(@Body body: ResetLoginPinRequestDto): AuthResponseDto

    @POST("v1/auth/pin/reset/request-otp")
    suspend fun requestPinResetOtp(@Body body: RequestPinResetOtpDto): RequestPinResetOtpResponseDto

    @POST("v1/auth/pin/reset/verify-otp")
    suspend fun verifyPinResetOtp(@Body body: VerifyPinResetOtpDto): VerifyPinResetOtpResponseDto

    @POST("v1/auth/pin/reset/confirm")
    suspend fun confirmPinResetWithOtp(@Body body: ConfirmPinResetOtpDto): AuthResponseDto

    @GET("v1/profiles/me")
    suspend fun getMyProfile(): ProfileDto

    @PATCH("v1/profiles/me")
    suspend fun updateMyProfile(@Body body: UpdateProfileRequestDto): ProfileDto

    @POST("v1/profiles/account/delete")
    suspend fun deleteAccount(@Body body: DeleteAccountRequestDto): DeleteAccountResponseDto

    @GET("v1/users/search")
    suspend fun searchUsers(
        @Query("phone") phone: String,
        @Query("name") name: String? = null
    ): UserSearchResponseDto

    @GET("v1/conversations")
    suspend fun listConversations(): ConversationsListResponseDto

    @POST("v1/conversations/direct")
    suspend fun createOrGetDirectConversation(@Body body: DirectConversationRequestDto): SingleConversationResponseDto

    @PATCH("v1/conversations/{conversationId}/preferences")
    suspend fun updateConversationPreferences(
        @Path("conversationId") conversationId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    )

    @POST("v1/conversations/{conversationId}/clear")
    suspend fun clearConversation(@Path("conversationId") conversationId: String): ClearConversationResponseDto

    @DELETE("v1/conversations/{conversationId}")
    suspend fun deleteConversation(@Path("conversationId") conversationId: String): DeleteConversationResponseDto

    @POST("v1/conversations/{conversationId}/move-to-private")
    suspend fun moveConversationToPrivate(@Path("conversationId") conversationId: String)

    @GET("v1/conversations/{conversationId}/peer-profile")
    suspend fun getConversationPeerProfile(@Path("conversationId") conversationId: String): PeerProfileResponseDto

    @GET("v1/messages/{conversationId}")
    suspend fun listMessages(
        @Path("conversationId") conversationId: String,
        @Query("beforeTs") beforeTs: Long? = null,
        @Query("beforeId") beforeId: String? = null,
        @Query("limit") limit: Int = 40
    ): MessagesPageResponseDto

    @POST("v1/messages")
    suspend fun sendMessage(@Body body: SendMessageRequestDto): SendMessageResponseDto

    @POST("v1/messages/receipts")
    suspend fun markReceipts(@Body body: ReceiptsRequestDto)

    @DELETE("v1/messages/{messageId}")
    suspend fun deleteMessage(@Path("messageId") messageId: String)

    @POST("v1/messages/{messageId}/delete-for-me")
    suspend fun deleteMessageForMe(@Path("messageId") messageId: String)

    @Multipart
    @POST("v1/media/upload")
    suspend fun uploadMedia(
        @Part file: MultipartBody.Part,
        @Part("category") category: RequestBody,
        @Part("conversationId") conversationId: RequestBody?,
        @Part("durationMs") durationMs: RequestBody? = null,
        @Part("width") width: RequestBody? = null,
        @Part("height") height: RequestBody? = null
    ): MediaUploadResponseDto

    @POST("v1/media/direct-upload/init")
    suspend fun initDirectMediaUpload(@Body body: DirectUploadInitRequestDto): DirectUploadInitResponseDto

    @POST("v1/media/direct-upload/complete")
    suspend fun completeDirectMediaUpload(@Body body: DirectUploadCompleteRequestDto): MediaUploadResponseDto

    @GET("v1/media/{mediaId}/signed-url")
    suspend fun getSignedMediaUrl(@Path("mediaId") mediaId: String): SignedMediaUrlResponseDto

    @GET("v1/calls/ice-servers")
    suspend fun getIceServers(): IceServersResponseDto

    @POST("v1/calls")
    suspend fun initiateCall(@Body body: CreateCallRequestDto): CreateCallResponseDto

    @GET("v1/calls/{callId}")
    suspend fun getCallStatus(@Path("callId") callId: String): CallStatusResponseDto

    @POST("v1/calls/{callId}/state")
    suspend fun updateCallState(
        @Path("callId") callId: String,
        @Body body: UpdateCallStateRequestDto
    )

    @POST("v1/calls/{callId}/signal")
    suspend fun sendCallSignal(
        @Path("callId") callId: String,
        @Body body: RequestBody
    )

    @GET("v1/calls/{callId}/signals")
    suspend fun getCallSignals(
        @Path("callId") callId: String,
        @Query("afterMs") afterMs: Long = 0L
    ): okhttp3.ResponseBody

    @GET("v1/calls/history")
    suspend fun getCallHistory(
        @Query("filter") filter: String? = null,
        @Query("limit") limit: Int = 60
    ): CallHistoryResponseDto

    @DELETE("v1/calls/history/{callId}")
    suspend fun deleteCallHistoryItem(@Path("callId") callId: String)

    @POST("v1/calls/history/delete-batch")
    suspend fun deleteCallHistoryBatch(@Body body: DeleteCallHistoryBatchRequestDto)

    @DELETE("v1/calls/history")
    suspend fun clearAllCallHistory()

    @POST("v1/notifications/endpoints")
    suspend fun registerNotificationEndpoint(@Body body: NotificationEndpointRequestDto)

    @DELETE("v1/notifications/endpoints")
    suspend fun unregisterNotificationEndpoint()

    @GET("v1/privacy/blocked")
    suspend fun getBlockedUsers(): BlockedUsersResponseDto

    @POST("v1/privacy/block")
    suspend fun blockUser(@Body body: BlockUserRequestDto)

    @DELETE("v1/privacy/block/{targetUserId}")
    suspend fun unblockUser(@Path("targetUserId") targetUserId: String)

    @POST("v1/privacy/wipe-all-data")
    suspend fun wipeAllUserMediaAndChats(): WipeAllDataResponseDto

    @POST("v1/reports")
    suspend fun submitReport(@Body body: ReportRequestDto)

    @GET("v1/auth/sessions")
    suspend fun listActiveSessions(): ActiveSessionsResponseDto

    @GET("v1/auth/security-alerts")
    suspend fun listSecurityAlerts(): SecurityAlertsResponseDto

    @DELETE("v1/auth/sessions/{sessionId}")
    suspend fun revokeSession(@Path("sessionId") sessionId: String)

    @GET("v1/owner/activity")
    suspend fun getOwnerActivity(
        @Header("X-Owner-Key") ownerKey: String,
        @Query("q") query: String? = null,
        @Query("status") status: String = "all",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20
    ): OwnerActivityResponseDto

    @GET("v1/owner/reports")
    suspend fun getOwnerReports(
        @Header("X-Owner-Key") ownerKey: String,
        @Query("status") status: String = "open",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 25
    ): OwnerReportsResponseDto

    @POST("v1/owner/reports/{reportId}/status")
    suspend fun updateOwnerReportStatus(
        @Header("X-Owner-Key") ownerKey: String,
        @Path("reportId") reportId: String,
        @Body body: UpdateReportStatusRequestDto
    ): OwnerActionResponseDto

    @POST("v1/owner/users/{userId}/warn")
    suspend fun warnOwnerUser(
        @Header("X-Owner-Key") ownerKey: String,
        @Path("userId") userId: String,
        @Body body: WarnUserRequestDto
    ): OwnerActionResponseDto

    @POST("v1/owner/users/{userId}/suspend")
    suspend fun suspendOwnerUser(
        @Header("X-Owner-Key") ownerKey: String,
        @Path("userId") userId: String,
        @Body body: SuspendUserRequestDto
    ): OwnerActionResponseDto

    @POST("v1/owner/users/{userId}/unsuspend")
    suspend fun unsuspendOwnerUser(
        @Header("X-Owner-Key") ownerKey: String,
        @Path("userId") userId: String
    ): OwnerActionResponseDto

    @GET("v1/owner/banned-phones")
    suspend fun getOwnerBannedPhones(
        @Header("X-Owner-Key") ownerKey: String,
        @Query("q") query: String? = null,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 25
    ): OwnerBannedPhonesResponseDto

    @POST("v1/owner/banned-phones/unban")
    suspend fun unbanOwnerPhone(
        @Header("X-Owner-Key") ownerKey: String,
        @Body body: UnbanPhoneRequestDto
    ): OwnerActionResponseDto

    @GET("v1/system/status")
    suspend fun getSystemStatus(): SystemStatusResponseDto

    @GET("v1/owner/server-status")
    suspend fun getOwnerServerStatus(
        @Header("X-Owner-Key") ownerKey: String
    ): SystemStatusResponseDto

    @POST("v1/owner/server-status")
    suspend fun setOwnerServerStatus(
        @Header("X-Owner-Key") ownerKey: String,
        @Body body: SetServerStatusRequestDto
    ): ServerStatusResultDto


    @GET("v1/private-chat/pin/status")
    suspend fun getPrivatePinStatus(): PrivatePinStatusResponseDto

    @POST("v1/private-chat/pin/setup")
    suspend fun setupPrivatePin(@Body body: PrivatePinSetupRequestDto): PrivatePinUnlockResponseDto

    @POST("v1/private-chat/pin/unlock")
    suspend fun unlockPrivateChat(@Body body: PrivatePinUnlockRequestDto): PrivatePinUnlockResponseDto

    @POST("v1/private-chat/pin/change")
    suspend fun changePrivatePin(@Body body: PrivatePinChangeRequestDto): PrivatePinUnlockResponseDto

    @POST("v1/private-chat/pin/reset")
    suspend fun resetPrivatePin(@Body body: PrivatePinResetRequestDto): PrivatePinUnlockResponseDto

    @GET("v1/private-chat/conversations")
    suspend fun listPrivateConversations(): ConversationsListResponseDto

    @POST("v1/private-chat/conversations/direct")
    suspend fun createOrGetPrivateDirectConversation(@Body body: DirectConversationRequestDto): SingleConversationResponseDto

    @PATCH("v1/private-chat/conversations/{conversationId}/preferences")
    suspend fun updatePrivateConversationPreferences(
        @Path("conversationId") conversationId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    )

    @POST("v1/private-chat/conversations/{conversationId}/clear")
    suspend fun clearPrivateConversation(@Path("conversationId") conversationId: String): ClearConversationResponseDto

    @DELETE("v1/private-chat/conversations/{conversationId}")
    suspend fun deletePrivateConversation(@Path("conversationId") conversationId: String): DeleteConversationResponseDto

    @POST("v1/private-chat/conversations/{conversationId}/move-to-regular")
    suspend fun movePrivateConversationToRegular(@Path("conversationId") conversationId: String)

    @GET("v1/private-chat/conversations/{conversationId}/peer-profile")
    suspend fun getPrivateConversationPeerProfile(@Path("conversationId") conversationId: String): PeerProfileResponseDto

    @GET("v1/private-chat/users/search")
    suspend fun searchUsersForPrivateChat(
        @Query("phone") phone: String,
        @Query("name") name: String? = null
    ): UserSearchResponseDto

    @GET("v1/private-chat/messages/{conversationId}")
    suspend fun listPrivateMessages(
        @Path("conversationId") conversationId: String,
        @Query("beforeTs") beforeTs: Long? = null,
        @Query("beforeId") beforeId: String? = null,
        @Query("limit") limit: Int = 40
    ): MessagesPageResponseDto

    @POST("v1/private-chat/messages")
    suspend fun sendPrivateMessage(@Body body: SendMessageRequestDto): SendMessageResponseDto

    @POST("v1/private-chat/messages/receipts")
    suspend fun markPrivateReceipts(@Body body: ReceiptsRequestDto)

    @DELETE("v1/private-chat/messages/{messageId}")
    suspend fun deletePrivateMessage(@Path("messageId") messageId: String)

    @POST("v1/private-chat/messages/{messageId}/delete-for-me")
    suspend fun deletePrivateMessageForMe(@Path("messageId") messageId: String)

    // --- GTSACM AI ---
    @POST("v1/ai/chat")
    suspend fun chatWithGtsacmAi(@Body body: AiChatRequestDto): AiChatResponseDto

    @POST("v1/ai/video/start")
    suspend fun startGtsacmAiVideo(@Body body: AiVideoStartRequestDto): AiVideoStartResponseDto

    @GET("v1/ai/video/status")
    suspend fun getGtsacmAiVideoStatus(@Query("operation") operation: String): AiVideoStatusResponseDto

    @retrofit2.http.Streaming
    @GET("v1/ai/video/download")
    suspend fun downloadGtsacmAiVideo(@Query("operation") operation: String): okhttp3.ResponseBody

    @retrofit2.http.Streaming
    @POST("v1/ai/tts")
    suspend fun synthesizeGtsacmAiSpeech(@Body body: AiTtsRequestDto): okhttp3.ResponseBody

    // --- Official Tawhid Sheikh Warning Chat ---
    @GET("v1/warnings")
    suspend fun getOfficialWarnings(): OfficialWarningsResponseDto

    @POST("v1/warnings/read")
    suspend fun markOfficialWarningsRead()

    @POST("v1/warnings/{warningId}/reply")
    suspend fun replyOfficialWarning(
        @Path("warningId") warningId: String,
        @Body body: ReplyOfficialWarningRequestDto
    ): ReplyOfficialWarningResponseDto

    @GET("v1/owner/warnings")
    suspend fun getOwnerWarnings(
        @Header("X-Owner-Key") ownerKey: String
    ): OwnerWarningsResponseDto

    @retrofit2.http.DELETE("v1/owner/warnings/{warningId}")
    suspend fun deleteOwnerWarning(
        @Header("X-Owner-Key") ownerKey: String,
        @Path("warningId") warningId: String
    )
}

