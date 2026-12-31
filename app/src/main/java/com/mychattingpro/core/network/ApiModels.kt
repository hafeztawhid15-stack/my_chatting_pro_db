package com.mychattingpro.core.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RegisterRequestDto(
    val phone: String,
    val countryIso2: String,
    val callingCode: String,
    val pin: String,
    val confirmPin: String,
    val displayName: String,
    val deviceName: String,
    val appVersion: String,
    val email: String? = null
)

@JsonClass(generateAdapter = true)
data class CheckPhoneRequestDto(
    val phone: String
)

@JsonClass(generateAdapter = true)
data class CheckPhoneResponseDto(
    val available: Boolean,
    val phoneE164: String? = null
)

@JsonClass(generateAdapter = true)
data class LoginRequestDto(
    val phone: String,
    val pin: String,
    val deviceName: String,
    val appVersion: String
)

@JsonClass(generateAdapter = true)
data class RefreshRequestDto(
    val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class AuthUserDto(
    val id: String,
    val phoneE164: String,
    val displayName: String,
    val about: String,
    val avatarMediaId: String?,
    val phoneVerified: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AuthResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Int,
    val user: AuthUserDto
)

@JsonClass(generateAdapter = true)
data class RefreshResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Int
)

@JsonClass(generateAdapter = true)
data class ProfileDto(
    val id: String,
    val phoneE164: String,
    val displayName: String,
    val about: String,
    val avatarMediaId: String?,
    val isOnline: Boolean = false,
    val lastSeenMs: Long? = null,
    val email: String? = null
)

@JsonClass(generateAdapter = true)
data class UpdateProfileRequestDto(
    val displayName: String?,
    val about: String?,
    val avatarMediaId: String? = null,
    val email: String? = null
)

@JsonClass(generateAdapter = true)
data class DeleteAccountRequestDto(
    val pin: String,
    val confirmText: String = "DELETE"
)

@JsonClass(generateAdapter = true)
data class DeleteAccountResponseDto(
    val deleted: Boolean,
    val deletedAtMs: Long,
    val removedMediaObjects: Int,
    val retentionNotice: String
)

@JsonClass(generateAdapter = true)
data class ChangeLoginPinRequestDto(
    val currentPin: String,
    val newPin: String,
    val confirmNewPin: String
)

