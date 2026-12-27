package com.mychattingpro

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.common.Country
import com.mychattingpro.core.database.ConversationEntity
import com.mychattingpro.core.database.MessageEntity
import com.mychattingpro.core.database.MyChattingProDatabase
import com.mychattingpro.core.datastore.AppPreferences
import com.mychattingpro.core.datastore.AppPreferencesDataStore
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.network.OwnerActivityResponseDto
import com.mychattingpro.core.network.OwnerBannedPhonesResponseDto
import com.mychattingpro.core.network.OwnerReportsResponseDto
import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.models.ActiveDeviceSession
import com.mychattingpro.domain.models.BlockedUser
import com.mychattingpro.domain.models.OwnerActivitySnapshot
import com.mychattingpro.domain.models.OwnerActivitySummary
import com.mychattingpro.domain.models.OwnerBannedPhoneItem
import com.mychattingpro.domain.models.OwnerBannedPhonesSnapshot
import com.mychattingpro.domain.models.OwnerReportItem
import com.mychattingpro.domain.models.OwnerReportsSnapshot
import com.mychattingpro.domain.models.OwnerTrackedUser
import com.mychattingpro.domain.models.UserProfile
import com.mychattingpro.domain.repository.AuthRepository
import com.mychattingpro.domain.repository.OwnerRepository
import com.mychattingpro.domain.repository.SafetyRepository
import com.mychattingpro.features.notifications.AppNotificationManager
import com.mychattingpro.features.notifications.SecurityAlertFormatter
import com.mychattingpro.features.settings.SettingsViewModel
import org.robolectric.Shadows
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnerMonitorAndDatabaseRobolectricTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: MyChattingProDatabase

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MyChattingProDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `owner activity response dto parses summary pagination and users cleanly`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(OwnerActivityResponseDto::class.java)
        val json = """
            {
              "summary": {
                "totalRegisteredUsers": 42,
                "currentlyOnlineUsers": 5,
                "activeLast24hUsers": 18,
                "activeSessionsCount": 21,
                "generatedAtMs": 1730000000000
              },
              "pagination": {
                "page": 1,
                "limit": 20,
                "totalCount": 42,
                "hasMore": true
              },
              "users": [
                {
                  "userId": "u-1",
                  "displayName": "Tawhid",
                  "countryIso2": "BD",
                  "maskedPhone": "+880••••5678",
                  "isOnline": true,
                  "lastSeenMs": 1730000000000,
                  "createdAtMs": 1720000000000,
                  "latestDeviceName": "Pixel 9",
                  "latestPlatform": "android",
                  "latestAppVersion": "1.0.0",
                  "activeSessionCount": 1
                }
              ]
            }
        """.trimIndent()

        val parsed = adapter.fromJson(json)
        assertNotNull(parsed)
        assertEquals(42, parsed?.summary?.totalRegisteredUsers)
        assertEquals(true, parsed?.pagination?.hasMore)
        assertEquals(42, parsed?.pagination?.totalCount)
        assertEquals("Tawhid", parsed?.users?.firstOrNull()?.displayName)
    }

    @Test
    fun `settings viewmodel handles owner monitor search pagination and owner access denied`() = runTest {
        val prefsStore = AppPreferencesDataStore(context)
        val tokenStore = object : EncryptedTokenStore(context) {
            private var storedOwnerKey: String? = null
            override val sessionFlow: kotlinx.coroutines.flow.Flow<com.mychattingpro.core.security.StoredSession?> =
                kotlinx.coroutines.flow.MutableStateFlow(null)

            override suspend fun saveOwnerKey(ownerKey: String?) {
                storedOwnerKey = ownerKey?.trim()?.takeIf { it.isNotEmpty() }
            }

            override suspend fun getOwnerKey(): String? = storedOwnerKey
        }
        tokenStore.saveOwnerKey(null)

        var forceAccessDenied = false
        val fakeOwnerRepo = object : OwnerRepository {
            override suspend fun fetchOwnerActivity(
                ownerKey: String,
                query: String,
                page: Int,
                limit: Int
            ): Result<OwnerActivitySnapshot> {
                if (forceAccessDenied) {
                    return Result.failure(AppException(AppError.OwnerAccessDenied))
                }
                if (ownerKey != "secret-owner-key") {
                    return Result.failure(AppException(AppError.InvalidOwnerKey))
                }
                val users = when (page) {
                    1 -> listOf(sampleTrackedUser("u1", "Alice"), sampleTrackedUser("u2", "Bob"))
                    else -> listOf(sampleTrackedUser("u3", "Charlie"))
                }.filter { query.isBlank() || it.displayName.contains(query, ignoreCase = true) }

                return Result.success(
                    OwnerActivitySnapshot(
                        summary = OwnerActivitySummary(3, 1, 2, 3, 1000L),
                        users = users,
                        page = page,
                        totalCount = 3,
                        hasMore = page == 1 && query.isBlank()
                    )
                )
            }
        }

        val vm = SettingsViewModel(
            appContext = context,
            prefsStore = prefsStore,
            tokenStore = tokenStore,
            authRepository = FakeAuthRepository(),
            safetyRepository = FakeSafetyRepository(),
            ownerRepository = fakeOwnerRepo
        )

        vm.unlockAndLoadOwnerActivity("secret-owner-key")
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.ownerActivity?.users?.size)
        assertTrue(vm.uiState.value.ownerActivity?.hasMore == true)

        vm.loadMoreOwnerUsers()
        advanceUntilIdle()
        assertEquals(3, vm.uiState.value.ownerActivity?.users?.size)
        assertFalse(vm.uiState.value.ownerActivity?.hasMore ?: true)

        vm.updateOwnerSearchQuery("Alice")
        vm.searchOwnerUsers()
        advanceUntilIdle()
        assertEquals(listOf("u1"), vm.uiState.value.ownerActivity?.users?.map { it.userId })

        forceAccessDenied = true
        vm.refreshOwnerActivity()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.ownerError is AppError.OwnerAccessDenied)
        assertFalse(vm.uiState.value.hasSavedOwnerKey)
        assertNull(tokenStore.getOwnerKey())
    }

    @Test
    fun `owner moderation formats warning and suspension alerts and parses reports dto`() = runTest {
        val warnFormatted = SecurityAlertFormatter.formatRaw(
            context = context,
            alertType = "account_warning",
            deviceName = "Repeated spam",
            atMs = 1000L,
            language = AppLanguage.BENGALI
        )
        assertTrue(warnFormatted.isModerationAlert)
        assertFalse(warnFormatted.isUrgentLoginAlert)
        assertTrue(warnFormatted.body.contains("Repeated spam"))

        val suspendFormatted = SecurityAlertFormatter.formatRaw(
            context = context,
            alertType = "account_suspended",
            deviceName = "Abuse confirmed",
            atMs = 1000L,
            language = AppLanguage.ENGLISH
        )
        assertTrue(suspendFormatted.isModerationAlert)
        assertTrue(suspendFormatted.body.contains("Abuse confirmed"))

        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val reportsAdapter = moshi.adapter(OwnerReportsResponseDto::class.java)
        val reportsJson = """
            {
              "openCount": 1,
              "reports": [
                {
                  "reportId": "rep-1",
                  "reporterUserId": "u-2",
                  "reporterName": "Hasan",
                  "reporterMaskedPhone": "+880••••1111",
                  "targetUserId": "u-1",
                  "targetName": "Karim",
                  "targetMaskedPhone": "+880••••2222",
                  "targetAccountStatus": "active",
                  "targetApproxCity": "Dhaka",
                  "targetApproxCountry": "BD",
                  "reason": "harassment",
                  "details": "Repeated abuse",
                  "status": "open",
                  "createdAtMs": 1730000000000
                }
              ]
            }
        """.trimIndent()
        val parsedReports = reportsAdapter.fromJson(reportsJson)
        assertEquals(1, parsedReports?.openCount)
        assertEquals("Dhaka", parsedReports?.reports?.firstOrNull()?.targetApproxCity)

        val prefsStore = AppPreferencesDataStore(context)
        val tokenStore = object : EncryptedTokenStore(context) {
            private var storedOwnerKey: String? = "secret-owner-key"
            override val sessionFlow: kotlinx.coroutines.flow.Flow<com.mychattingpro.core.security.StoredSession?> =
                kotlinx.coroutines.flow.MutableStateFlow(null)
            override suspend fun saveOwnerKey(ownerKey: String?) { storedOwnerKey = ownerKey }
            override suspend fun getOwnerKey(): String? = storedOwnerKey
        }
        var suspendedCalled = false
        val moderationRepo = object : OwnerRepository {
            override suspend fun fetchOwnerActivity(ownerKey: String, query: String, page: Int, limit: Int) =
                Result.success(
                    OwnerActivitySnapshot(
                        summary = OwnerActivitySummary(1, 1, 1, 1, 1000L, suspendedUsersCount = 0, openReportsCount = 1),
                        users = listOf(sampleTrackedUser("u-1", "Karim"))
                    )
                )

            override suspend fun fetchOwnerReports(ownerKey: String, status: String, page: Int, limit: Int) =
                Result.success(
                    OwnerReportsSnapshot(
                        openCount = 1,
                        reports = listOf(
                            OwnerReportItem(
                                reportId = "rep-1",
                                reporterUserId = "u-2",
                                reporterName = "Hasan",
                                reporterMaskedPhone = "+880••••1111",
                                targetUserId = "u-1",
                                targetName = "Karim",
                                targetMaskedPhone = "+880••••2222",
                                reason = "harassment",
                                createdAtMs = 1000L
                            )
                        )
                    )
                )

            override suspend fun suspendUser(ownerKey: String, targetUserId: String, reason: String, reportId: String?): Result<Unit> {
                suspendedCalled = targetUserId == "u-1" && reportId == "rep-1"
                return Result.success(Unit)
            }
        }
        val vm = SettingsViewModel(
            appContext = context,
            prefsStore = prefsStore,
            tokenStore = tokenStore,
            authRepository = FakeAuthRepository(),
            safetyRepository = FakeSafetyRepository(),
            ownerRepository = moderationRepo
        )
        vm.initOwnerMonitor()
        vm.selectOwnerTab(1)
        vm.suspendOwnerUser("u-1", "Karim", "Confirmed abuse", "rep-1")
        advanceUntilIdle()
        assertTrue(suspendedCalled)
        assertNotNull(vm.uiState.value.ownerNotice)
    }

    @Test
    fun `owner banned phones dto parses and viewmodel supports suspended filter and restore`() = runTest {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val bannedAdapter = moshi.adapter(OwnerBannedPhonesResponseDto::class.java)
        val bannedJson = """
            {
              "pagination": {
                "page": 1,
                "limit": 25,
                "totalCount": 1,
                "hasMore": false
              },
              "bannedPhones": [
                {
                  "banId": "hash-abc",
                  "maskedPhone": "+880••••9999",
                  "reason": "Harassment",
                  "bannedAtMs": 1730000000000,
                  "userId": "u-9",
                  "displayName": "BadUser",
                  "countryIso2": "BD",
                  "accountStatus": "suspended"
                }
              ]
            }
        """.trimIndent()
        val parsedBanned = bannedAdapter.fromJson(bannedJson)
        assertNotNull(parsedBanned)
        assertEquals(1, parsedBanned?.pagination?.totalCount)
        assertEquals("hash-abc", parsedBanned?.bannedPhones?.firstOrNull()?.banId)
        assertEquals("Harassment", parsedBanned?.bannedPhones?.firstOrNull()?.reason)

        val prefsStore = AppPreferencesDataStore(context)
        val tokenStore = object : EncryptedTokenStore(context) {
            private var storedOwnerKey: String? = "secret-owner-key"
            override val sessionFlow: kotlinx.coroutines.flow.Flow<com.mychattingpro.core.security.StoredSession?> =
                kotlinx.coroutines.flow.MutableStateFlow(null)
            override suspend fun saveOwnerKey(ownerKey: String?) { storedOwnerKey = ownerKey }
            override suspend fun getOwnerKey(): String? = storedOwnerKey
        }

        var unbanCalled = false
        var lastStatusFilter = "all"
        val repo = object : OwnerRepository {
            override suspend fun fetchOwnerActivity(ownerKey: String, query: String, page: Int, limit: Int) =
                fetchOwnerActivityFiltered(ownerKey, query, "all", page, limit)

            override suspend fun fetchOwnerActivityFiltered(
                ownerKey: String,
                query: String,
                status: String,
                page: Int,
                limit: Int
            ): Result<OwnerActivitySnapshot> {
                lastStatusFilter = status
                return Result.success(
                    OwnerActivitySnapshot(
                        summary = OwnerActivitySummary(2, 0, 1, 0, 1000L, suspendedUsersCount = if (unbanCalled) 0 else 1),
                        users = if (status == "suspended" && !unbanCalled) {
                            listOf(sampleTrackedUser("u-9", "BadUser").copy(accountStatus = "suspended", banReason = "Harassment"))
                        } else {
                            emptyList()
                        }
                    )
                )
            }

            override suspend fun fetchBannedPhones(
                ownerKey: String,
                query: String,
                page: Int,
                limit: Int
            ): Result<OwnerBannedPhonesSnapshot> {
                return Result.success(
                    OwnerBannedPhonesSnapshot(
                        bannedPhones = if (unbanCalled) {
                            emptyList()
                        } else {
                            listOf(
                                OwnerBannedPhoneItem(
                                    banId = "hash-abc",
                                    maskedPhone = "+880••••9999",
                                    reason = "Harassment",
                                    bannedAtMs = 1730000000000L,
                                    userId = "u-9",
                                    displayName = "BadUser",
                                    countryIso2 = "BD",
                                    accountStatus = "suspended"
                                )
                            )
                        },
                        page = 1,
                        totalCount = if (unbanCalled) 0 else 1,
                        hasMore = false
                    )
                )
            }

            override suspend fun unbanPhone(ownerKey: String, banId: String?, userId: String?): Result<Unit> {
                unbanCalled = banId == "hash-abc" && userId == "u-9"
                return Result.success(Unit)
            }
        }

        val vm = SettingsViewModel(
            appContext = context,
            prefsStore = prefsStore,
            tokenStore = tokenStore,
            authRepository = FakeAuthRepository(),
            safetyRepository = FakeSafetyRepository(),
            ownerRepository = repo
        )
        vm.openSuspendedMonitor()
        advanceUntilIdle()
        assertEquals("suspended", lastStatusFilter)
        assertEquals("suspended", vm.uiState.value.ownerUsersFilter)
        assertEquals(1, vm.uiState.value.ownerBannedPhonesSnapshot?.bannedPhones?.size)

        vm.unbanOwnerPhone("hash-abc", "u-9", "BadUser")
        advanceUntilIdle()
        assertTrue(unbanCalled)
        assertEquals(0, vm.uiState.value.ownerBannedPhonesSnapshot?.bannedPhones?.size)
        assertNotNull(vm.uiState.value.ownerNotice)
    }

    @Test
    fun `account warning posts notification to moderation channel on notification bar`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifManager = AppNotificationManager(context)
        notifManager.createChannels(AppLanguage.BENGALI)
        notifManager.showSecurityAlertNotification(
            title = "Account Warning",
            body = "Please respect community rules",
            alertType = "account_warning",
            prefs = AppPreferences(language = AppLanguage.BENGALI),
            eventId = "warn-notif-test-1",
            isAppForeground = false
        )

        val sysNm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted = Shadows.shadowOf(sysNm).allNotifications
        assertTrue(posted.any { it.channelId == AppNotificationManager.CHANNEL_MODERATION })
    }

    @Test
    fun `room cache stores conversations and messages cleanly and respects delete`() = runTest {
        val convDao = db.conversationDao()
        val msgDao = db.messageDao()

        convDao.upsert(
            ConversationEntity(
                id = "conv-1",
                type = "direct",
                peerUserId = "u-2",
                peerDisplayName = "Rahim",
                peerAvatarMediaId = null,
                peerAbout = "Available",
                peerIsOnline = true,
                peerLastSeenMs = 1000L,
                isBlockedByMe = false,
                hasBlockedMe = false,
                lastMessageId = "m-1",
                lastMessagePreview = "Hello",
                lastMessageType = "text",
                lastMessageSenderId = "u-1",
                lastMessageAtMs = 2000L,
                unreadCount = 0,
                updatedAtMs = 2000L
            )
        )

        msgDao.upsert(
            MessageEntity(
                id = "m-1",
                conversationId = "conv-1",
                senderId = "u-1",
                clientMessageId = "c-1",
                messageType = "text",
                bodyText = "Hello Supabase + Cloudflare",
                mediaId = null,
                mediaCategory = null,
                mediaFilename = null,
                mediaMimeType = null,
                mediaSizeBytes = null,
                mediaDurationMs = null,
                localStatus = "SENT",
                localUri = null,
                uploadProgress = null,
                deletedForAllAtMs = null,
                createdAtMs = 2000L,
                deliveredAtMs = null,
                readAtMs = null
            )
        )

        assertEquals(1, convDao.observeConversations().first().size)
        assertEquals("Hello Supabase + Cloudflare", msgDao.observeMessages("conv-1").first().first().bodyText)

        msgDao.markDeletedForAll("m-1", 3000L)
        val deleted = msgDao.observeMessages("conv-1").first().first()
        assertEquals(3000L, deleted.deletedForAllAtMs)
        assertNull(deleted.bodyText)
    }

    private fun sampleTrackedUser(id: String, name: String) = OwnerTrackedUser(
        userId = id,
        displayName = name,
        countryIso2 = "BD",
        maskedPhone = "+880••••1234",
        isOnline = true,
        lastSeenMs = 1000L,
        createdAtMs = 500L,
        latestDeviceName = "Android Device",
        latestPlatform = "android",
        latestAppVersion = "1.0.0",
        activeSessionCount = 1
    )

    private class FakeAuthRepository : AuthRepository {
        override suspend fun checkPhoneAvailable(phoneE164: String): Result<Boolean> =
            Result.success(true)

        override suspend fun register(
            phoneE164: String,
            country: Country,
            pin: String,
            confirmPin: String,
            displayName: String
        ): Result<UserProfile> = Result.failure(UnsupportedOperationException())

        override suspend fun login(phoneE164: String, pin: String): Result<UserProfile> =
            Result.failure(UnsupportedOperationException())

        override suspend fun logout(): Result<Unit> = Result.success(Unit)
        override suspend fun logoutAllDevices(keepCurrent: Boolean): Result<Unit> = Result.success(Unit)
        override suspend fun changeLoginPin(currentPin: String, newPin: String, confirmNewPin: String): Result<Unit> = Result.success(Unit)
        override suspend fun generateRecoveryCode(currentPin: String): Result<String> = Result.success("ABCD-EFGH-IJKL")
        override suspend fun resetLoginPinWithRecoveryCode(
            phoneE164: String,
            recoveryCode: String,
            newPin: String,
            confirmNewPin: String
        ): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun deleteAccount(pin: String, confirmText: String): Result<String> = Result.success("deleted")
        override suspend fun getActiveSessions(): Result<List<ActiveDeviceSession>> = Result.success(emptyList())
        override suspend fun revokeSession(sessionId: String): Result<Unit> = Result.success(Unit)
        override suspend fun syncNotificationEndpoint(): Result<Unit> = Result.success(Unit)
    }

    private class FakeSafetyRepository : SafetyRepository {
        override suspend fun getBlockedUsers(): Result<List<BlockedUser>> = Result.success(emptyList())
        override suspend fun blockUser(targetUserId: String): Result<Unit> = Result.success(Unit)
        override suspend fun unblockUser(targetUserId: String): Result<Unit> = Result.success(Unit)
        override suspend fun report(
            targetUserId: String,
            messageId: String?,
            reason: String,
            details: String?
        ): Result<Unit> = Result.success(Unit)
    }
}
