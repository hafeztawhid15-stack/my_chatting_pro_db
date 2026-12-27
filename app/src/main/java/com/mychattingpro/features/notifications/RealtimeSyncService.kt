package com.mychattingpro.features.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.mychattingpro.MyChattingProApp
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.security.SafeLogger

/**
 * Lightweight ForegroundService (remoteMessaging on Android 14+) maintaining an authenticated
 * Cloudflare Durable Object WebSocket so incoming calls, messages, and online status work
 * while the user is connected to the internet — without WakeLock or 4-minute AlarmManager loops.
 */
class RealtimeSyncService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? MyChattingProApp ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            val lang = app.container.prefsStore.latestLanguage
            val lCtx = LocaleManager.localizedContext(this, lang)
            app.container.notificationManager.createChannels(lang)

            val notification = NotificationCompat.Builder(this, AppNotificationManager.CHANNEL_SYNC)
                .setSmallIcon(R.drawable.ic_notif_chat)
                .setContentTitle(lCtx.getString(R.string.app_name))
                .setContentText(lCtx.getString(R.string.notif_sync_running))
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()

            val fgType = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                else -> 0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }.onFailure { err ->
            SafeLogger.w("RealtimeSyncService", "Failed to enter foreground: ${err.javaClass.simpleName}")
            stopSelf()
        }.isSuccess

        if (!started) {
            return START_NOT_STICKY
        }

        val session = app.container.tokenStore.currentSessionOrNull()
        if (session != null) {
            app.container.networkModule.realtimeSocketManager.start()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1042

        fun start(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                val intent = Intent(appCtx, RealtimeSyncService::class.java)
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                SafeLogger.w("RealtimeSyncService", "Cannot start foreground service: ${err.javaClass.simpleName}")
                BackgroundSyncJobService.schedule(appCtx)
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            BootAndSyncReceiver.cancelRestart(appCtx)
            runCatching {
                appCtx.stopService(Intent(appCtx, RealtimeSyncService::class.java))
            }
        }

        // Kept as no-ops so any existing call sites remain source-compatible without waking the CPU
        fun scheduleKeepaliveAlarm(context: Context) = Unit
        fun cancelKeepaliveAlarm(context: Context) = Unit
    }
}
