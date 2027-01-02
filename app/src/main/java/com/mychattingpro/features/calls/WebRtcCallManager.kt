package com.mychattingpro.features.calls

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.mychattingpro.core.network.RealtimeSocketManager
import com.mychattingpro.core.security.SafeLogger
import com.mychattingpro.domain.models.IceServerConfig
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.Priority
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

enum class WebRtcConnectionStage {
    IDLE, CALLING, RINGING, CONNECTING, CONNECTED, RECONNECTING, ENDED, FAILED
}

enum class NetworkQualityTier {
    GOOD, FAIR, LOW
}

object IceServerSanitizer {
    val DEFAULT_STUN_URLS = listOf(
        "stun:stun.cloudflare.com:3478",
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
        "stun:stun2.l.google.com:19302"
    )

    private val validSchemeRegex = Regex("^(stuns?|turns?):[^\\s]+$", RegexOption.IGNORE_CASE)
    private val otherSchemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val hostPortRegex = Regex("^[a-zA-Z0-9.-]+(:\\d{1,5})?(\\?transport=(udp|tcp))?$", RegexOption.IGNORE_CASE)

    fun normalizeIceUrl(raw: String): String? {
        val cleaned = raw.trim().trim('"', '\'', '[', ']', ',', ';')
        if (cleaned.isEmpty()) return null
        if (validSchemeRegex.matches(cleaned)) return cleaned
        if (otherSchemeRegex.matches(cleaned)) return null
        if (hostPortRegex.matches(cleaned)) {
            val prefix = if (Regex(":443(\\?|$)").containsMatchIn(cleaned)) "turns:" else "turn:"
            return "$prefix$cleaned"
        }
        return null
    }

    fun sanitize(configs: List<IceServerConfig>): List<IceServerConfig> {
        val stunUrls = linkedSetOf<String>()
        val turnConfigs = mutableListOf<IceServerConfig>()

        for (cfg in configs) {
            val expanded = cfg.urls
                .flatMap {
                    it.replace("[", " ")
                        .replace("]", " ")
                        .replace("\"", " ")
                        .replace("'", " ")
                        .split(Regex("[\\s,;]+"))
                }
                .mapNotNull(::normalizeIceUrl)
                .distinct()
            if (expanded.isEmpty()) continue

            val user = cfg.username?.trim()?.takeIf { it.isNotEmpty() }
            val cred = cfg.credential?.trim()?.takeIf { it.isNotEmpty() }
            val hasTurn = expanded.any {
                it.startsWith("turn:", ignoreCase = true) || it.startsWith("turns:", ignoreCase = true)
            }

            if (hasTurn || (user != null && cred != null)) {
                turnConfigs += IceServerConfig(
                    urls = expanded,
                    username = user,
                    credential = cred
                )
            } else {
                stunUrls.addAll(expanded)
            }
        }

        stunUrls.addAll(DEFAULT_STUN_URLS)
        return listOf(IceServerConfig(urls = stunUrls.toList())) + turnConfigs
    }
}

/**
 * Genuine WebRTC Audio & Video Call Engine powered by Stream WebRTC Android (`org.webrtc.*`)
 * and Cloudflare Durable Objects WebSocket + HTTP fallback signaling.
 */
