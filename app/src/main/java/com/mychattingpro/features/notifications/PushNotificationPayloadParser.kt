package com.mychattingpro.features.notifications

sealed interface ParsedPushEvent {
    val eventId: String
    val timestampMs: Long

    data class CallInvite(
        override val eventId: String,
        override val timestampMs: Long,
        val callId: String,
        val conversationId: String,
        val callerId: String,
        val callerName: String,
        val callerAvatarMediaId: String?,
        val isVideo: Boolean
    ) : ParsedPushEvent

    data class CallState(
        override val eventId: String,
        override val timestampMs: Long,
        val callId: String,
        val status: String
    ) : ParsedPushEvent

    data class CallMissed(
        override val eventId: String,
        override val timestampMs: Long,
        val callId: String,
        val callerName: String
    ) : ParsedPushEvent

    data class MessageNew(
        override val eventId: String,
        override val timestampMs: Long,
        val conversationId: String?,
        val messageId: String?,
        val senderName: String,
        val body: String,
        val isPrivate: Boolean
    ) : ParsedPushEvent

    data class SecurityAlert(
        override val eventId: String,
        override val timestampMs: Long,
        val alertType: String,
        val deviceName: String? = null
    ) : ParsedPushEvent

    data class OwnerNewReport(
        override val eventId: String,
        override val timestampMs: Long,
        val reason: String
    ) : ParsedPushEvent
}

object PushNotificationPayloadParser {
    private const val MAX_CALL_INVITE_AGE_MS = 90_000L

    fun parse(data: Map<String, String>): ParsedPushEvent? {
        val eventType = data["eventType"]?.trim().orEmpty()
        val category = data["category"]?.trim().orEmpty()
        val eventId = data["eventId"]?.trim().orEmpty()
        val timestampMs = data["timestampMs"]?.trim()?.toLongOrNull() ?: 0L

        return when {
            eventType == "call.invite" ||
                (eventType.isBlank() && category == "call" && !data["callId"].isNullOrBlank() && data["callStatus"].isNullOrBlank()) -> {
                val callId = data["callId"]?.trim().orEmpty()
                if (callId.isBlank()) return null
                ParsedPushEvent.CallInvite(
                    eventId = eventId.ifBlank { "call_invite:$callId" },
                    timestampMs = timestampMs,
                    callId = callId,
                    conversationId = data["conversationId"]?.trim().orEmpty(),
                    callerId = data["callerId"]?.trim().orEmpty(),
                    callerName = data["callerName"]?.trim()?.takeIf { it.isNotEmpty() } ?: "MY CHATTING PRO",
                    callerAvatarMediaId = data["callerAvatarMediaId"]?.trim()?.takeIf { it.isNotEmpty() },
                    isVideo = data["callType"]?.trim()?.equals("video", ignoreCase = true) == true
                )
            }

            eventType == "call.missed" || data["callStatus"]?.trim()?.equals("missed", ignoreCase = true) == true -> {
                val callId = data["callId"]?.trim().orEmpty()
                if (callId.isBlank()) return null
                ParsedPushEvent.CallMissed(
                    eventId = eventId.ifBlank { "call_missed:$callId" },
                    timestampMs = timestampMs,
                    callId = callId,
                    callerName = data["callerName"]?.trim()?.takeIf { it.isNotEmpty() } ?: "MY CHATTING PRO"
                )
            }

            eventType == "call.state" || (category == "call" && !data["callStatus"].isNullOrBlank()) -> {
                val callId = data["callId"]?.trim().orEmpty()
                val status = data["callStatus"]?.trim()?.lowercase().orEmpty()
                if (callId.isBlank() || status.isBlank()) return null
                ParsedPushEvent.CallState(
                    eventId = eventId.ifBlank { "call_state:$callId:$status" },
                    timestampMs = timestampMs,
                    callId = callId,
                    status = status
                )
            }

            eventType == "message.new" || category == "message" -> {
                val isPrivate = data["isPrivate"]?.trim()?.equals("true", ignoreCase = true) == true
                val messageId = data["messageId"]?.trim()?.takeIf { it.isNotEmpty() }
                val effectiveEventId = messageId
                    ?: eventId.takeIf { it.isNotBlank() }
                    ?: "msg:${timestampMs}"
                ParsedPushEvent.MessageNew(
                    eventId = effectiveEventId,
                    timestampMs = timestampMs,
                    conversationId = if (isPrivate) null else data["conversationId"]?.trim()?.takeIf { it.isNotEmpty() },
                    messageId = if (isPrivate) null else messageId,
                    senderName = data["senderName"]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: data["title"]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "MY CHATTING PRO",
                    body = data["body"]?.trim().orEmpty(),
                    isPrivate = isPrivate
                )
            }

            eventType == "owner.report_new" -> {
                ParsedPushEvent.OwnerNewReport(
                    eventId = eventId.ifBlank { "owner_rep:$timestampMs" },
                    timestampMs = timestampMs,
                    reason = data["reason"]?.trim()?.takeIf { it.isNotEmpty() } ?: "Other"
                )
            }

            eventType == "security.alert" || category == "security" || category == "account" -> {
                ParsedPushEvent.SecurityAlert(
                    eventId = eventId.ifBlank { "sec:$timestampMs" },
                    timestampMs = timestampMs,
                    alertType = data["alertType"]?.trim().orEmpty(),
                    deviceName = data["deviceName"]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: data["warningMessage"]?.trim()?.takeIf { it.isNotEmpty() }
                )
            }

            else -> null
        }
    }

    fun isStaleCallInvite(inviteTimestampMs: Long, nowMs: Long): Boolean {
        if (inviteTimestampMs <= 0L) return false
        return (nowMs - inviteTimestampMs) > MAX_CALL_INVITE_AGE_MS
    }
}
