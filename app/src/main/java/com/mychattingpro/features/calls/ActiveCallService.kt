package com.mychattingpro.features.calls

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.mychattingpro.MainActivity
import com.mychattingpro.MyChattingProApp
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.security.SafeLogger
import com.mychattingpro.features.notifications.AppNotificationManager
import java.lang.ref.WeakReference

interface ActiveCallBridge {
    fun onNotificationToggleMute()
    fun onNotificationToggleSpeaker()
    fun onNotificationEndCall()
}

object ActiveCallController {
    @Volatile
    private var bridgeRef: WeakReference<ActiveCallBridge>? = null

    fun attach(bridge: ActiveCallBridge) {
        bridgeRef = WeakReference(bridge)
    }

    fun detach(bridge: ActiveCallBridge) {
        if (bridgeRef?.get() === bridge) {
            bridgeRef = null
        }
    }

    fun toggleMute() {
        bridgeRef?.get()?.onNotificationToggleMute()
    }

    fun toggleSpeaker() {
        bridgeRef?.get()?.onNotificationToggleSpeaker()
    }

    fun endCall() {
        bridgeRef?.get()?.onNotificationEndCall()
    }
}

/**
 * Foreground service keeping WebRTC audio & video calls alive outside the app
 * (minimized, other apps open, or screen locked) with Mute, Speaker, and End Call controls.
 */
class ActiveCallService : Service() {