open class WebRtcCallManager(
    private val context: Context,
    private val socketManager: RealtimeSocketManager
) {
    val eglBase: EglBase by lazy { EglBase.create() }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rtcExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "MCPWebRtcThread").apply { isDaemon = true }
    }
    private val sessionGen = AtomicLong(0L)

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var localSink: VideoSink? = null
    private var remoteSink: VideoSink? = null
    private val videoEffectsProcessor = VideoCallEffectsProcessor()

    private var currentCallId: String = ""
    private var currentConversationId: String = ""
    private var currentPeerUserId: String = ""
    private var isVideoCall: Boolean = false

    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private var hasRemoteDescription = false
    private var hasConnectedInSession = false
    private var isSpeakerPreferred = false
    @Volatile
    private var offerCreationInFlight = false
    private var lastAppliedRemoteOfferSdp: String? = null
    private var lastSentLocalAnswerSdp: String? = null
    @Volatile
    private var customSignalEmitter: ((type: String, payload: JSONObject) -> Unit)? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var wifiLock: WifiManager.WifiLock? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var isConstrainedNetwork: Boolean = false
    @Volatile
    private var currentQualityTier: NetworkQualityTier = NetworkQualityTier.GOOD
    private var adaptiveStatsActive = false
    private var adaptiveStatsSessionGen = -1L
    private var consecutiveGoodSamples = 0
    private var prevPacketsLost = -1L
    private var prevPacketsReceived = -1L
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { }

    private val statsPollRunnable = object : Runnable {
        override fun run() {
            if (!adaptiveStatsActive || adaptiveStatsSessionGen != sessionGen.get()) return
            val gen = adaptiveStatsSessionGen
            rtcExecutor.execute {
                if (!adaptiveStatsActive || gen != sessionGen.get()) return@execute
                val pc = peerConnection ?: return@execute
                runCatching {
                    pc.getStats { report ->
                        if (!adaptiveStatsActive || gen != sessionGen.get()) return@getStats
                        rtcExecutor.execute {
                            if (!adaptiveStatsActive || gen != sessionGen.get()) return@execute
                            handleAdaptiveStatsReport(report)
                        }
                    }
                }
            }
            mainHandler.postDelayed(this, STATS_POLL_INTERVAL_MS)
        }
    }

    open fun setSignalEmitter(emitter: ((type: String, payload: JSONObject) -> Unit)?) {
        customSignalEmitter = emitter
    }

    private fun emitSignal(type: String, payload: JSONObject) {
        val emitter = customSignalEmitter
        if (emitter != null) {
            emitter(type, payload)
        } else {
            socketManager.sendSignaling(type, payload)
        }
    }

    open fun attachVideoSinks(local: VideoSink?, remote: VideoSink?) {
        mainHandler.post {
            localSink?.let { old -> runCatching { localVideoTrack?.removeSink(old) } }
            remoteSink?.let { old -> runCatching { remoteVideoTrack?.removeSink(old) } }
            localSink = local
            remoteSink = remote
            local?.let { runCatching { localVideoTrack?.addSink(it) } }
            remote?.let { runCatching { remoteVideoTrack?.addSink(it) } }
        }
    }

    open fun preWarmFactory() {
        if (factory != null) return
        rtcExecutor.execute {
            runCatching { ensureFactoryInitialized() }
        }
    }

    open suspend fun startSessionAsync(
        callId: String,
        conversationId: String,
        peerUserId: String,
        isVideo: Boolean,
        iceServers: List<IceServerConfig>,
        onStageChanged: (WebRtcConnectionStage) -> Unit
    ): Boolean = suspendCancellableCoroutine { cont ->
        val gen = beginSessionSetup(callId, conversationId, peerUserId, isVideo)
        try {
            acquireCallLocks()
            requestCallAudioFocus()
            configureAudioRouting(speakerOn = isVideo)

            rtcExecutor.execute {
                val ok = runCatching {
                    initializePeerConnectionInternal(
                        gen = gen,
                        callId = callId,
                        conversationId = conversationId,
                        peerUserId = peerUserId,
                        isVideo = isVideo,
                        iceServers = iceServers,
                        onStageChanged = onStageChanged
                    )
                }.getOrElse { t ->
                    SafeLogger.e("WebRTC", "startSessionAsync failed", t.javaClass.simpleName)
                    false
                }
                if (!ok && gen == sessionGen.get()) {
                    endSession()
                }
                if (cont.isActive) {
                    cont.resume(ok)
                }
            }
        } catch (t: Throwable) {
            SafeLogger.e("WebRTC", "startSessionAsync dispatch failed", t.javaClass.simpleName)
            endSession()
            if (cont.isActive) {
                cont.resume(false)
            }
        }
    }

    open fun startSession(
        callId: String,
        conversationId: String,
        peerUserId: String,
        isVideo: Boolean,
        iceServers: List<IceServerConfig>,
        onStageChanged: (WebRtcConnectionStage) -> Unit
    ): Boolean {
        val gen = beginSessionSetup(callId, conversationId, peerUserId, isVideo)
        return try {
            acquireCallLocks()
            requestCallAudioFocus()
            configureAudioRouting(speakerOn = isVideo)

            val task = rtcExecutor.submit<Boolean> {
                initializePeerConnectionInternal(
                    gen = gen,
                    callId = callId,
                    conversationId = conversationId,
                    peerUserId = peerUserId,
                    isVideo = isVideo,
                    iceServers = iceServers,
                    onStageChanged = onStageChanged
                )
            }
            val ok = task.get()
            if (!ok) {
                endSession()
            }
            ok
        } catch (t: Throwable) {
            SafeLogger.e("WebRTC", "startSession failed", t.javaClass.simpleName)
            endSession()
            false
        }
    }

    private fun beginSessionSetup(
        callId: String,
        conversationId: String,
        peerUserId: String,
        isVideo: Boolean
    ): Long {
        val gen = sessionGen.incrementAndGet()
        currentCallId = callId
        currentConversationId = conversationId
        currentPeerUserId = peerUserId
        isVideoCall = isVideo
        isSpeakerPreferred = isVideo
        hasRemoteDescription = false
        hasConnectedInSession = false
        offerCreationInFlight = false
        lastAppliedRemoteOfferSdp = null
        lastSentLocalAnswerSdp = null

        synchronized(pendingIceCandidates) {
            pendingIceCandidates.clear()
        }
        return gen
    }

    private fun initializePeerConnectionInternal(
        gen: Long,
        callId: String,
        conversationId: String,
        peerUserId: String,
        isVideo: Boolean,
        iceServers: List<IceServerConfig>,
        onStageChanged: (WebRtcConnectionStage) -> Unit
    ): Boolean {
        if (gen != sessionGen.get()) return false
        internalCleanupPeerResources()
        ensureFactoryInitialized()

        val sanitizedConfigs = IceServerSanitizer.sanitize(iceServers)
        val rtcIceServers = sanitizedConfigs.mapNotNull { cfg ->
            runCatching {
                val builder = PeerConnection.IceServer.builder(cfg.urls)
                if (!cfg.username.isNullOrBlank() && !cfg.credential.isNullOrBlank()) {
                    builder.setUsername(cfg.username).setPassword(cfg.credential)
                }
                builder.createIceServer()
            }.getOrElse { err ->
                SafeLogger.w("WebRTC", "Skipping invalid ICE server config: ${err.javaClass.simpleName}")
                null
            }
        }.ifEmpty {
            IceServerSanitizer.DEFAULT_STUN_URLS.mapNotNull { stunUrl ->
                runCatching { PeerConnection.IceServer.builder(stunUrl).createIceServer() }.getOrNull()
            }
        }

        val rtcConfig = PeerConnection.RTCConfiguration(rtcIceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            // Pre-gather a few STUN/TURN candidates immediately for faster worldwide connection.
            iceCandidatePoolSize = 4
        }

        val createdPc = factory?.createPeerConnection(
            rtcConfig,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    if (gen != sessionGen.get()) return
                    val payload = JSONObject().apply {
                        put("callId", callId)
                        put("conversationId", conversationId)
                        put("targetUserId", peerUserId)
                        put("sdpMid", candidate.sdpMid ?: "")
                        put("sdpMLineIndex", candidate.sdpMLineIndex)
                        put("candidate", candidate.sdp)
                    }
                    emitSignal("call.ice", payload)
                }

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                    if (gen != sessionGen.get()) return
                    SafeLogger.d("WebRTC", "ICE state=$state")
                    when (state) {
                        PeerConnection.IceConnectionState.CHECKING -> {
                            if (!hasConnectedInSession) {
                                onStageChanged(WebRtcConnectionStage.CONNECTING)
                            }
                        }
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            hasConnectedInSession = true
                            startAdaptiveStatsMonitor(gen)
                            configureAudioRouting(speakerOn = isSpeakerPreferred)
                            onStageChanged(WebRtcConnectionStage.CONNECTED)
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            if (hasConnectedInSession) {
                                applyQualityTierOnExecutor(NetworkQualityTier.LOW)
                                onStageChanged(WebRtcConnectionStage.RECONNECTING)
                            }
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            stopAdaptiveStatsMonitor()
                            onStageChanged(WebRtcConnectionStage.FAILED)
                        }
                        PeerConnection.IceConnectionState.CLOSED -> {
                            stopAdaptiveStatsMonitor()
                            onStageChanged(WebRtcConnectionStage.ENDED)
                        }
                        else -> Unit
                    }
                }

                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                    if (gen != sessionGen.get()) return
                    SafeLogger.d("WebRTC", "PeerConnection state=$newState")
                    when (newState) {
                        PeerConnection.PeerConnectionState.CONNECTING -> {
                            if (!hasConnectedInSession) {
                                onStageChanged(WebRtcConnectionStage.CONNECTING)
                            }
                        }
                        PeerConnection.PeerConnectionState.CONNECTED -> {
                            hasConnectedInSession = true
                            startAdaptiveStatsMonitor(gen)
                            configureAudioRouting(speakerOn = isSpeakerPreferred)
                            onStageChanged(WebRtcConnectionStage.CONNECTED)
                        }
                        PeerConnection.PeerConnectionState.DISCONNECTED -> {
                            if (hasConnectedInSession) {
                                applyQualityTierOnExecutor(NetworkQualityTier.LOW)
                                onStageChanged(WebRtcConnectionStage.RECONNECTING)
                            }
                        }
                        PeerConnection.PeerConnectionState.FAILED -> {
                            stopAdaptiveStatsMonitor()
                            onStageChanged(WebRtcConnectionStage.FAILED)
                        }
                        PeerConnection.PeerConnectionState.CLOSED -> {
                            stopAdaptiveStatsMonitor()
                            onStageChanged(WebRtcConnectionStage.ENDED)
                        }
                        else -> Unit
                    }
                }

                override fun onTrack(transceiver: org.webrtc.RtpTransceiver?) {
                    if (gen != sessionGen.get()) return
                    val track = transceiver?.receiver?.track()
                    when (track) {
                        is AudioTrack -> runCatching {
                            track.setEnabled(true)
                            track.setVolume(1.0)
                        }
                        is VideoTrack -> bindRemoteVideoTrack(track)
                    }
                }

                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    if (gen != sessionGen.get()) return
                    val track = receiver?.track()
                    when (track) {
                        is AudioTrack -> runCatching {
                            track.setEnabled(true)
                            track.setVolume(1.0)
                        }
                        is VideoTrack -> bindRemoteVideoTrack(track)
                    }
                }

                override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
                override fun onIceConnectionReceivingChange(p0: Boolean) {}
                override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
                override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
                override fun onAddStream(p0: MediaStream?) {}
                override fun onRemoveStream(p0: MediaStream?) {}
                override fun onDataChannel(p0: DataChannel?) {}
                override fun onRenegotiationNeeded() {}
            }
        )
        if (createdPc == null) {
            SafeLogger.e("WebRTC", "createPeerConnection returned null")
            return false
        }
        peerConnection = createdPc
        setupLocalMediaTracks(isVideo)
        return true
    }

    private fun bindRemoteVideoTrack(track: VideoTrack) {
        mainHandler.post {
            remoteSink?.let { oldSink ->
                runCatching { remoteVideoTrack?.removeSink(oldSink) }
            }
            remoteVideoTrack = track
            track.setEnabled(true)
            remoteSink?.let { sink ->
                runCatching { track.addSink(sink) }
            }
        }
    }

    open fun createAndSendOffer(iceRestart: Boolean = false) {
        val gen = sessionGen.get()
        rtcExecutor.execute {
            if (gen != sessionGen.get()) return@execute
            val pc = peerConnection ?: return@execute
            if (offerCreationInFlight) return@execute
            val state = pc.signalingState()
            if (state != PeerConnection.SignalingState.STABLE && !iceRestart) {
                val existingLocalSdp = pc.localDescription
                if (existingLocalSdp?.type == SessionDescription.Type.OFFER) {
                    sendOfferPayload(existingLocalSdp.description)
                }
                return@execute
            }
            if (state == PeerConnection.SignalingState.STABLE && !iceRestart) {
                val existingLocalSdp = pc.localDescription
                val existingRemoteSdp = pc.remoteDescription
                if (existingLocalSdp?.type == SessionDescription.Type.OFFER && existingRemoteSdp == null) {
                    sendOfferPayload(existingLocalSdp.description)
                    return@execute
                }
            }

            offerCreationInFlight = true
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
                if (iceRestart) {
                    mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
                }
            }
            pc.createOffer(object : SdpObserverAdapter() {
                override fun onCreateSuccess(sdp: SessionDescription) {
                    rtcExecutor.execute {
                        if (gen != sessionGen.get()) {
                            offerCreationInFlight = false
                            return@execute
                        }
                        val activePc = peerConnection
                        if (activePc == null) {
                            offerCreationInFlight = false
                            return@execute
                        }
                        val optimizedOffer = SessionDescription(
                            sdp.type,
                            optimizeSdpForLowLatency(sdp.description, isConstrainedNetwork)
                        )
                        activePc.setLocalDescription(object : SdpObserverAdapter() {
                            override fun onSetSuccess() {
                                rtcExecutor.execute {
                                    offerCreationInFlight = false
                                    if (gen != sessionGen.get()) return@execute
                                    sendOfferPayload(activePc.localDescription?.description ?: optimizedOffer.description)
                                }
                            }

                            override fun onSetFailure(err: String?) {
                                super.onSetFailure(err)
                                rtcExecutor.execute { offerCreationInFlight = false }
                            }
                        }, optimizedOffer)
                    }
                }

                override fun onCreateFailure(err: String?) {
                    super.onCreateFailure(err)
                    rtcExecutor.execute { offerCreationInFlight = false }
                }
            }, constraints)
        }
    }

    private fun sendOfferPayload(sdpDescription: String) {
        val payload = JSONObject().apply {
            put("callId", currentCallId)
            put("conversationId", currentConversationId)
            put("targetUserId", currentPeerUserId)
            put("sdp", sdpDescription)
        }
        emitSignal("call.offer", payload)
    }

    private fun sendAnswerPayload(sdpDescription: String) {
        val payload = JSONObject().apply {
            put("callId", currentCallId)
            put("conversationId", currentConversationId)
            put("targetUserId", currentPeerUserId)
            put("sdp", sdpDescription)
        }
        emitSignal("call.answer", payload)
    }

    open fun handleRemoteOfferAndSendAnswer(sdpText: String) {
        val gen = sessionGen.get()
        rtcExecutor.execute {
            if (gen != sessionGen.get()) return@execute
            val pc = peerConnection ?: return@execute
            val sigState = pc.signalingState()
            if (sigState == PeerConnection.SignalingState.STABLE &&
                hasRemoteDescription &&
                sdpText == lastAppliedRemoteOfferSdp &&
                lastSentLocalAnswerSdp != null
            ) {
                sendAnswerPayload(lastSentLocalAnswerSdp!!)
                return@execute
            }
            if (sigState == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                // Rollback any stale local offer before applying remote offer
                pc.setLocalDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        rtcExecutor.execute {
                            if (gen == sessionGen.get()) {
                                applyRemoteOfferAndAnswer(pc, gen, sdpText)
                            }
                        }
                    }
                }, SessionDescription(SessionDescription.Type.ROLLBACK, ""))
                return@execute
            }
            applyRemoteOfferAndAnswer(pc, gen, sdpText)
        }
    }

    private fun applyRemoteOfferAndAnswer(pc: PeerConnection, gen: Long, sdpText: String) {
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, sdpText)
        pc.setRemoteDescription(object : SdpObserverAdapter() {
            override fun onSetSuccess() {
                rtcExecutor.execute {
                    if (gen != sessionGen.get()) return@execute
                    hasRemoteDescription = true
                    flushIceCandidates()
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
                    }
                    pc.createAnswer(object : SdpObserverAdapter() {
                        override fun onCreateSuccess(answer: SessionDescription) {
                            rtcExecutor.execute {
                                if (gen != sessionGen.get()) return@execute
                                val activePc = peerConnection ?: return@execute
                                val optimizedAnswer = SessionDescription(
                                    answer.type,
                                    optimizeSdpForLowLatency(answer.description, isConstrainedNetwork)
                                )
                                activePc.setLocalDescription(object : SdpObserverAdapter() {
                                    override fun onSetSuccess() {
                                        rtcExecutor.execute {
                                            if (gen != sessionGen.get()) return@execute
                                            lastAppliedRemoteOfferSdp = sdpText
                                            val answerSdp = activePc.localDescription?.description ?: optimizedAnswer.description
                                            lastSentLocalAnswerSdp = answerSdp
                                            sendAnswerPayload(answerSdp)
                                        }
                                    }
                                }, optimizedAnswer)
                            }
                        }
                    }, constraints)
                }
            }
        }, remoteDesc)
    }

    open fun handleRemoteAnswer(sdpText: String) {
        val gen = sessionGen.get()
        rtcExecutor.execute {
            if (gen != sessionGen.get()) return@execute
            val pc = peerConnection ?: return@execute
            if (pc.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                return@execute
            }
            val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, sdpText)
            pc.setRemoteDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    rtcExecutor.execute {
                        if (gen != sessionGen.get()) return@execute
                        hasRemoteDescription = true
                        flushIceCandidates()
                    }
                }
            }, remoteDesc)
        }
    }

    open fun handleRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidateSdp: String) {
        val gen = sessionGen.get()
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, candidateSdp)
        rtcExecutor.execute {
            if (gen != sessionGen.get()) return@execute
            val pc = peerConnection
            if (hasRemoteDescription && pc != null) {
                runCatching { pc.addIceCandidate(candidate) }
            } else {
                synchronized(pendingIceCandidates) {
                    pendingIceCandidates.add(candidate)
                }
            }
        }
    }

    open fun setMicEnabled(enabled: Boolean) {
        rtcExecutor.execute {
            runCatching { localAudioTrack?.setEnabled(enabled) }
        }
    }

    open fun setCameraEnabled(enabled: Boolean) {
        rtcExecutor.execute {
            runCatching { localVideoTrack?.setEnabled(enabled) }
        }
    }

    open fun switchCamera() {
        rtcExecutor.execute {
            runCatching { videoCapturer?.switchCamera(null) }
        }
    }

    open fun setVideoEffect(preset: VideoEffectPreset, glowIntensity: Float) {
        videoEffectsProcessor.updateEffect(preset, glowIntensity)
    }

    open fun setLowLightBoost(enabled: Boolean) {
        videoEffectsProcessor.updateLowLightBoost(enabled)
    }

    open fun configureAudioRouting(speakerOn: Boolean) {
        isSpeakerPreferred = speakerOn
        mainHandler.post {
            runCatching {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val devices = audioManager.availableCommunicationDevices
                    val preferredDevice = if (speakerOn) {
                        devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    } else {
                        devices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                        } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    }
                    if (preferredDevice != null) {
                        audioManager.setCommunicationDevice(preferredDevice)
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = speakerOn
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = speakerOn
                }
            }
        }
    }

    open fun applyNetworkQualityProfile(isConstrained: Boolean) {
        isConstrainedNetwork = isConstrained
        val baselineTier = if (isConstrained) NetworkQualityTier.FAIR else NetworkQualityTier.GOOD
        val gen = sessionGen.get()
        rtcExecutor.execute {
            if (gen != sessionGen.get()) return@execute
            // Never jump directly up to GOOD if live stats already forced us into LOW.
            val targetTier = if (!isConstrained && currentQualityTier == NetworkQualityTier.LOW) {
                NetworkQualityTier.FAIR
            } else {
                baselineTier
            }
            applyQualityTierOnExecutor(targetTier)
        }
    }

    private fun startAdaptiveStatsMonitor(gen: Long) {
        mainHandler.post {
            if (gen != sessionGen.get()) return@post
            if (adaptiveStatsActive && adaptiveStatsSessionGen == gen) return@post
            adaptiveStatsActive = true
            adaptiveStatsSessionGen = gen
            consecutiveGoodSamples = 0
            prevPacketsLost = -1L
            prevPacketsReceived = -1L
            mainHandler.removeCallbacks(statsPollRunnable)
            mainHandler.postDelayed(statsPollRunnable, STATS_POLL_INTERVAL_MS)
        }
    }

    private fun stopAdaptiveStatsMonitor() {
        adaptiveStatsActive = false
        adaptiveStatsSessionGen = -1L
        consecutiveGoodSamples = 0
        prevPacketsLost = -1L
        prevPacketsReceived = -1L
        mainHandler.removeCallbacks(statsPollRunnable)
    }

    private fun handleAdaptiveStatsReport(report: org.webrtc.RTCStatsReport) {
        var rttMs: Double? = null
        var availableOutgoingBps: Double? = null
        var fractionLostSample: Double? = null
        var totalLost = 0L
        var totalReceived = 0L

        for (stat in report.statsMap.values) {
            when (stat.type) {
                "candidate-pair" -> {
                    val state = stat.members["state"] as? String
                    val nominated = stat.members["nominated"] as? Boolean ?: false
                    if (state == "succeeded" && (nominated || rttMs == null)) {
                        (stat.members["currentRoundTripTime"] as? Number)?.toDouble()?.let {
                            rttMs = it * 1000.0
                        }
                        (stat.members["availableOutgoingBitrate"] as? Number)?.toDouble()?.let {
                            availableOutgoingBps = it
                        }
                    }
                }
                "remote-inbound-rtp" -> {
                    (stat.members["fractionLost"] as? Number)?.toDouble()?.let { fl ->
                        if (fractionLostSample == null || fl > fractionLostSample!!) {
                            fractionLostSample = fl
                        }
                    }
                    if (rttMs == null) {
                        (stat.members["roundTripTime"] as? Number)?.toDouble()?.let {
                            rttMs = it * 1000.0
                        }
                    }
                }
                "inbound-rtp" -> {
                    totalLost += (stat.members["packetsLost"] as? Number)?.toLong() ?: 0L
                    totalReceived += (stat.members["packetsReceived"] as? Number)?.toLong() ?: 0L
                }
            }
        }

        var deltaLossFraction = fractionLostSample ?: 0.0
        if (prevPacketsLost >= 0L && prevPacketsReceived >= 0L) {
            val dLost = (totalLost - prevPacketsLost).coerceAtLeast(0L)
            val dRecv = (totalReceived - prevPacketsReceived).coerceAtLeast(0L)
            val dTotal = dLost + dRecv
            if (dTotal >= 10L) {
                val computed = dLost.toDouble() / dTotal.toDouble()
                if (computed > deltaLossFraction) {
                    deltaLossFraction = computed
                }
            }
        }
        prevPacketsLost = totalLost
        prevPacketsReceived = totalReceived

        val desired = evaluateAdaptiveTier(
            rttMs = rttMs,
            packetLossFraction = deltaLossFraction,
            availableOutgoingBps = availableOutgoingBps,
            isConstrainedHint = isConstrainedNetwork
        )
        val current = currentQualityTier
        if (desired.ordinal > current.ordinal) {
            // Step DOWN immediately so lag stops fast on weak internet.
            consecutiveGoodSamples = 0
            applyQualityTierOnExecutor(desired)
        } else if (desired.ordinal < current.ordinal) {
            // Step UP only after consecutive clean samples to prevent choppy flapping.
            consecutiveGoodSamples++
            if (consecutiveGoodSamples >= 3) {
                consecutiveGoodSamples = 0
                val nextUp = if (current == NetworkQualityTier.LOW) {
                    NetworkQualityTier.FAIR
                } else {
                    NetworkQualityTier.GOOD
                }
                applyQualityTierOnExecutor(nextUp)
            }
        } else {
            consecutiveGoodSamples = 0
        }
    }

    private fun applyQualityTierOnExecutor(tier: NetworkQualityTier) {
        currentQualityTier = tier
        val pc = peerConnection ?: return
        runCatching {
            for (sender in pc.senders) {
                val trackKind = sender.track()?.kind() ?: continue
                val params = sender.parameters ?: continue
                val encodings = params.encodings ?: continue
                if (encodings.isEmpty()) continue
                when (trackKind) {
                    "audio" -> {
                        val maxAudioBps = when (tier) {
                            NetworkQualityTier.GOOD -> 32_000
                            NetworkQualityTier.FAIR -> 22_000
                            NetworkQualityTier.LOW -> 16_000
                        }
                        for (enc in encodings) {
                            enc.maxBitrateBps = maxAudioBps
                            enc.bitratePriority = 4.0
                            enc.networkPriority = Priority.HIGH
                            enc.adaptiveAudioPacketTime = true
                        }
                    }
                    "video" -> {
                        params.degradationPreference = when (tier) {
                            NetworkQualityTier.GOOD -> RtpParameters.DegradationPreference.BALANCED
                            NetworkQualityTier.FAIR,
                            NetworkQualityTier.LOW -> RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                        }
                        val maxVideoBps = when (tier) {
                            NetworkQualityTier.GOOD -> 750_000
                            NetworkQualityTier.FAIR -> 260_000
                            NetworkQualityTier.LOW -> 110_000
                        }
                        val minVideoBps = when (tier) {
                            NetworkQualityTier.GOOD -> 120_000
                            NetworkQualityTier.FAIR -> 45_000
                            NetworkQualityTier.LOW -> 25_000
                        }
                        val maxFps = when (tier) {
                            NetworkQualityTier.GOOD -> 24
                            NetworkQualityTier.FAIR -> 15
                            NetworkQualityTier.LOW -> 10
                        }
                        val scaleDown = when (tier) {
                            NetworkQualityTier.GOOD -> 1.0
                            NetworkQualityTier.FAIR -> 1.5
                            NetworkQualityTier.LOW -> 2.0
                        }
                        val videoPriority = when (tier) {
                            NetworkQualityTier.GOOD -> 1.5
                            NetworkQualityTier.FAIR -> 1.0
                            NetworkQualityTier.LOW -> 0.5
                        }
                        val netPriority = when (tier) {
                            NetworkQualityTier.GOOD -> Priority.MEDIUM
                            NetworkQualityTier.FAIR -> Priority.LOW
                            NetworkQualityTier.LOW -> Priority.VERY_LOW
                        }
                        for (enc in encodings) {
                            enc.maxBitrateBps = maxVideoBps
                            enc.minBitrateBps = minVideoBps
                            enc.maxFramerate = maxFps
                            enc.scaleResolutionDownBy = scaleDown
                            enc.bitratePriority = videoPriority
                            enc.networkPriority = netPriority
                        }
                    }
                }
                sender.parameters = params
            }
            SafeLogger.d("WebRTC", "Applied quality tier=$tier (constrained=$isConstrainedNetwork)")
        }
    }

    private fun acquireCallLocks() {
        runCatching {
            if (wifiLock == null && wifiManager != null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(mode, "MyChattingPro:CallWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
        runCatching {
            if (cpuWakeLock == null && powerManager != null) {
                cpuWakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "MyChattingPro:CallCpuWakeLock"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (cpuWakeLock?.isHeld == false) {
                // Safety max timeout of 2 hours in case a process is abruptly torn down
                cpuWakeLock?.acquire(2L * 60L * 60L * 1000L)
            }
        }
    }

    private fun releaseCallLocks() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        runCatching {
            if (cpuWakeLock?.isHeld == true) {
                cpuWakeLock?.release()
            }
        }
    }

    open fun endSession() {
        sessionGen.incrementAndGet()
        stopAdaptiveStatsMonitor()
        videoEffectsProcessor.updateLowLightBoost(false)
        videoEffectsProcessor.updateEffect(VideoEffectPreset.NONE, 0.0f)
        releaseCallLocks()
        rtcExecutor.execute {
            internalCleanupPeerResources()
        }
        mainHandler.post {
            restoreAudioRoutingAndFocus()
        }
    }

    open fun release() {
        sessionGen.incrementAndGet()
        stopAdaptiveStatsMonitor()
        videoEffectsProcessor.updateLowLightBoost(false)
        videoEffectsProcessor.updateEffect(VideoEffectPreset.NONE, 0.0f)
        releaseCallLocks()
        rtcExecutor.execute {
            internalCleanupPeerResources()
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase.release() }
        }
        mainHandler.post {
            restoreAudioRoutingAndFocus()
        }
    }

    private fun internalCleanupPeerResources() {
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null

        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null

        remoteSink?.let { sink -> runCatching { remoteVideoTrack?.removeSink(sink) } }
        remoteVideoTrack = null

        localSink?.let { sink -> runCatching { localVideoTrack?.removeSink(sink) } }
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.setVideoProcessor(null) }
        runCatching { videoSource?.dispose() }
        videoSource = null

        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null

        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        hasRemoteDescription = false
        hasConnectedInSession = false
        offerCreationInFlight = false
        lastAppliedRemoteOfferSdp = null
        lastSentLocalAnswerSdp = null
        synchronized(pendingIceCandidates) {
            pendingIceCandidates.clear()
        }
    }

    private fun requestCallAudioFocus() {
        mainHandler.post {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (audioFocusRequest == null) {
                        val attrs = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                            .setAudioAttributes(attrs)
                            .setOnAudioFocusChangeListener(audioFocusChangeListener)
                            .setWillPauseWhenDucked(false)
                            .build()
                    }
                    audioFocusRequest?.let { audioManager.requestAudioFocus(it) }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.requestAudioFocus(
                        audioFocusChangeListener,
                        AudioManager.STREAM_VOICE_CALL,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                    )
                }
            }
        }
    }

    private fun restoreAudioRoutingAndFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(audioFocusChangeListener)
            }
        }
    }

    private fun ensureFactoryInitialized() {
        if (factory != null) return
        val initOptions = PeerConnectionFactory.InitializationOptions.builder(context)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)

        val voiceAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val audioModule = runCatching {
            JavaAudioDeviceModule.builder(context)
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioAttributes(voiceAttributes)
                .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
                .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
                .setUseStereoInput(false)
                .setUseStereoOutput(false)
                .createAudioDeviceModule()
        }.getOrElse {
            JavaAudioDeviceModule.builder(context)
                .setUseStereoInput(false)
                .setUseStereoOutput(false)
                .createAudioDeviceModule()
        }
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
        audioModule.release()
    }

    private fun setupLocalMediaTracks(isVideo: Boolean) {
        val f = factory ?: return
        val pc = peerConnection ?: return

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAudioMirroring", "false"))
        }
        val audioSrc = f.createAudioSource(audioConstraints)
        val audioTrack = f.createAudioTrack("MCP_AUDIO_0", audioSrc)
        audioTrack.setEnabled(true)
        pc.addTrack(audioTrack, listOf("MCP_STREAM"))
        audioSource = audioSrc
        localAudioTrack = audioTrack

        if (isVideo) {
            runCatching {
                val enumerator = Camera2Enumerator(context)
                val deviceName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                    ?: enumerator.deviceNames.firstOrNull()
                if (deviceName != null) {
                    val capturer = enumerator.createCapturer(deviceName, null)
                    if (capturer != null) {
                        val formats = runCatching { enumerator.getSupportedFormats(deviceName) }.getOrNull().orEmpty()
                        val chosen = if (isConstrainedNetwork) {
                            formats.firstOrNull { it.width == 480 && it.height == 360 }
                                ?: formats.firstOrNull { it.width == 640 && it.height == 480 }
                                ?: formats.firstOrNull { it.width == 320 && it.height == 240 }
                                ?: formats.firstOrNull()
                        } else {
                            formats.firstOrNull { it.width == 640 && it.height == 480 }
                                ?: formats.firstOrNull { it.width == 480 && it.height == 360 }
                                ?: formats.firstOrNull { it.width == 1280 && it.height == 720 }
                                ?: formats.firstOrNull()
                        }
                        val capW = chosen?.width ?: if (isConstrainedNetwork) 480 else 640
                        val capH = chosen?.height ?: if (isConstrainedNetwork) 360 else 480
                        val targetMaxFps = if (isConstrainedNetwork) 15 else 24
                        val capFps = chosen?.framerate?.max?.let { (it / 1000).coerceIn(12, targetMaxFps) } ?: targetMaxFps

                        val texHelper = SurfaceTextureHelper.create("MCPCaptureThread", eglBase.eglBaseContext)
                        val vSource = f.createVideoSource(capturer.isScreencast)
                        vSource.setVideoProcessor(videoEffectsProcessor)
                        capturer.initialize(texHelper, context, vSource.capturerObserver)
                        capturer.startCapture(capW, capH, capFps)

                        val vTrack = f.createVideoTrack("MCP_VIDEO_0", vSource)
                        vTrack.setEnabled(true)
                        mainHandler.post {
                            localSink?.let { runCatching { vTrack.addSink(it) } }
                        }
                        pc.addTrack(vTrack, listOf("MCP_STREAM"))

                        videoCapturer = capturer
                        surfaceTextureHelper = texHelper
                        videoSource = vSource
                        localVideoTrack = vTrack
                    }
                }
            }.onFailure { err ->
                SafeLogger.w("WebRTC", "Camera capture fallback without local video: ${err.javaClass.simpleName}")
            }
        }

        val initialTier = if (isConstrainedNetwork) NetworkQualityTier.FAIR else NetworkQualityTier.GOOD
        applyQualityTierOnExecutor(initialTier)
    }

    private fun flushIceCandidates() {
        val pc = peerConnection ?: return
        val snapshot = synchronized(pendingIceCandidates) {
            val copy = pendingIceCandidates.toList()
            pendingIceCandidates.clear()
            copy
        }
        snapshot.forEach { runCatching { pc.addIceCandidate(it) } }
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(err: String?) {
            SafeLogger.e("WebRTC", "SDP create failed: $err")
        }
        override fun onSetFailure(err: String?) {
            SafeLogger.e("WebRTC", "SDP set failed: $err")
        }
    }

    companion object {
        private const val STATS_POLL_INTERVAL_MS = 2_500L

        /**
         * Determines the optimal live quality tier from real-time WebRTC RTT, packet loss,
         * and available outgoing bitrate. Works identically on weak Wi-Fi and weak mobile data.
         */
        fun evaluateAdaptiveTier(
            rttMs: Double?,
            packetLossFraction: Double,
            availableOutgoingBps: Double?,
            isConstrainedHint: Boolean
        ): NetworkQualityTier {
            val poorRtt = rttMs != null && rttMs >= 350.0
            val fairRtt = rttMs != null && rttMs >= 180.0
            val poorLoss = packetLossFraction >= 0.08
            val fairLoss = packetLossFraction >= 0.03
            val poorBw = availableOutgoingBps != null && availableOutgoingBps in 1.0..180_000.0
            val fairBw = availableOutgoingBps != null && availableOutgoingBps in 1.0..420_000.0

            return when {
                poorRtt || poorLoss || poorBw -> NetworkQualityTier.LOW
                fairRtt || fairLoss || fairBw || isConstrainedHint -> NetworkQualityTier.FAIR
                else -> NetworkQualityTier.GOOD
            }
        }

        /**
         * Tunes Opus & video SDP parameters for fast, lag-free calls on weak Wi-Fi or mobile data:
         * - Audio: enables FEC & DTX, wideband mono speech, 20ms ptime on constrained links to cut UDP overhead.
         * - Video: sets conservative start/min/max bitrates so the very first second does not freeze weak links.
         */
        fun optimizeSdpForLowLatency(sdp: String, isConstrained: Boolean): String {
            if (sdp.isBlank()) return sdp
            val lineEnding = if (sdp.contains("\r\n")) "\r\n" else "\n"
            val lines = sdp.split(lineEnding).toMutableList()

            val opusPayloadType = lines.firstNotNullOfOrNull { line ->
                Regex("^a=rtpmap:(\\d+)\\s+opus/48000", RegexOption.IGNORE_CASE)
                    .find(line)
                    ?.groupValues
                    ?.get(1)
            }
            if (opusPayloadType != null) {
                val desiredAudioParams = linkedMapOf(
                    "minptime" to if (isConstrained) "20" else "10",
                    "useinbandfec" to "1",
                    "usedtx" to "1",
                    "stereo" to "0",
                    "sprop-stereo" to "0",
                    "maxaveragebitrate" to if (isConstrained) "18000" else "32000"
                )
                if (isConstrained) {
                    desiredAudioParams["ptime"] = "20"
                    desiredAudioParams["maxplaybackrate"] = "16000"
                }
                upsertFmtpParams(lines, opusPayloadType, desiredAudioParams)
            }

            // Cap video start bitrate so opening a video call on low internet doesn't burst & stall.
            val videoPayloadTypes = lines.mapNotNull { line ->
                Regex("^a=rtpmap:(\\d+)\\s+(VP8|H264)/90000", RegexOption.IGNORE_CASE)
                    .find(line)
                    ?.groupValues
                    ?.get(1)
            }.distinct()
            if (videoPayloadTypes.isNotEmpty()) {
                val desiredVideoParams = linkedMapOf(
                    "x-google-min-bitrate" to if (isConstrained) "30" else "80",
                    "x-google-start-bitrate" to if (isConstrained) "160" else "320",
                    "x-google-max-bitrate" to if (isConstrained) "280" else "800"
                )
                for (pt in videoPayloadTypes) {
                    upsertFmtpParams(lines, pt, desiredVideoParams)
                }
            }

            return lines.joinToString(lineEnding)
        }

        private fun upsertFmtpParams(
            lines: MutableList<String>,
            payloadType: String,
            desiredParams: Map<String, String>
        ) {
            val fmtpPrefix = "a=fmtp:$payloadType "
            val fmtpIdx = lines.indexOfFirst { it.startsWith(fmtpPrefix) }
            if (fmtpIdx >= 0) {
                val existing = lines[fmtpIdx].removePrefix(fmtpPrefix)
                    .split(";")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .associateTo(linkedMapOf()) { token ->
                        val eq = token.indexOf('=')
                        if (eq > 0) token.substring(0, eq).trim() to token.substring(eq + 1).trim()
                        else token to ""
                    }
                for ((k, v) in desiredParams) {
                    existing[k] = v
                }
                val merged = existing.entries.joinToString(";") { (k, v) ->
                    if (v.isEmpty()) k else "$k=$v"
                }
                lines[fmtpIdx] = "$fmtpPrefix$merged"
            } else {
                val rtpmapIdx = lines.indexOfFirst { it.startsWith("a=rtpmap:$payloadType ") }
                if (rtpmapIdx >= 0) {
                    val paramStr = desiredParams.entries.joinToString(";") { (k, v) -> "$k=$v" }
                    lines.add(rtpmapIdx + 1, "$fmtpPrefix$paramStr")
                }
            }
        }
    }
}

