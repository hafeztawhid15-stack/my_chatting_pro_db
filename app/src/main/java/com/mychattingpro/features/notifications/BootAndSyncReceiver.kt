package com.mychattingpro.features.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mychattingpro.MyChattingProApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootAndSyncReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != ACTION_QUICKBOOT_POWERON &&
            action != ACTION_HTC_QUICKBOOT &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val appCtx = context.applicationContext
        val app = appCtx as? MyChattingProApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = app.container
                val session = container.tokenStore.currentSessionOrNull() ?: container.tokenStore.getSession()
                if (session != null) {
                    val prefs = container.prefsStore.current()
                    BackgroundSyncJobService.schedule(appCtx)
                    val fcmConfigured = FcmPushHelper.isConfigured(appCtx)
                    if (fcmConfigured) {
                        runCatching { container.authRepository.syncNotificationEndpoint() }
                    }
                    if (prefs.backgroundSyncEnabled &&
                        prefs.notificationsEnabled &&
                        !fcmConfigured
                    ) {
                        RealtimeSyncService.start(appCtx)
                    } else if (fcmConfigured) {
                        RealtimeSyncService.stop(appCtx)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT = "com.htc.intent.action.QUICKBOOT_POWERON"
        const val ACTION_RESTART_REALTIME_SYNC = "com.mychattingpro.action.RESTART_REALTIME_SYNC"
        const val ACTION_KEEPALIVE_SYNC = "com.mychattingpro.action.KEEPALIVE_REALTIME_SYNC"
        private const val RESTART_REQUEST_CODE = 4410

        fun cancelRestart(context: Context) {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                val intent = Intent(appCtx, BootAndSyncReceiver::class.java).apply {
                    action = ACTION_RESTART_REALTIME_SYNC
                }
                val pi = PendingIntent.getBroadcast(
                    appCtx,
                    RESTART_REQUEST_CODE,
                    intent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pi != null) {
                    alarmManager.cancel(pi)
                    pi.cancel()
                }
            }
        }
    }
}