@JsonClass(generateAdapter = true)
data class ChangeLoginPinResponseDto(
    val updatedAtMs: Long,
    val revokedOtherSessions: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GenerateRecoveryCodeRequestDto(
    val currentPin: String
)

@JsonClass(generateAdapter = true)
data class GenerateRecoveryCodeResponseDto(
    val recoveryCode: String,
    val generatedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class ResetLoginPinRequestDto(
    val phone: String,
    val recoveryCode: String,
    val newPin: String,
    val confirmNewPin: String,
    val deviceName: String,
    val appVersion: String
)

@JsonClass(generateAdapter = true)
data class RequestPinResetOtpDto(
    val phone: String
)

@JsonClass(generateAdapter = true)
data class RequestPinResetOtpResponseDto(
    val ok: Boolean = true,
    val maskedEmail: String,
    val expiresInSeconds: Int = 60,
    val expiresAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class VerifyPinResetOtpDto(
    val phone: String,
    val otp: String
)

@JsonClass(generateAdapter = true)
data class VerifyPinResetOtpResponseDto(
    val verified: Boolean = true,
    val resetToken: String,
    val expiresInSeconds: Int = 300
)

@JsonClass(generateAdapter = true)
data class ConfirmPinResetOtpDto(
    val resetToken: String,
    val newPin: String,
    val confirmNewPin: String,
    val deviceName: String,
    val appVersion: String
)

@JsonClass(generateAdapter = true)
data class LogoutAllRequestDto(
    val keepCurrent: Boolean = false
)

@JsonClass(generateAdapter = true)
data class LogoutAllResponseDto(
    val revokedAll: Boolean = true
)

@JsonClass(generateAdapter = true)
data class PublicUserDto(
    val id: String,
    val displayName: String,
    val about: String,
    val avatarMediaId: String?,
    val isOnline: Boolean,
    val lastSeenMs: Long?
)

@JsonClass(generateAdapter = true)
data class UserSearchResponseDto(
    val found: Boolean,
    val user: PublicUserDto?,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class ConversationDto(
    val id: String,
    val type: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerAvatarMediaId: String?,
    val peerAbout: String,
    val peerIsOnline: Boolean,
    val peerLastSeenMs: Long?,
    val isBlockedByMe: Boolean,
    val hasBlockedMe: Boolean,
    val lastMessageId: String?,
    val lastMessagePreview: String?,
    val lastMessageType: String?,
    val lastMessageSenderId: String?,
    val lastMessageAtMs: Long?,
    val unreadCount: Int,
    val updatedAtMs: Long,
    val isPrivate: Boolean = false,
    val isPinned: Boolean = false,
    val pinnedAtMs: Long? = null,
    val isArchived: Boolean = false,
    val archivedAtMs: Long? = null,
    val mutedUntilMs: Long? = null,
    val customSoundUri: String? = null,
    val customSoundLabel: String? = null,
    val markedUnread: Boolean = false
)

@JsonClass(generateAdapter = true)
data class UpdateConversationPreferencesRequestDto(
    val isPinned: Boolean? = null,
    val isArchived: Boolean? = null,
    val mutedUntilMs: Long? = null,
    val customSoundUri: String? = null,
    val customSoundLabel: String? = null,
    val markedUnread: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class ClearConversationResponseDto(
    val clearedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class DeleteConversationResponseDto(
    val deletedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class PeerProfileResponseDto(
    val user: PublicUserDto,
    val isBlockedByMe: Boolean,
    val hasBlockedMe: Boolean
)

@JsonClass(generateAdapter = true)
data class ConversationsListResponseDto(
    val conversations: List<ConversationDto>
)

@JsonClass(generateAdapter = true)
data class DirectConversationRequestDto(
    val targetUserId: String
)

@JsonClass(generateAdapter = true)
data class SingleConversationResponseDto(
    val conversation: ConversationDto
)

@JsonClass(generateAdapter = true)
data class MediaObjectDto(
    val id: String,
    val category: String,
    val originalFilename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class MessageDto(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val clientMessageId: String,
    val messageType: String,
    val bodyText: String?,
    val media: MediaObjectDto?,
    val replyToMessageId: String? = null,
    val deletedForAllAtMs: Long? = null,
    val createdAtMs: Long,
    val deliveredAtMs: Long? = null,
    val readAtMs: Long? = null,
    val isPrivate: Boolean = false
)

@JsonClass(generateAdapter = true)
data class MessagesPageResponseDto(
    val messages: List<MessageDto>,
    val hasMore: Boolean,
    val nextCursorTs: Long?,
    val nextCursorId: String?
)

@JsonClass(generateAdapter = true)
data class SendMessageRequestDto(
    val conversationId: String,
    val clientMessageId: String,
    val messageType: String,
    val bodyText: String? = null,
    val mediaId: String? = null,
    val replyToMessageId: String? = null
)

@JsonClass(generateAdapter = true)
data class SendMessageResponseDto(
    val message: MessageDto
)

@JsonClass(generateAdapter = true)
data class ReceiptsRequestDto(
    val conversationId: String,
    val messageIds: List<String>,
    val type: String
)

@JsonClass(generateAdapter = true)
data class MediaUploadResponseDto(
    val media: MediaObjectDto
)

@JsonClass(generateAdapter = true)
data class DirectUploadInitRequestDto(
    val category: String,
    val conversationId: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class DirectUploadInitResponseDto(
    val supported: Boolean,
    val mediaId: String? = null,
    val uploadUrl: String? = null,
    val authorizationToken: String? = null,
    val encodedFileName: String? = null,
    val mimeType: String? = null,
    val originalFilename: String? = null,
    val maxBytes: Long? = null
)

@JsonClass(generateAdapter = true)
data class DirectUploadCompleteRequestDto(
    val mediaId: String
)

@JsonClass(generateAdapter = true)
data class SignedMediaUrlResponseDto(
    val mediaId: String,
    val signedToken: String,
    val expiresAtMs: Long,
    val mimeType: String,
    val originalFilename: String,
    val sizeBytes: Long,
    val downloadUrl: String
)

@JsonClass(generateAdapter = true)
data class IceServerDto(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

@JsonClass(generateAdapter = true)
data class IceServersResponseDto(
    val iceServers: List<IceServerDto>,
    val turnConfigured: Boolean
)

@JsonClass(generateAdapter = true)
data class CreateCallRequestDto(
    val conversationId: String,
    val calleeId: String,
    val callType: String
)

@JsonClass(generateAdapter = true)
data class CallRecordDto(
    val callId: String,
    val conversationId: String,
    val callType: String,
    val status: String,
    val startedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class CreateCallResponseDto(
    val call: CallRecordDto
)

@JsonClass(generateAdapter = true)
data class UpdateCallStateRequestDto(
    val action: String
)

@JsonClass(generateAdapter = true)
data class CallHistoryItemDto(
    val callId: String,
    val conversationId: String,
    val callerId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerAvatarMediaId: String?,
    val callType: String,
    val status: String,
    val direction: String,
    val startedAtMs: Long,
    val answeredAtMs: Long?,
    val endedAtMs: Long?,
    val durationSeconds: Int
)

@JsonClass(generateAdapter = true)
data class CallHistoryResponseDto(
    val calls: List<CallHistoryItemDto>
)

@JsonClass(generateAdapter = true)
data class DeleteCallHistoryBatchRequestDto(
    val callIds: List<String>
)

@JsonClass(generateAdapter = true)
data class CallStatusResponseDto(
    val callId: String,
    val status: String,
    val answeredAtMs: Long? = null,
    val endedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class NotificationEndpointRequestDto(
    val transport: String,
    val endpointUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class BlockUserRequestDto(
    val targetUserId: String
)

@JsonClass(generateAdapter = true)
data class BlockedUserDto(
    val userId: String,
    val displayName: String,
    val avatarMediaId: String?,
    val blockedAtMs: Long
)

@JsonClass(generateAdapter = true)
data class BlockedUsersResponseDto(
    val blockedUsers: List<BlockedUserDto>
)

@JsonClass(generateAdapter = true)
data class ReportRequestDto(
    val targetUserId: String,
    val messageId: String? = null,
    val reason: String,
    val details: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiErrorResponseDto(
    val error: String? = null,
    val message: String? = null,
    val retryAfterSeconds: Int? = null
)

@JsonClass(generateAdapter = true)
data class ActiveSessionDto(
    val sessionId: String,
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val appVersion: String,
    val lastUsedAtMs: Long,
    val createdAtMs: Long,
    val isCurrent: Boolean
)

@JsonClass(generateAdapter = true)
data class ActiveSessionsResponseDto(
    val sessions: List<ActiveSessionDto>
)

@JsonClass(generateAdapter = true)
data class SecurityAlertDto(
    val id: String,
    val alertType: String,
    val deviceName: String? = null,
    val sessionId: String? = null,
    val createdAtMs: Long,
    val isCurrentSession: Boolean = false,
    val isSessionActive: Boolean = false
)

@JsonClass(generateAdapter = true)
data class SecurityAlertsResponseDto(
    val alerts: List<SecurityAlertDto>
)

@JsonClass(generateAdapter = true)
data class OwnerActivitySummaryDto(
    val totalRegisteredUsers: Int? = 0,
    val currentlyOnlineUsers: Int? = 0,
    val activeLast24hUsers: Int? = 0,
    val activeSessionsCount: Int? = 0,
    val suspendedUsersCount: Int? = 0,
    val openReportsCount: Int? = 0,
    val generatedAtMs: Long? = 0L
)

@JsonClass(generateAdapter = true)
data class OwnerTrackedUserDto(
    val userId: String,
    val displayName: String? = null,
    val countryIso2: String? = null,
    val maskedPhone: String? = null,
    val accountStatus: String? = "active",
    val userRole: String? = "user",
    val isOnline: Boolean? = false,
    val lastSeenMs: Long? = null,
    val createdAtMs: Long? = 0L,
    val approxCity: String? = null,
    val approxCountry: String? = null,
    val approxLocationUpdatedAtMs: Long? = null,
    val banReason: String? = null,
    val bannedAtMs: Long? = null,
    val latestDeviceName: String? = null,
    val latestPlatform: String? = null,
    val latestAppVersion: String? = null,
    val activeSessionCount: Int? = 0,
    val openReportsCount: Int? = 0,
    val isSelf: Boolean? = false
)

@JsonClass(generateAdapter = true)
data class OwnerPaginationDto(
    val page: Int = 1,
    val limit: Int = 20,
    val totalCount: Int = 0,
    val hasMore: Boolean = false
)

@JsonClass(generateAdapter = true)
data class OwnerActivityResponseDto(
    val summary: OwnerActivitySummaryDto? = null,
    val pagination: OwnerPaginationDto? = null,
    val users: List<OwnerTrackedUserDto>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class OwnerReportItemDto(
    val reportId: String,
    val reporterUserId: String? = null,
    val reporterName: String? = null,
    val reporterMaskedPhone: String? = null,
    val targetUserId: String,
    val targetName: String? = null,
    val targetMaskedPhone: String? = null,
    val targetAccountStatus: String? = "active",
    val targetCountryIso2: String? = null,
    val targetApproxCity: String? = null,
    val targetApproxCountry: String? = null,
    val messageId: String? = null,
    val reason: String? = null,
    val details: String? = null,
    val status: String? = "open",
    val createdAtMs: Long? = 0L,
    val resolvedAtMs: Long? = null,
    val resolutionNote: String? = null,
    val targetIsOwner: Boolean? = false,
    val targetIsSelf: Boolean? = false
)

@JsonClass(generateAdapter = true)
data class OwnerReportsResponseDto(
    val openCount: Int? = 0,
    val pagination: OwnerPaginationDto? = null,
    val reports: List<OwnerReportItemDto>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class WarnUserRequestDto(
    val message: String? = null,
    val reportId: String? = null
)

@JsonClass(generateAdapter = true)
data class SuspendUserRequestDto(
    val reason: String? = null,
    val reportId: String? = null
)

@JsonClass(generateAdapter = true)
data class UpdateReportStatusRequestDto(
    val status: String,
    val note: String? = null
)

@JsonClass(generateAdapter = true)
data class OwnerActionResponseDto(
    val ok: Boolean = true,
    val userId: String? = null,
    val reportId: String? = null,
    val status: String? = null,
    val accountStatus: String? = null,
    val permanentPhoneBan: Boolean = false,
    val warningMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class OwnerBannedPhoneDto(
    val banId: String,
    val userId: String? = null,
    val displayName: String? = null,
    val countryIso2: String? = null,
    val maskedPhone: String? = null,
    val accountStatus: String? = "suspended",
    val reason: String? = null,
    val bannedAtMs: Long? = 0L
)

@JsonClass(generateAdapter = true)
data class OwnerBannedPhonesResponseDto(
    val pagination: OwnerPaginationDto? = null,
    val bannedPhones: List<OwnerBannedPhoneDto>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class UnbanPhoneRequestDto(
    val banId: String? = null,
    val userId: String? = null
)

@JsonClass(generateAdapter = true)
data class PrivatePinStatusResponseDto(
    val hasPrivatePin: Boolean,
    val lockedUntilMs: Long? = null,
    val retryAfterSeconds: Int = 0
)

@JsonClass(generateAdapter = true)
data class PrivatePinSetupRequestDto(
    val pin: String,
    val confirmPin: String
)

@JsonClass(generateAdapter = true)
data class PrivatePinUnlockRequestDto(
    val pin: String
)

@JsonClass(generateAdapter = true)
data class PrivatePinChangeRequestDto(
    val oldPin: String,
    val newPin: String,
    val confirmNewPin: String
)

@JsonClass(generateAdapter = true)
data class PrivatePinResetRequestDto(
    val loginPin: String,
    val newPrivatePin: String,
    val confirmNewPrivatePin: String
)

@JsonClass(generateAdapter = true)
data class PrivatePinUnlockResponseDto(
    val unlocked: Boolean,
    val privateUnlockToken: String,
    val expiresInSeconds: Int
)

@JsonClass(generateAdapter = true)
data class WipeAllDataResponseDto(
    val ok: Boolean = true,
    val wipedAtMs: Long = 0L,
    val deletedMediaObjects: Int = 0,
    val clearedConversations: Int = 0,
    val deletedCalls: Int = 0
)

@JsonClass(generateAdapter = true)
data class AiChatHistoryItemDto(
    val role: String,
    val text: String
)

@JsonClass(generateAdapter = true)
data class AiAttachmentDto(
    val mimeType: String,
    val dataBase64: String,
    val kind: String = "image"
)

@JsonClass(generateAdapter = true)
data class AiWebSourceDto(
    val title: String = "",
    val url: String = ""
)

@JsonClass(generateAdapter = true)
data class AiProjectFileDto(
    val path: String,
    val content: String,
    val language: String = "",
    val description: String = ""
)

@JsonClass(generateAdapter = true)
data class AiProjectBundleDto(
    val name: String,
    val type: String = "software",
    val files: List<AiProjectFileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AiChatRequestDto(
    val message: String? = null,
    val history: List<AiChatHistoryItemDto> = emptyList(),
    val attachments: List<AiAttachmentDto> = emptyList(),
    val mode: String = "chat",
    val locale: String = "bn",
    val clientTimeZone: String? = null,
    val clientLocalDateTime: String? = null,
    val clientDayOfWeek: String? = null,
    val languageMode: String = "auto",
    val targetLanguageName: String? = null,
    val model: String? = null,
    val clientLatitude: Double? = null,
    val clientLongitude: Double? = null,
    val clientLocationLabel: String? = null,
    val clientLocationAccuracyM: Int? = null,
    val generateImage: Boolean = false,
    val currentProject: AiProjectBundleDto? = null,
    val isProjectEdit: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AiGeneratedImageDto(
    val mimeType: String = "image/png",
    val dataBase64: String = ""
)

@JsonClass(generateAdapter = true)
data class AiChatResponseDto(
    val reply: String,
    val model: String = "",
    val generatedAtMs: Long = 0L,
    val sources: List<AiWebSourceDto> = emptyList(),
    val usedWebSearch: Boolean = false,
    val generatedImages: List<AiGeneratedImageDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AiVideoStartRequestDto(
    val prompt: String? = null,
    val aspectRatio: String = "9:16",
    val durationSeconds: Int? = null,
    val isVideoEdit: Boolean = false,
    val attachments: List<AiAttachmentDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class AiVideoStartResponseDto(
    val operationName: String = "",
    val model: String = "",
    val status: String = "PENDING"
)

@JsonClass(generateAdapter = true)
data class AiVideoStatusResponseDto(
    val done: Boolean = false,
    val hasVideo: Boolean = false,
    val mimeType: String = "video/mp4",
    val operationName: String = "",
    val error: String? = null,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class AiTtsRequestDto(
    val text: String,
    val gender: String = "female"
)

@JsonClass(generateAdapter = true)
data class SystemStatusResponseDto(
    val isOnline: Boolean = true,
    val updatedAtMs: Long = 0L,
    val isOwner: Boolean = false
)

@JsonClass(generateAdapter = true)
data class SetServerStatusRequestDto(
    val isOnline: Boolean
)

@JsonClass(generateAdapter = true)
data class ServerStatusResultDto(
    val ok: Boolean = true,
    val isOnline: Boolean = true,
    val updatedAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class OfficialWarningDto(
    val id: String,
    val message: String,
    val createdAtMs: Long = 0L,
    val readAtMs: Long? = null,
    val replyText: String? = null,
    val replyImageBase64: String? = null,
    val replyImageMime: String? = null,
    val repliedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class OfficialWarningsResponseDto(
    val warnings: List<OfficialWarningDto> = emptyList(),
    val unreadCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class ReplyOfficialWarningRequestDto(
    val text: String? = null,
    val imageBase64: String? = null,
    val imageMime: String? = null
)

@JsonClass(generateAdapter = true)
data class ReplyOfficialWarningResponseDto(
    val ok: Boolean = true,
    val warning: OfficialWarningDto? = null
)

@JsonClass(generateAdapter = true)
data class OwnerWarningItemDto(
    val id: String,
    val userId: String,
    val userDisplayName: String = "User",
    val userMaskedPhone: String = "",
    val userAvatarMediaId: String? = null,
    val reportId: String? = null,
    val message: String = "",
    val createdAtMs: Long = 0L,
    val readAtMs: Long? = null,
    val replyText: String? = null,
    val replyImageBase64: String? = null,
    val replyImageMime: String? = null,
    val repliedAtMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class OwnerWarningsResponseDto(
    val warnings: List<OwnerWarningItemDto> = emptyList()
)
