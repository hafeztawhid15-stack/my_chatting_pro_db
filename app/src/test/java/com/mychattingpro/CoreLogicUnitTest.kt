package com.mychattingpro

import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.common.CountryCatalog
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.data.repository.AuthRepositoryImpl
import com.mychattingpro.data.repository.ErrorMapper
import com.mychattingpro.domain.models.CallHistoryItem
import com.mychattingpro.domain.models.IceServerConfig
import com.mychattingpro.domain.models.Message
import com.mychattingpro.domain.models.MessageStatus
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.core.network.SessionRefreshCoordinator
import com.mychattingpro.core.security.AndroidSimVerificationProvider
import com.mychattingpro.features.calls.IceServerSanitizer
import com.mychattingpro.features.calls.VideoEffectPreset
import com.mychattingpro.features.calls.VideoEffectYuvEngine
import com.mychattingpro.features.messages.ChatTimelineItem
import com.mychattingpro.features.notifications.ParsedPushEvent
import com.mychattingpro.features.notifications.PushNotificationPayloadParser
import com.mychattingpro.features.share.IncomingShareParser
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class CoreLogicUnitTest {

    @Test
    fun `country catalog normalizes international phone numbers to E164`() {
        val bd = CountryCatalog.findByIso("BD")
        val us = CountryCatalog.findByIso("US")
        val sa = CountryCatalog.findByIso("SA")

        assertEquals("+8801712345678", CountryCatalog.normalizeToE164(bd, "01712345678"))
        assertEquals("+8801712345678", CountryCatalog.normalizeToE164(bd, "+880 1712-345678"))
        assertEquals("+16505550123", CountryCatalog.normalizeToE164(us, "650-555-0123"))
        assertEquals("+966501234567", CountryCatalog.normalizeToE164(sa, "0501234567"))
        assertNull(CountryCatalog.normalizeToE164(bd, "123"))
        assertNull(CountryCatalog.normalizeToE164(us, ""))
    }

    @Test
    fun `country catalog includes wide international support`() {
        assertTrue(CountryCatalog.allCountries.size > 150)
        assertTrue(CountryCatalog.popularIsoCodes.contains("BD"))
        assertTrue(CountryCatalog.popularIsoCodes.contains("US"))
        assertTrue(CountryCatalog.popularIsoCodes.contains("SA"))
    }

    @Test
    fun `app languages preserve RTL and native labels`() {
        assertEquals("বাংলা", AppLanguage.BENGALI.nativeLabel)
        assertFalse(AppLanguage.BENGALI.isRtl)

        assertEquals("English", AppLanguage.ENGLISH.nativeLabel)
        assertFalse(AppLanguage.ENGLISH.isRtl)

        assertEquals("العربية", AppLanguage.ARABIC.nativeLabel)
        assertTrue(AppLanguage.ARABIC.isRtl)
    }

    @Test
    fun `date formatter formats duration cleanly`() {
        assertEquals("00:00", DateTimeFormatters.formatDuration(0))
        assertEquals("01:05", DateTimeFormatters.formatDuration(65))
        assertEquals("12:30", DateTimeFormatters.formatDuration(750))
        assertNotNull(DateTimeFormatters.formatTimeOnly(System.currentTimeMillis(), AppLanguage.ENGLISH))
    }

    @Test
    fun `error mapper maps backend codes including owner access denied cleanly`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val mapper = ErrorMapper(moshi)

        assertTrue(mapper.map(IOException("offline")) is AppError.NetworkUnavailable)

        val errJson = """{"error":"wrong_pin","message":"Invalid PIN"}"""
        val httpEx = HttpException(
            Response.error<Any>(401, errJson.toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(httpEx) is AppError.WrongPin)

        val rateJson = """{"error":"rate_limited","retryAfterSeconds":45}"""
        val rateEx = HttpException(
            Response.error<Any>(429, rateJson.toResponseBody("application/json".toMediaType()))
        )
        val mappedRate = mapper.map(rateEx)
        assertTrue(mappedRate is AppError.RateLimited)
        assertEquals(45, (mappedRate as AppError.RateLimited).retryAfterSeconds)

        val ownerKeyJson = """{"error":"invalid_owner_key","message":"Bad key"}"""
        val ownerEx = HttpException(
            Response.error<Any>(403, ownerKeyJson.toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(ownerEx) is AppError.InvalidOwnerKey)

        val ownerDeniedJson = """{"error":"owner_access_denied","message":"Not owner"}"""
        val ownerDeniedEx = HttpException(
            Response.error<Any>(403, ownerDeniedJson.toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(ownerDeniedEx) is AppError.OwnerAccessDenied)

        val ownerMissingJson = """{"error":"owner_monitor_not_configured","message":"Not set"}"""
        val ownerMissingEx = HttpException(
            Response.error<Any>(503, ownerMissingJson.toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(ownerMissingEx) is AppError.OwnerMonitorNotConfigured)
    }

    @Test
    fun `ice server sanitizer repairs bare turn hosts rejects https and preserves default stun servers`() {
        assertEquals("turn:relay.metered.ca:80", IceServerSanitizer.normalizeIceUrl("relay.metered.ca:80"))
        assertEquals("turns:global.relay.metered.ca:443?transport=tcp", IceServerSanitizer.normalizeIceUrl("global.relay.metered.ca:443?transport=tcp"))
        assertEquals("turn:a.relay.metered.ca:80", IceServerSanitizer.normalizeIceUrl("\"turn:a.relay.metered.ca:80\""))
        assertNull(IceServerSanitizer.normalizeIceUrl("https://relay.metered.ca"))
        assertNull(IceServerSanitizer.normalizeIceUrl("invalid url with spaces"))

        val sanitized = IceServerSanitizer.sanitize(
            listOf(
                IceServerConfig(
                    urls = listOf(
                        "https://bad.example.com",
                        "relay.metered.ca:80, turns:relay.metered.ca:443?transport=tcp"
                    ),
                    username = " u1 ",
                    credential = " p1 "
                )
            )
        )

        assertTrue(sanitized.first().urls.containsAll(IceServerSanitizer.DEFAULT_STUN_URLS))
        assertEquals(2, sanitized.size)
        assertEquals(
            listOf("turn:relay.metered.ca:80", "turns:relay.metered.ca:443?transport=tcp"),
            sanitized[1].urls
        )
        assertEquals("u1", sanitized[1].username)
        assertEquals("p1", sanitized[1].credential)
    }

    @Test
    fun `bubble aspect ratio preserves portrait and landscape bounds cleanly`() {
        assertNull(com.mychattingpro.features.media.MediaUploadHelper.computeBubbleAspectRatio(null, 100))
        assertNull(com.mychattingpro.features.media.MediaUploadHelper.computeBubbleAspectRatio(0, 100))
        assertEquals(0.6f, com.mychattingpro.features.media.MediaUploadHelper.computeBubbleAspectRatio(300, 1200)!!, 0.001f)
        assertEquals(1.9f, com.mychattingpro.features.media.MediaUploadHelper.computeBubbleAspectRatio(1920, 400)!!, 0.001f)
        assertEquals(1.333f, com.mychattingpro.features.media.MediaUploadHelper.computeBubbleAspectRatio(1600, 1200)!!, 0.01f)
    }

    @Test
    fun `error mapper maps user_blocked backend code to UserBlocked`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val mapper = ErrorMapper(moshi)
        val blockedJson = """{"error":"user_blocked","message":"Messaging unavailable"}"""
        val ex = HttpException(
            Response.error<Any>(403, blockedJson.toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(ex) is AppError.UserBlocked)
    }

    @Test
    fun `device name formatter capitalizes and deduplicates brand and model`() {
        assertEquals("Samsung SM-A525F", AuthRepositoryImpl.formatDeviceName("samsung", "SM-A525F"))
        assertEquals("Xiaomi Redmi 12", AuthRepositoryImpl.formatDeviceName("xiaomi", "Xiaomi Redmi 12"))
        assertEquals("OnePlus CPH2449", AuthRepositoryImpl.formatDeviceName("OnePlus", "CPH2449"))
    }

    @Test
    fun `chat timeline builder merges messages and peer calls chronologically`() {
        val msg1 = Message(
            id = "m1",
            conversationId = "c1",
            senderId = "u1",
            clientMessageId = "cm1",
            type = MessageType.TEXT,
            bodyText = "Hello",
            media = null,
            status = MessageStatus.READ,
            createdAtMs = 1000L
        )
        val call1 = CallHistoryItem(
            callId = "call1",
            conversationId = "c1",
            callerId = "u2",
            peerUserId = "u2",
            peerDisplayName = "Peer",
            peerAvatarMediaId = null,
            isVideo = true,
            status = "missed",
            direction = "incoming",
            startedAtMs = 2000L,
            answeredAtMs = null,
            endedAtMs = 2020L,
            durationSeconds = 0
        )
        val msg2 = msg1.copy(id = "m2", clientMessageId = "cm2", bodyText = "Call me back", createdAtMs = 3000L)

        val timeline = ChatTimelineItem.buildTimeline(listOf(msg2, msg1), listOf(call1))
        assertEquals(3, timeline.size)
        assertTrue(timeline[0] is ChatTimelineItem.MessageEntry)
        assertEquals("msg_m1", timeline[0].timelineId)
        assertTrue(timeline[1] is ChatTimelineItem.CallEntry)
        assertEquals("call_call1", timeline[1].timelineId)
        assertTrue(timeline[2] is ChatTimelineItem.MessageEntry)
        assertEquals("msg_m2", timeline[2].timelineId)
    }

    @Test
    fun `session refresh error parsing keeps user logged in unless server explicitly revokes`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

        val revokedError = SessionRefreshCoordinator.extractErrorCode(
            moshi,
            """{"error":"session_revoked","message":"Session revoked"}"""
        )
        assertEquals("session_revoked", revokedError)
        assertTrue(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(401, revokedError))
        assertTrue(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(403, "account_not_found"))

        val legacyCodeError = SessionRefreshCoordinator.extractErrorCode(
            moshi,
            """{"code":"session_revoked"}"""
        )
        assertEquals("session_revoked", legacyCodeError)

        val staleTokenError = SessionRefreshCoordinator.extractErrorCode(
            moshi,
            """{"error":"refresh_token_stale","message":"Try again"}"""
        )
        assertFalse(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(401, staleTokenError))
        assertFalse(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(409, "session_revoked"))
        assertFalse(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(500, "session_revoked"))
        assertFalse(SessionRefreshCoordinator.shouldClearSessionOnRefreshError(401, ""))
    }

    @Test
    fun `video call effect yuv engine lifts face glow and handles all presets and rotations`() {
        val width = 32
        val height = 32
        val uvCount = (width / 2) * (height / 2)

        // Check FACE_GLOW boosts luminance around center
        val yGlow = ByteArray(width * height) { 100.toByte() }
        val yScratch = ByteArray(width * height)
        val uGlow = ByteArray(uvCount) { 110.toByte() }
        val vGlow = ByteArray(uvCount) { 150.toByte() }

        VideoEffectYuvEngine.processFrameInPlace(
            y = yGlow,
            yScratch = yScratch,
            u = uGlow,
            v = vGlow,
            width = width,
            height = height,
            rotationDegrees = 90,
            preset = VideoEffectPreset.FACE_GLOW,
            glowIntensity = 0.8f,
            timestampNs = 1_000_000_000L
        )

        val centerY = yGlow[(height / 2) * width + (width / 2)].toInt() and 0xFF
        val cornerY = yGlow[0].toInt() and 0xFF
        assertTrue("Expected center glow ($centerY) > 100", centerY > 100)
        assertTrue("Expected center ($centerY) >= corner ($cornerY)", centerY >= cornerY)

        // Check GOLDEN_HOUR warms V channel and lowers U channel
        val yWarm = ByteArray(width * height) { 110.toByte() }
        val uWarm = ByteArray(uvCount) { 128.toByte() }
        val vWarm = ByteArray(uvCount) { 128.toByte() }
        VideoEffectYuvEngine.processFrameInPlace(
            y = yWarm,
            yScratch = yScratch,
            u = uWarm,
            v = vWarm,
            width = width,
            height = height,
            rotationDegrees = 0,
            preset = VideoEffectPreset.GOLDEN_HOUR,
            glowIntensity = 0.6f,
            timestampNs = 2_000_000_000L
        )
        assertTrue((vWarm[0].toInt() and 0xFF) > 128)
        assertTrue((uWarm[0].toInt() and 0xFF) < 128)

        // Smoke-test every preset across all 4 rotations without crashes
        val rotations = intArrayOf(0, 90, 180, 270)
        for (preset in VideoEffectPreset.entries) {
            for (rot in rotations) {
                val yBuf = ByteArray(width * height) { 120.toByte() }
                val uBuf = ByteArray(uvCount) { 128.toByte() }
                val vBuf = ByteArray(uvCount) { 128.toByte() }
                VideoEffectYuvEngine.processFrameInPlace(
                    y = yBuf,
                    yScratch = yScratch,
                    u = uBuf,
                    v = vBuf,
                    width = width,
                    height = height,
                    rotationDegrees = rot,
                    preset = preset,
                    glowIntensity = 0.7f,
                    timestampNs = 3_000_000_000L
                )
                assertEquals(width * height, yBuf.size)
            }
        }

        // Low-light boost lifts dark/midtone pixels smoothly and stays no-op when disabled
        val yLowLight = ByteArray(width * height) { 60.toByte() }
        val uLowLight = ByteArray(uvCount) { 128.toByte() }
        val vLowLight = ByteArray(uvCount) { 128.toByte() }
        VideoEffectYuvEngine.processFrameInPlace(
            y = yLowLight,
            yScratch = yScratch,
            u = uLowLight,
            v = vLowLight,
            width = width,
            height = height,
            rotationDegrees = 0,
            preset = VideoEffectPreset.NONE,
            glowIntensity = 0f,
            timestampNs = 4_000_000_000L,
            lowLightBoost = true
        )
        assertTrue((yLowLight[0].toInt() and 0xFF) > 75)

        val yNoBoost = ByteArray(width * height) { 60.toByte() }
        VideoEffectYuvEngine.processFrameInPlace(
            y = yNoBoost,
            yScratch = yScratch,
            u = uLowLight,
            v = vLowLight,
            width = width,
            height = height,
            rotationDegrees = 0,
            preset = VideoEffectPreset.NONE,
            glowIntensity = 0f,
            timestampNs = 5_000_000_000L,
            lowLightBoost = false
        )
        assertEquals(60, yNoBoost[0].toInt() and 0xFF)
    }

    @Test
    fun `incoming share parser classifies images videos audio and files accurately`() {
        assertEquals(MessageType.IMAGE to "image", IncomingShareParser.classifyShareMimeType("image/jpeg", "photo.jpg"))
        assertEquals(MessageType.IMAGE to "image", IncomingShareParser.classifyShareMimeType("application/octet-stream", "IMG_001.heic"))
        assertEquals(MessageType.VIDEO to "video", IncomingShareParser.classifyShareMimeType("video/mp4", "clip.mp4"))
        assertEquals(MessageType.VIDEO to "video", IncomingShareParser.classifyShareMimeType(null, "movie.mkv"))
        assertEquals(MessageType.AUDIO to "audio", IncomingShareParser.classifyShareMimeType("audio/mpeg", "song.mp3"))
        assertEquals(MessageType.AUDIO to "audio", IncomingShareParser.classifyShareMimeType("", "voice.m4a"))
        assertEquals(MessageType.FILE to "file", IncomingShareParser.classifyShareMimeType("application/pdf", "doc.pdf"))

        assertEquals("https://example.com", IncomingShareParser.composeSharedText(null, "  https://example.com  "))
        assertEquals(
            "Check this\nhttps://example.com",
            IncomingShareParser.composeSharedText("Check this", "https://example.com")
        )
        assertEquals(
            "Hello world",
            IncomingShareParser.composeSharedText("Hello", "Hello world")
        )
        assertNull(IncomingShareParser.composeSharedText("   ", ""))
    }

    @Test
    fun `sim phone candidate normalizes raw carrier formats cleanly`() {
        assertEquals(
            "+8801712345678",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("+8801712345678", "bd")
        )
        assertEquals(
            "+8801712345678",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("01712345678", "bd")
        )
        assertEquals(
            "+8801712345678",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("8801712345678", "bd")
        )
        assertEquals(
            "+8801712345678",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("008801712345678", "bd")
        )
        assertEquals(
            "+8801712345678",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("tel:+880-1712-345678", "bd")
        )
        assertEquals(
            "+16505550123",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("16505550123", "us")
        )
        assertEquals(
            "+966501234567",
            AndroidSimVerificationProvider.normalizeSimPhoneCandidate("+966501234567", "")
        )
        assertNull(AndroidSimVerificationProvider.normalizeSimPhoneCandidate("123", "bd"))
        assertNull(AndroidSimVerificationProvider.normalizeSimPhoneCandidate("", "bd"))
        assertNull(AndroidSimVerificationProvider.normalizeSimPhoneCandidate(null, "bd"))
    }

    @Test
    fun `push notification payload parser handles calls messages private redaction and stale timeout`() {
        val invite = PushNotificationPayloadParser.parse(
            mapOf(
                "eventId" to "call_invite:c1",
                "eventType" to "call.invite",
                "category" to "call",
                "callId" to "c1",
                "conversationId" to "conv-1",
                "callerId" to "u1",
                "callerName" to "Rahim",
                "callerAvatarMediaId" to "media-9",
                "callType" to "video",
                "timestampMs" to "1700000000000"
            )
        ) as? ParsedPushEvent.CallInvite
        assertNotNull(invite)
        assertEquals("c1", invite!!.callId)
        assertEquals("conv-1", invite.conversationId)
        assertEquals("Rahim", invite.callerName)
        assertEquals("media-9", invite.callerAvatarMediaId)
        assertTrue(invite.isVideo)

        val stateEnded = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "call.state",
                "category" to "call",
                "callId" to "c1",
                "callStatus" to "rejected"
            )
        ) as? ParsedPushEvent.CallState
        assertNotNull(stateEnded)
        assertEquals("rejected", stateEnded!!.status)

        val missed = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "call.missed",
                "category" to "call",
                "callId" to "c2",
                "callerName" to "Karim"
            )
        ) as? ParsedPushEvent.CallMissed
        assertNotNull(missed)
        assertEquals("c2", missed!!.callId)
        assertEquals("Karim", missed.callerName)

        val regularMsg = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "message.new",
                "category" to "message",
                "conversationId" to "conv-5",
                "messageId" to "msg-5",
                "senderName" to "Sadia",
                "body" to "Assalamu alaikum",
                "isPrivate" to "false"
            )
        ) as? ParsedPushEvent.MessageNew
        assertNotNull(regularMsg)
        assertFalse(regularMsg!!.isPrivate)
        assertEquals("conv-5", regularMsg.conversationId)
        assertEquals("Sadia", regularMsg.senderName)
        assertEquals("Assalamu alaikum", regularMsg.body)

        val privateMsg = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "message.new",
                "category" to "message",
                "conversationId" to "conv-secret",
                "messageId" to "msg-secret",
                "senderName" to "Hidden",
                "body" to "Secret",
                "isPrivate" to "true"
            )
        ) as? ParsedPushEvent.MessageNew
        assertNotNull(privateMsg)
        assertTrue(privateMsg!!.isPrivate)
        assertNull(privateMsg.conversationId)
        assertNull(privateMsg.messageId)

        val secAlert = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "security.alert",
                "category" to "security",
                "alertType" to "new_login"
            )
        ) as? ParsedPushEvent.SecurityAlert
        assertNotNull(secAlert)
        assertEquals("new_login", secAlert!!.alertType)

        assertFalse(PushNotificationPayloadParser.isStaleCallInvite(100_000L, 160_000L))
        assertTrue(PushNotificationPayloadParser.isStaleCallInvite(100_000L, 200_000L))
    }

    @Test
    fun `owner moderation errors, approx geo dto, and moderation push payload parse cleanly`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val mapper = ErrorMapper(moshi)

        val suspendedEx = HttpException(
            Response.error<Any>(403, """{"error":"account_suspended"}""".toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(suspendedEx) is AppError.AccountSuspended)

        val ownerProtectEx = HttpException(
            Response.error<Any>(403, """{"error":"cannot_suspend_owner"}""".toResponseBody("application/json".toMediaType()))
        )
        assertTrue(mapper.map(ownerProtectEx) is AppError.CannotModerateOwner)

        val secSuspended = PushNotificationPayloadParser.parse(
            mapOf(
                "eventType" to "security.alert",
                "category" to "security",
                "alertType" to "account_suspended",
                "warningMessage" to "Permanent ban reason"
            )
        ) as? ParsedPushEvent.SecurityAlert
        assertNotNull(secSuspended)
        assertEquals("account_suspended", secSuspended!!.alertType)
        assertEquals("Permanent ban reason", secSuspended.deviceName)

        val activityDto = moshi.adapter(com.mychattingpro.core.network.OwnerActivityResponseDto::class.java)
            .fromJson(
                """
                {
                  "summary":{"totalRegisteredUsers":1,"currentlyOnlineUsers":1,"activeLast24hUsers":1,"activeSessionsCount":1,"suspendedUsersCount":1,"openReportsCount":2,"generatedAtMs":1000},
                  "users":[{"userId":"u1","displayName":"Karim","countryIso2":"BD","maskedPhone":"+880••••1111","accountStatus":"suspended","userRole":"user","isOnline":false,"lastSeenMs":1000,"createdAtMs":500,"approxCity":"Dhaka","approxCountry":"BD","latestDeviceName":"Pixel","latestPlatform":"android","latestAppVersion":"1.0","activeSessionCount":0,"openReportsCount":2}]
                }
                """.trimIndent()
            )
        assertEquals(1, activityDto?.summary?.suspendedUsersCount)
        assertEquals(2, activityDto?.summary?.openReportsCount)
        assertEquals("Dhaka", activityDto?.users?.firstOrNull()?.approxCity)
        assertEquals("suspended", activityDto?.users?.firstOrNull()?.accountStatus)
    }
}
