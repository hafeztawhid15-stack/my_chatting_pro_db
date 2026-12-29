package com.mychattingpro.features.notifications

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.R
import com.mychattingpro.MyChattingProApp
import com.mychattingpro.core.localization.LocaleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Native JobScheduler periodic sync & offline retry worker without external background libraries or Firebase.
 */
class BackgroundSyncJobService : JobService() {

    private var jobScope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? MyChattingProApp ?: return false
        jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        jobScope?.launch {
            try {
                val container = app.container
                val session = container.tokenStore.currentSessionOrNull() ?: container.tokenStore.getSession()
                if (session != null) {
                    val prefs = container.prefsStore.current()
                    val socketManager = container.networkModule.realtimeSocketManager
                    val fcmConfigured = FcmPushHelper.isConfigured(applicationContext)
                    if (fcmConfigured && !FcmPushHelper.isFcmActive(applicationContext)) {
                        runCatching { container.authRepository.syncNotificationEndpoint() }
                    }
                    if (prefs.backgroundSyncEnabled &&
                        prefs.notificationsEnabled &&
                        !socketManager.isConnected() &&
                        !fcmConfigured
                    ) {
                        RealtimeSyncService.start(applicationContext)
                    } else if (fcmConfigured) {
                        RealtimeSyncService.stop(applicationContext)
                    }
                    runCatching { container.messageRepository.retryAllPendingMessages() }
                    val refreshed = if (!socketManager.isConnected() || container.isAppInForeground) {
                        runCatching { container.chatRepository.refreshConversations() }.isSuccess
                    } else {
                        false
                    }
                    val refreshedCalls = if (!socketManager.isConnected()) {
                        runCatching { container.callRepository.refreshCallHistory() }.getOrNull()
                    } else {
                        null
                    }
                    runCatching { container.refreshSecurityAlertsAndNotify() }

                    // Notify missed unread messages if background sync caught messages while WebSocket was dormant
                    if (refreshed && prefs.notificationsEnabled && !container.isAppInForeground) {
                        runCatching {
                            val localizedCtx = LocaleManager.localizedContext(applicationContext, prefs.language)
                            val conversations = container.database.conversationDao().observeConversations().first()
                            val now = System.currentTimeMillis()
                            conversations.forEach { conv ->
                                val isMuted = conv.mutedUntilMs != null && conv.mutedUntilMs > now
                                val lastMsgId = conv.lastMessageId
                                if (!conv.isBlockedByMe &&
                                    !conv.hasBlockedMe &&
                                    !isMuted &&
                                    conv.unreadCount > 0 &&
                                    lastMsgId != null &&
                                    conv.lastMessageSenderId != session.userId &&
                                    conv.id != container.activeConversationId
                                ) {
                                    val msgType = conv.lastMessageType?.lowercase()
                                    val rawPreview = conv.lastMessagePreview?.takeIf { it.isNotBlank() }
                                    val preview = when {
                                        rawPreview == "Message deleted" -> localizedCtx.getString(R.string.msg_deleted_placeholder)
                                        rawPreview == "Photo" && msgType == "image" -> localizedCtx.getString(R.string.reply_quoted_photo)
                                        rawPreview == "Video" && msgType == "video" -> localizedCtx.getString(R.string.reply_quoted_video)
                                        rawPreview == "Voice message" && msgType == "voice" -> localizedCtx.getString(R.string.reply_quoted_voice)
                                        rawPreview == "Audio file" && msgType == "audio" -> localizedCtx.getString(R.string.reply_quoted_audio)
                                        rawPreview == "Document / File" && msgType == "file" -> localizedCtx.getString(R.string.reply_quoted_file)
                                        rawPreview != null -> rawPreview
                                        else -> when (msgType) {
                                            "image" -> localizedCtx.getString(R.string.reply_quoted_photo)
                                            "video" -> localizedCtx.getString(R.string.reply_quoted_video)
                                            "voice" -> localizedCtx.getString(R.string.reply_quoted_voice)
                                            "audio" -> localizedCtx.getString(R.string.reply_quoted_audio)
                                            "file" -> localizedCtx.getString(R.string.reply_quoted_file)
                                            else -> localizedCtx.getString(R.string.notif_new_message_body)
                                        }
                                    }
                                    container.notificationManager.showNewMessageNotification(
                                        senderName = conv.peerDisplayName.ifBlank { localizedCtx.getString(R.string.app_name) },
                                        conversationId = conv.id,
                                        previewText = preview,
                                        prefs = prefs,
                                        mutedUntilMs = conv.mutedUntilMs,
                                        customSoundUri = conv.customSoundUri,
                                        eventId = lastMsgId,
                                        isAppForeground = false
                                    )
                                }
                            }
                        }
                    }

                    // Surface missed incoming calls if the call ended while the phone was asleep or offline
                    if (prefs.notificationsEnabled &&
                        prefs.missedCallNotificationsEnabled &&
                        !container.isAppInForeground
                    ) {
                        val calls = refreshedCalls?.getOrNull().orEmpty()
                        val cutoff = System.currentTimeMillis() - 10L * 60L * 1000L
                        calls.filter { call ->
                            call.status.equals("missed", ignoreCase = true) &&
                                call.direction.equals("incoming", ignoreCase = true) &&
                                call.startedAtMs >= cutoff
                        }.take(3).forEach { call ->
                            container.notificationManager.showMissedCallNotification(
                                callId = call.callId,
                                callerName = call.peerDisplayName,
                                prefs = prefs
                            )
                        }
                    }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        jobScope?.cancel()
        jobScope = null
        return true
    }

    companion object {
        private const val JOB_ID = 4401
        private const val JOB_ID_IMMEDIATE = 4402

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val existing = scheduler.getPendingJob(JOB_ID)
            if (existing != null) return
            val component = ComponentName(context, BackgroundSyncJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(30 * 60 * 1000L)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(info) }
        }

        fun scheduleImmediateCheck(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, BackgroundSyncJobService::class.java)
            val info = JobInfo.Builder(JOB_ID_IMMEDIATE, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(400L)
                .setOverrideDeadline(5_000L)
                .build()
            runCatching { scheduler.schedule(info) }
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            runCatching {
                scheduler.cancel(JOB_ID)
                scheduler.cancel(JOB_ID_IMMEDIATE)
            }
        }
    }
}
