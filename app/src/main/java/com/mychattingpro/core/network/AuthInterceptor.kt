package com.mychattingpro.core.network

import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.core.security.PrivateChatLockManager
import com.squareup.moshi.Moshi
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

class AuthInterceptor(
    private val tokenStore: EncryptedTokenStore,
    private val privateChatLockManager: PrivateChatLockManager? = null,
    private val allowedApiHost: String? = null,
    private val onMaintenanceMode: (() -> Unit)? = null
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (!allowedApiHost.isNullOrBlank() &&
            !original.url.host.equals(allowedApiHost, ignoreCase = true)
        ) {
            return chain.proceed(original)
        }
        val path = original.url.encodedPath
        if (path.endsWith("/v1/auth/login") ||
            path.endsWith("/v1/auth/register") ||
            path.endsWith("/v1/auth/refresh")
        ) {
            return chain.proceed(original)
        }

        val token = tokenStore.currentSessionOrNull()?.accessToken
            ?: runBlocking { tokenStore.getSession()?.accessToken }
        val builder = original.newBuilder()
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        val needsPrivateUnlock = path.contains("/v1/private-chat/") || path.contains("/v1/media/")
        if (needsPrivateUnlock && !path.contains("/v1/private-chat/pin/")) {
            val unlockToken = privateChatLockManager?.currentTokenOrNull()
            if (!unlockToken.isNullOrBlank()) {
                builder.header("X-Private-Unlock-Token", unlockToken)
            }
        }
        val response = chain.proceed(builder.build())
        if (response.code == 403 && path.contains("/v1/private-chat/")) {
            val peek = runCatching { response.peekBody(512).string() }.getOrNull()
            if (peek?.contains("private_chat_locked") == true) {
                privateChatLockManager?.lock()
            }
        } else if (response.code == 503 && !path.contains("/v1/owner/") && !path.contains("/v1/auth/")) {
            val peek = runCatching { response.peekBody(512).string() }.getOrNull()
            if (peek?.contains("maintenance_mode") == true) {
                onMaintenanceMode?.invoke()
            }
        }
        return response
    }
}

class TokenAuthenticator(
    private val refreshCoordinator: SessionRefreshCoordinator,
    private val allowedApiHost: String? = null
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (!allowedApiHost.isNullOrBlank() &&
            !response.request.url.host.equals(allowedApiHost, ignoreCase = true)
        ) {
            return null
        }
        if (responseCount(response) >= 2) return null
        val path = response.request.url.encodedPath
        if (path.endsWith("/v1/auth/refresh") || path.endsWith("/v1/auth/login")) return null

        val requestAuth = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
        return when (val result = refreshCoordinator.refreshSync(attemptedAccessToken = requestAuth)) {
            is RefreshSessionResult.Success -> response.request.newBuilder()
                .header("Authorization", "Bearer ${result.accessToken}")
                .build()
            RefreshSessionResult.SessionRevoked,
            RefreshSessionResult.TransientFailure -> null
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
