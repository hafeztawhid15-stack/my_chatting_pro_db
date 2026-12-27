package com.mychattingpro.core.network

import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.core.security.SafeLogger
import com.squareup.moshi.Moshi
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed interface RefreshSessionResult {
    data class Success(val accessToken: String) : RefreshSessionResult
    data object SessionRevoked : RefreshSessionResult
    data object TransientFailure : RefreshSessionResult
}

/**
 * Coordinates all token refresh requests across OkHttp HTTP calls and WebSocket reconnects
 * under a single lock so concurrent 401 responses never race on rotating refresh tokens
 * or clear a valid session on transient errors.
 */
class SessionRefreshCoordinator(
    private val baseUrl: String,
    private val tokenStore: EncryptedTokenStore,
    private val moshi: Moshi
) {
    private val lock = Any()
    private val refreshClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var lastRotatedFromRefreshToken: String? = null

    @Volatile
    private var lastRotatedTokens: Pair<String, String>? = null

    fun refreshSync(
        attemptedAccessToken: String? = null,
        attemptedRefreshToken: String? = null
    ): RefreshSessionResult {
        synchronized(lock) {
            val currentSession = tokenStore.currentSessionOrNull()
                ?: runBlocking { tokenStore.getSession() }
                ?: return RefreshSessionResult.SessionRevoked

            // Another caller already updated the access token
            if (!attemptedAccessToken.isNullOrBlank() && attemptedAccessToken != currentSession.accessToken) {
                return RefreshSessionResult.Success(currentSession.accessToken)
            }

            // Another caller already rotated the refresh token
            if (!attemptedRefreshToken.isNullOrBlank() && attemptedRefreshToken != currentSession.refreshToken) {
                return RefreshSessionResult.Success(currentSession.accessToken)
            }

            // Deduplicate immediate retry using cached rotation output
            if (currentSession.refreshToken == lastRotatedFromRefreshToken) {
                val cachedPair = lastRotatedTokens
                if (cachedPair != null) {
                    runBlocking { tokenStore.updateTokens(cachedPair.first, cachedPair.second) }
                    return RefreshSessionResult.Success(cachedPair.first)
                }
            }

            return executeRefreshCall(currentSession.refreshToken, allowConflictRetry = true)
        }
    }

    private fun executeRefreshCall(
        refreshToken: String,
        allowConflictRetry: Boolean
    ): RefreshSessionResult {
        val reqAdapter = moshi.adapter(RefreshRequestDto::class.java)
        val respAdapter = moshi.adapter(RefreshResponseDto::class.java)
        val bodyJson = reqAdapter.toJson(RefreshRequestDto(refreshToken))
        val refreshReq = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/auth/refresh")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            refreshClient.newCall(refreshReq).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val parsed = runCatching { respAdapter.fromJson(rawBody) }.getOrNull()
                    val access = parsed?.accessToken?.takeIf { it.isNotBlank() }
                    val nextRefresh = parsed?.refreshToken?.takeIf { it.isNotBlank() }
                    if (access == null || nextRefresh == null) {
                        return RefreshSessionResult.TransientFailure
                    }
                    lastRotatedFromRefreshToken = refreshToken
                    lastRotatedTokens = access to nextRefresh
                    runBlocking { tokenStore.updateTokens(access, nextRefresh) }
                    return RefreshSessionResult.Success(access)
                }

                // Re-read current session in case another flow updated it while HTTP request ran
                val latest = tokenStore.currentSessionOrNull()
                    ?: runBlocking { tokenStore.getSession() }
                if (latest != null && latest.refreshToken != refreshToken) {
                    return RefreshSessionResult.Success(latest.accessToken)
                }

                if (resp.code == 409 && allowConflictRetry) {
                    Thread.sleep(250)
                    val reloaded = runBlocking { tokenStore.getSession() }
                    if (reloaded != null && reloaded.refreshToken != refreshToken) {
                        return RefreshSessionResult.Success(reloaded.accessToken)
                    }
                    return RefreshSessionResult.TransientFailure
                }

                if (resp.code == 401 || resp.code == 403) {
                    val code = extractErrorCode(moshi, rawBody)
                    // Only wipe local session if server explicitly confirms this session was revoked or deleted.
                    // Never auto-logout on transient, rate-limit, or stale-race conditions.
                    if (shouldClearSessionOnRefreshError(resp.code, code)) {
                        SafeLogger.w("SessionRefresh", "Server confirmed revocation ($code); clearing session")
                        runBlocking { tokenStore.clearSession() }
                        return RefreshSessionResult.SessionRevoked
                    }
                    SafeLogger.w("SessionRefresh", "Refresh rejected with code=$code; preserving local session")
                    return RefreshSessionResult.TransientFailure
                }

                RefreshSessionResult.TransientFailure
            }
        } catch (e: Exception) {
            SafeLogger.w("SessionRefresh", "Refresh failed transiently: ${e.javaClass.simpleName}")
            RefreshSessionResult.TransientFailure
        }
    }

    private data class RefreshErrorBodyDto(
        val error: String? = null,
        val code: String? = null
    )

    companion object {
        fun extractErrorCode(moshi: Moshi, rawBody: String): String {
            if (rawBody.isBlank()) return ""
            return runCatching {
                val parsed = moshi.adapter(RefreshErrorBodyDto::class.java).fromJson(rawBody)
                parsed?.error?.takeIf { it.isNotBlank() }
                    ?: parsed?.code?.takeIf { it.isNotBlank() }
                    ?: ""
            }.getOrDefault("")
        }

        fun shouldClearSessionOnRefreshError(statusCode: Int, errorCode: String): Boolean {
            if (statusCode != 401 && statusCode != 403) return false
            return errorCode == "session_revoked" || errorCode == "account_not_found"
        }
    }
}