    private var currentPeerName: String = ""
    private var currentIsVideo: Boolean = false
    private var currentIsConnected: Boolean = false
    private var currentConnectedAtMs: Long = 0L
    private var currentIsMuted: Boolean = false
    private var currentIsSpeakerOn: Boolean = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? MyChattingProApp ?: run {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                app.container.isCallActive = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                currentIsMuted = !currentIsMuted
                ActiveCallController.toggleMute()
                val notif = buildNotification(app)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                nm?.notify(NOTIFICATION_ID, notif)
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_SPEAKER -> {
                currentIsSpeakerOn = !currentIsSpeakerOn
                ActiveCallController.toggleSpeaker()
                val notif = buildNotification(app)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                nm?.notify(NOTIFICATION_ID, notif)
                return START_NOT_STICKY
            }
            ACTION_END_CALL -> {
                ActiveCallController.endCall()
                app.container.isCallActive = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                currentPeerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { currentPeerName }
                currentIsVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, currentIsVideo) ?: currentIsVideo
                currentIsConnected = intent?.getBooleanExtra(EXTRA_IS_CONNECTED, currentIsConnected) ?: currentIsConnected
                val incomingConnectedAt = intent?.getLongExtra(EXTRA_CONNECTED_AT_MS, 0L) ?: 0L
                if (incomingConnectedAt > 0L) {
                    currentConnectedAtMs = incomingConnectedAt
                } else if (currentIsConnected && currentConnectedAtMs <= 0L) {
                    currentConnectedAtMs = System.currentTimeMillis()
                }
                currentIsMuted = intent?.getBooleanExtra(EXTRA_IS_MUTED, currentIsMuted) ?: currentIsMuted
                currentIsSpeakerOn = intent?.getBooleanExtra(EXTRA_IS_SPEAKER_ON, currentIsSpeakerOn) ?: currentIsSpeakerOn

                app.container.isCallActive = true
                val entered = startCallForeground(app)
                if (!entered) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    private fun startCallForeground(app: MyChattingProApp): Boolean {
        val notification = buildNotification(app)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        val preferredType = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                var type = 0
                if (hasMic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (currentIsVideo && hasCam) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                type
            }
            else -> 0
        }

        val primaryAttempt = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, preferredType)
        }
        if (primaryAttempt.isSuccess) return true

        SafeLogger.w(
            "ActiveCallService",
            "Primary FGS start failed (${primaryAttempt.exceptionOrNull()?.javaClass?.simpleName}); retrying mic-only"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
            val micFallback = runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            }
            if (micFallback.isSuccess) return true
        }
        return false
    }

    private fun buildNotification(app: MyChattingProApp): Notification {
        val lang = app.container.prefsStore.latestLanguage
        val lCtx = LocaleManager.localizedContext(this, lang)
        app.container.notificationManager.createChannels(lang)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_CALL,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = PendingIntent.getService(
            this,
            REQ_TOGGLE_MUTE,
            Intent(this, ActiveCallService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val speakerIntent = PendingIntent.getService(
            this,
            REQ_TOGGLE_SPEAKER,
            Intent(this, ActiveCallService::class.java).apply { action = ACTION_TOGGLE_SPEAKER },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endIntent = PendingIntent.getService(
            this,
            REQ_END_CALL,
            Intent(this, ActiveCallService::class.java).apply { action = ACTION_END_CALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = currentPeerName.ifBlank { lCtx.getString(R.string.app_name) }
        val statusText = when {
            currentIsConnected && currentIsVideo -> lCtx.getString(R.string.notif_ongoing_video_call)
            currentIsConnected -> lCtx.getString(R.string.notif_ongoing_audio_call)
            else -> lCtx.getString(R.string.call_connecting)
        }
        val muteLabel = lCtx.getString(
            if (currentIsMuted) R.string.notif_call_unmute else R.string.call_mute
        )
        val speakerLabel = lCtx.getString(
            if (currentIsSpeakerOn) R.string.notif_call_speaker_off else R.string.call_speaker
        )
        val endLabel = lCtx.getString(R.string.call_end)

        return NotificationCompat.Builder(this, AppNotificationManager.CHANNEL_ONGOING_CALL)
            .setSmallIcon(R.drawable.ic_notif_chat)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .apply {
                if (currentIsConnected && currentConnectedAtMs > 0L) {
                    setUsesChronometer(true)
                    setWhen(currentConnectedAtMs)
                }
            }
            .addAction(0, muteLabel, muteIntent)
            .addAction(0, speakerLabel, speakerIntent)
            .addAction(0, endLabel, endIntent)
            .build()
    }

    override fun onDestroy() {
        (application as? MyChattingProApp)?.container?.isCallActive = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 2048
        private const val REQ_OPEN_CALL = 20481
        private const val REQ_TOGGLE_MUTE = 20482
        private const val REQ_TOGGLE_SPEAKER = 20483
        private const val REQ_END_CALL = 20484

        private const val ACTION_START_OR_UPDATE = "com.mychattingpro.call.ACTION_START_OR_UPDATE"
        private const val ACTION_TOGGLE_MUTE = "com.mychattingpro.call.ACTION_TOGGLE_MUTE"
        private const val ACTION_TOGGLE_SPEAKER = "com.mychattingpro.call.ACTION_TOGGLE_SPEAKER"
        private const val ACTION_END_CALL = "com.mychattingpro.call.ACTION_END_CALL"
        private const val ACTION_STOP = "com.mychattingpro.call.ACTION_STOP"

        private const val EXTRA_PEER_NAME = "extra_peer_name"
        private const val EXTRA_IS_VIDEO = "extra_is_video"
        private const val EXTRA_IS_CONNECTED = "extra_is_connected"
        private const val EXTRA_CONNECTED_AT_MS = "extra_connected_at_ms"
        private const val EXTRA_IS_MUTED = "extra_is_muted"
        private const val EXTRA_IS_SPEAKER_ON = "extra_is_speaker_on"

        fun startOrUpdate(
            context: Context,
            peerName: String,
            isVideo: Boolean,
            isConnected: Boolean,
            connectedAtMs: Long,
            isMuted: Boolean,
            isSpeakerOn: Boolean
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, ActiveCallService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_PEER_NAME, peerName)
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_IS_CONNECTED, isConnected)
                putExtra(EXTRA_CONNECTED_AT_MS, connectedAtMs)
                putExtra(EXTRA_IS_MUTED, isMuted)
                putExtra(EXTRA_IS_SPEAKER_ON, isSpeakerOn)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                SafeLogger.w("ActiveCallService", "startOrUpdate failed: ${err.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            (appCtx as? MyChattingProApp)?.container?.isCallActive = false
            runCatching {
                appCtx.stopService(Intent(appCtx, ActiveCallService::class.java))
            }
        }
    }
}
