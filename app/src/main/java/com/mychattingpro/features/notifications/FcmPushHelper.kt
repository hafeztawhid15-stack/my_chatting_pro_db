package com.mychattingpro.features.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.mychattingpro.core.security.SafeLogger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Optional, crash-safe Firebase Cloud Messaging (FCM) helper.
 *
 * When `app/google-services.json` is NOT yet bundled, every method cleanly returns
 * false / null so the app seamlessly uses its existing WebSocket + JobScheduler sync
 * with zero errors or regressions.
 *
 * The moment the owner drops `google-services.json` into `app/` and rebuilds, FCM
 * activates automatically, registers the device token with the Cloudflare Worker,
 * handles automatic token rotation, and lets the permanent background foreground
 * service step down to save battery.
 */
object FcmPushHelper {
    private const val TAG = "FcmPushHelper"
    private const val PREFS_NAME = "mcp_fcm_cache"
    private const val KEY_CACHED_TOKEN = "cached_fcm_token"
    private const val KEY_REGISTERED_ON_SERVER = "registered_on_server"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * True only when Firebase resources generated from `app/google-services.json`
     * are present in this build.
     */
    fun isConfigured(context: Context): Boolean {
        val appCtx = context.applicationContext
        val resId = appCtx.resources.getIdentifier(
            "google_app_id",
            "string",
            appCtx.packageName
        )
        if (resId == 0) return false
        return runCatching { appCtx.getString(resId).isNotBlank() }.getOrDefault(false)
    }

    /**
     * True when FCM is bundled AND a valid device token has been registered with our backend.
     * Used to safely stand down the permanent background ForegroundService to save battery.
     */
    fun isFcmActive(context: Context): Boolean {
        if (!isConfigured(context)) return false
        val p = prefs(context)
        val token = p.getString(KEY_CACHED_TOKEN, null)
        val registered = p.getBoolean(KEY_REGISTERED_ON_SERVER, false)
        return registered && !token.isNullOrBlank()
    }

    fun cacheToken(context: Context, token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        prefs(context).edit()
            .putString(KEY_CACHED_TOKEN, trimmed)
            .apply()
    }

    fun markRegisteredOnServer(context: Context, registered: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_REGISTERED_ON_SERVER, registered)
            .apply()
    }

    fun getCachedToken(context: Context): String? =
        prefs(context).getString(KEY_CACHED_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun clearCachedToken(context: Context) {
        prefs(context).edit()
            .remove(KEY_CACHED_TOKEN)
            .putBoolean(KEY_REGISTERED_ON_SERVER, false)
            .apply()
    }

    fun ensureInitialized(context: Context): Boolean {
        if (!isConfigured(context)) return false
        val appCtx = context.applicationContext
        return runCatching {
            val initialized = if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(appCtx) != null
            }
            if (initialized) {
                runCatching {
                    FirebaseMessaging.getInstance().isAutoInitEnabled = true
                }
            }
            initialized
        }.onFailure { err ->
            SafeLogger.w(TAG, "FCM init unavailable: ${err.javaClass.simpleName}")
        }.getOrDefault(false)
    }

    suspend fun fetchTokenOrNull(context: Context): String? {
        if (!ensureInitialized(context)) return null
        return runCatching {
            suspendCancellableCoroutine<String?> { cont ->
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        val clean = token?.trim()?.takeIf { it.isNotEmpty() }
                        if (clean != null) {
                            cacheToken(context, clean)
                        }
                        if (cont.isActive) cont.resume(clean)
                    }
                    .addOnFailureListener { err ->
                        SafeLogger.w(TAG, "FCM token fetch failed: ${err.javaClass.simpleName}")
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }.getOrNull()
    }
}
