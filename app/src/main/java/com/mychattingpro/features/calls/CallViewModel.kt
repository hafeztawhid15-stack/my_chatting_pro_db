package com.mychattingpro.features.calls

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.network.NetworkMonitor
import com.mychattingpro.core.network.RealtimeEvent
import com.mychattingpro.core.network.RealtimeSocketManager
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.models.IceServerConfig
import com.mychattingpro.domain.repository.CallRepository
import com.mychattingpro.domain.repository.ChatRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.webrtc.VideoSink

data class CallUiState(
    val callId: String = "",
    val isVideo: Boolean = false,
    val isIncoming: Boolean = false,
    val stage: WebRtcConnectionStage = WebRtcConnectionStage.IDLE,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraOn: Boolean = true,
    val durationSeconds: Long = 0L,
    val turnConfigured: Boolean = false,
    val peerIsOnline: Boolean? = null,
    val peerLastSeenMs: Long? = null,
    val selectedEffect: VideoEffectPreset = VideoEffectPreset.NONE,
    val glowIntensity: Float = 0.0f,
    val isRingLightOn: Boolean = false,
    val ringLightStyle: RingLightStyle = RingLightStyle.NORMAL,
    val error: AppError? = null
)

class CallViewModel(
    context: Context,
    private val initialCallId: String,
    private val conversationId: String,
    private val peerUserId: String,
    private val isVideo: Boolean,
    private val isIncoming: Boolean,
    private val callRepository: CallRepository,
    private val socketManager: RealtimeSocketManager,
    private val networkMonitor: NetworkMonitor,
    private val autoAccept: Boolean = false,
    private val onStopIncomingAlert: (String) -> Unit = {},
    val webRtcManager: WebRtcCallManager = WebRtcCallManager(context, socketManager),
    private val chatRepository: ChatRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CallUiState(
            callId = initialCallId,
            isVideo = isVideo,
            isIncoming = isIncoming,
            isSpeakerOn = isVideo,
            stage = if (isIncoming) WebRtcConnectionStage.RINGING else WebRtcConnectionStage.CALLING
        )
    )
    val uiState: StateFlow<CallUiState> = _uiState.asStateFlow()

    private var activeCallId: String = initialCallId
    private var durationJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var statusPollJob: Job? = null
    private var signalPollJob: Job? = null
    private var connectingWatchdogJob: Job? = null
    private var offerRetryJob: Job? = null
    private var acceptRetryJob: Job? = null
    private var disconnectedRecoveryJob: Job? = null
    private var startedSession = false
    private var cachedIceServers: List<IceServerConfig>? = null
    private var incomingHandled = false
    private var peerConnectionReady = false
    private var pendingCreateOfferOnReady = false
    private var offerSent = false
    private var hasRemoteOffer = false
    private var hasRemoteAnswer = false
    private var pendingOfferSdp: String? = null
    private var lastSignalTimestampMs: Long = 0L
    private var iceRestartAttempts = 0
    private var lastIceRestartAtMs = 0L
    private var iceFallbackRelayCount = 0
    private var lastPeerAcceptedHandledAtMs = 0L

    init {
        webRtcManager.setSignalEmitter(::emitCallSignal)
        webRtcManager.applyNetworkQualityProfile(networkMonitor.isMeteredOrConstrained.value)
        socketManager.setCallUrgent(true)
        webRtcManager.preWarmFactory()
        listenToSignaling()
        observeNetworkForReconnecting()
        observePeerPresence()
    }

    private fun observePeerPresence() {
        val repo = chatRepository ?: return
        viewModelScope.launch {
            repo.refreshConversations()
        }
        viewModelScope.launch {
            repo.observeConversation(conversationId).collect { conv ->
                if (conv != null) {
                    if (conv.isBlockedByMe || conv.hasBlockedMe) {
                        val st = _uiState.value.stage
                        if (st != WebRtcConnectionStage.ENDED && st != WebRtcConnectionStage.FAILED) {
                            cancelAllTimers()
                            incomingHandled = true
                            onStopIncomingAlert(activeCallId)
                            webRtcManager.setLowLightBoost(false)
                            webRtcManager.endSession()
                            _uiState.value = _uiState.value.copy(
                                stage = WebRtcConnectionStage.FAILED,
                                isRingLightOn = false,
                                error = AppError.UserBlocked
                            )
                            return@collect
                        }
                    }
                    _uiState.value = _uiState.value.copy(
                        peerIsOnline = conv.peerIsOnline,
                        peerLastSeenMs = conv.peerLastSeenMs
                    )
                }
            }
        }
    }

    private fun observeNetworkForReconnecting() {
        viewModelScope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                val st = _uiState.value.stage
                val isCallActive = st == WebRtcConnectionStage.CONNECTED ||
                    st == WebRtcConnectionStage.CONNECTING ||
                    st == WebRtcConnectionStage.RECONNECTING
                if (!online && (st == WebRtcConnectionStage.CONNECTED || st == WebRtcConnectionStage.CONNECTING)) {
                    _uiState.value = _uiState.value.copy(stage = WebRtcConnectionStage.RECONNECTING)
                } else if (online && !wasOnline && isCallActive) {
                    recoverCallAfterNetworkChange(reason = "online_restored")
                }
                wasOnline = online
            }
        }
        viewModelScope.launch {
            var previousGen = networkMonitor.networkGeneration.value
            networkMonitor.networkGeneration.collect { gen ->
                if (gen > previousGen) {
                    val st = _uiState.value.stage
                    if (st == WebRtcConnectionStage.CONNECTED ||
                        st == WebRtcConnectionStage.CONNECTING ||
                        st == WebRtcConnectionStage.RECONNECTING
                    ) {
                        recoverCallAfterNetworkChange(reason = "network_handoff")
                    }
                }
                previousGen = gen
            }
        }
        viewModelScope.launch {
            networkMonitor.isMeteredOrConstrained.collect { constrained ->
                webRtcManager.applyNetworkQualityProfile(constrained)
            }
        }
    }

    private fun recoverCallAfterNetworkChange(reason: String) {
        if (!peerConnectionReady || activeCallId.isBlank()) return
        val st = _uiState.value.stage
        if (st == WebRtcConnectionStage.ENDED || st == WebRtcConnectionStage.FAILED) return
        socketManager.forceReconnect()
        startSignalPolling(activeCallId)
        webRtcManager.applyNetworkQualityProfile(networkMonitor.isMeteredOrConstrained.value)
        attemptIceRestart(force = reason == "network_handoff" || st == WebRtcConnectionStage.RECONNECTING)
    }

    private fun attemptIceRestart(force: Boolean = false): Boolean {
        if (!peerConnectionReady || activeCallId.isBlank()) return false
        val now = System.currentTimeMillis()
        if (iceRestartAttempts >= MAX_ICE_RESTARTS) return false
        if (!force && (now - lastIceRestartAtMs) < ICE_RESTART_COOLDOWN_MS) return false
        if ((now - lastIceRestartAtMs) < 1_500L) return false
        lastIceRestartAtMs = now
        iceRestartAttempts++
        iceFallbackRelayCount = 0
        startSignalPolling(activeCallId)
        if (!isIncoming) {
            webRtcManager.createAndSendOffer(iceRestart = true)
        } else {
            emitCallSignal(
                "call.ice_restart",
                JSONObject().apply {
                    put("callId", activeCallId)
                    put("conversationId", conversationId)
                    put("targetUserId", peerUserId)
                }
            )
            if (!hasRemoteOffer) {
                sendAcceptSignal()
            }
        }
        return true
    }

    private fun emitCallSignal(type: String, payload: JSONObject) {
        socketManager.sendSignaling(type, payload)
        val cid = payload.optString("callId").ifBlank { activeCallId }
        if (cid.isBlank()) return
        val isRelayCandidate = type == "call.ice" &&
            payload.optString("candidate").contains(" typ relay", ignoreCase = true)
        val shouldRelayHttp = type != "call.ice" ||
            isRelayCandidate ||
            !socketManager.isConnected() ||
            iceFallbackRelayCount < 24
        if (!shouldRelayHttp) return
        if (type == "call.ice" && !isRelayCandidate) {
            iceFallbackRelayCount++
        }
        viewModelScope.launch {
            runCatching {
                callRepository.sendCallSignal(
                    callId = cid,
                    type = type,
                    conversationId = conversationId,
                    targetUserId = peerUserId,
                    payload = payload
                )
            }
        }
    }

    private fun startSignalPolling(callId: String) {
        if (callId.isBlank() || signalPollJob?.isActive == true) return
        signalPollJob = viewModelScope.launch {
            for (attempt in 0 until 60) {
                val st = _uiState.value.stage
                if (st != WebRtcConnectionStage.CALLING &&
                    st != WebRtcConnectionStage.RINGING &&
                    st != WebRtcConnectionStage.CONNECTING &&
                    st != WebRtcConnectionStage.RECONNECTING
                ) {
                    break
                }
                val signals = runCatching {
                    callRepository.pullCallSignals(callId, lastSignalTimestampMs).getOrNull().orEmpty()
                }.getOrDefault(emptyList())
                for (sig in signals) {
                    val ts = sig.optLong("timestampMs", 0L)
                    if (ts > lastSignalTimestampMs) {
                        lastSignalTimestampMs = ts
                    }
                    socketManager.ingestRealtimeEnvelope(sig)
                }
                delay(if (attempt < 20) 650L else 1_200L)
            }
        }
    }

    fun attachVideoSinks(local: VideoSink?, remote: VideoSink?) {
        webRtcManager.attachVideoSinks(local, remote)
    }

    fun beginAfterPermissionsGranted() {
        if (startedSession) return
        startedSession = true

        viewModelScope.launch {
            socketManager.setCallUrgent(true)
            socketManager.start()
            webRtcManager.preWarmFactory()
            webRtcManager.applyNetworkQualityProfile(networkMonitor.isMeteredOrConstrained.value)

            val freshCached = getCachedIceServersIfValid()
            if (freshCached != null) {
                cachedIceServers = freshCached.first
                _uiState.value = _uiState.value.copy(turnConfigured = freshCached.second)
            }

            if (!isIncoming) {
                val iceDeferred = async {
                    freshCached ?: fetchIceServersBounded()
                }
                val createDeferred = async {
                    callRepository.initiateCall(conversationId, peerUserId, isVideo)
                }
                val created = createDeferred.await()
                val (iceServers, turnConfigured) = iceDeferred.await()
                cachedIceServers = iceServers
                _uiState.value = _uiState.value.copy(turnConfigured = turnConfigured)

                created.onSuccess { cid ->
                    activeCallId = cid
                    _uiState.value = _uiState.value.copy(callId = cid)
                    val ok = webRtcManager.startSessionAsync(
                        callId = cid,
                        conversationId = conversationId,
                        peerUserId = peerUserId,
                        isVideo = isVideo,
                        iceServers = iceServers,
                        onStageChanged = ::onStageChanged
                    )
                    if (!ok) {
                        runCatching { callRepository.updateCallState(cid, "end") }
                        _uiState.value = _uiState.value.copy(
                            stage = WebRtcConnectionStage.FAILED,
                            error = AppError.CallFailure
                        )
                        return@onSuccess
                    }
                    peerConnectionReady = true
                    if (pendingCreateOfferOnReady) {
                        pendingCreateOfferOnReady = false
                        triggerCreateOfferOnce()
                    }
                    startOutgoingPollingAndTimeout(cid)
                    startSignalPolling(cid)
                }.onFailure { err ->
                    val appErr = (err as? AppException)?.appError ?: AppError.CallFailure
                    _uiState.value = _uiState.value.copy(
                        stage = WebRtcConnectionStage.FAILED,
                        error = appErr
                    )
                }
            } else {
                // Notify caller immediately that this device is ringing
                emitCallSignal(
                    "call.ringing",
                    JSONObject().apply {
                        put("callId", activeCallId)
                        put("conversationId", conversationId)
                        put("targetUserId", peerUserId)
                    }
                )
                if (autoAccept && !incomingHandled) {
                    acceptIncomingCall()
                    return@launch
                }
                if (freshCached == null) {
                    val (iceServers, turnConfigured) = fetchIceServersBounded()
                    cachedIceServers = iceServers
                    _uiState.value = _uiState.value.copy(turnConfigured = turnConfigured)
                }
            }
        }
    }

    private suspend fun fetchIceServersBounded(): Pair<List<IceServerConfig>, Boolean> {
        val fetched = withTimeoutOrNull(3_000L) {
            callRepository.fetchIceServers().getOrNull()
        }
        return if (fetched != null) {
            putCachedIceServers(fetched.first, fetched.second)
            fetched
        } else {
            defaultStunServers() to false
        }
    }

    private fun startOutgoingPollingAndTimeout(callId: String) {
        statusPollJob?.cancel()
        statusPollJob = viewModelScope.launch {
            var attempt = 0
            while (isActive) {
                delay(if (attempt < 10) 900L else 1_500L)
                attempt++
                val currentStage = _uiState.value.stage
                if (currentStage != WebRtcConnectionStage.CALLING &&
                    currentStage != WebRtcConnectionStage.RINGING
                ) {
                    break
                }
                val remoteStatus = callRepository.getCallStatus(callId).getOrNull()
                when (remoteStatus) {
                    "accepted" -> {
                        handlePeerAccepted()
                        break
                    }
                    "rejected", "ended", "missed" -> {
                        cancelAllTimers()
                        onStopIncomingAlert(callId)
                        webRtcManager.setLowLightBoost(false)
                        webRtcManager.endSession()
                        _uiState.value = _uiState.value.copy(
                            stage = WebRtcConnectionStage.ENDED,
                            isRingLightOn = false
                        )
                        break
                    }
                }
            }
        }

        ringTimeoutJob?.cancel()
        ringTimeoutJob = viewModelScope.launch {
            delay(45_000L)
            val stage = _uiState.value.stage
            if (stage == WebRtcConnectionStage.CALLING || stage == WebRtcConnectionStage.RINGING) {
                statusPollJob?.cancel()
                signalPollJob?.cancel()
                runCatching { callRepository.updateCallState(callId, "missed") }
                emitCallSignal(
                    "call.end",
                    JSONObject().apply {
                        put("callId", callId)
                        put("conversationId", conversationId)
                        put("targetUserId", peerUserId)
                    }
                )
                webRtcManager.setLowLightBoost(false)
                webRtcManager.endSession()
                _uiState.value = _uiState.value.copy(
                    stage = WebRtcConnectionStage.ENDED,
                    isRingLightOn = false
                )
            }
        }
    }

    fun acceptFromExternalTrigger() {
        acceptIncomingCall()
    }

    fun acceptIncomingCall() {
        if (incomingHandled) return
        incomingHandled = true
        onStopIncomingAlert(activeCallId)
        _uiState.value = _uiState.value.copy(stage = WebRtcConnectionStage.CONNECTING)
        startConnectingWatchdog()

        viewModelScope.launch {
            socketManager.setCallUrgent(true)
            socketManager.start()
            webRtcManager.preWarmFactory()
            webRtcManager.applyNetworkQualityProfile(networkMonitor.isMeteredOrConstrained.value)

            // Fire DB state update & immediate WS accept signal in parallel — never stall answer on DB round-trip.
            launch {
                runCatching { callRepository.updateCallState(activeCallId, "accept") }
            }
            sendAcceptSignal()

            val cached = cachedIceServers?.let { it to _uiState.value.turnConfigured }
                ?: getCachedIceServersIfValid()
            val (iceServers, turnConfigured) = if (cached != null) {
                cached
            } else {
                fetchIceServersBounded()
            }
            cachedIceServers = iceServers
            _uiState.value = _uiState.value.copy(turnConfigured = turnConfigured)

            val ok = webRtcManager.startSessionAsync(
                callId = activeCallId,
                conversationId = conversationId,
                peerUserId = peerUserId,
                isVideo = isVideo,
                iceServers = iceServers,
                onStageChanged = ::onStageChanged
            )
            if (!ok) {
                runCatching { callRepository.updateCallState(activeCallId, "end") }
                cancelAllTimers()
                _uiState.value = _uiState.value.copy(
                    stage = WebRtcConnectionStage.FAILED,
                    error = AppError.CallFailure
                )
                return@launch
            }
            peerConnectionReady = true
            startSignalPolling(activeCallId)
            pendingOfferSdp?.let { offer ->
                pendingOfferSdp = null
                hasRemoteOffer = true
                webRtcManager.handleRemoteOfferAndSendAnswer(offer)
            }
            // Send accept once more after PeerConnection is ready if offer hasn't arrived yet
            if (!hasRemoteOffer) {
                sendAcceptSignal()
                startAcceptRetryIfNoOffer()
            }
        }
    }

    private fun sendAcceptSignal() {
        emitCallSignal(
            "call.accept",
            JSONObject().apply {
                put("callId", activeCallId)
                put("conversationId", conversationId)
                put("targetUserId", peerUserId)
            }
        )
    }

    private fun startAcceptRetryIfNoOffer() {
        acceptRetryJob?.cancel()
        acceptRetryJob = viewModelScope.launch {
            for (waitMs in listOf(1_200L, 2_000L, 3_000L, 4_000L)) {
                delay(waitMs)
                if (hasRemoteOffer || _uiState.value.stage != WebRtcConnectionStage.CONNECTING) {
                    break
                }
                sendAcceptSignal()
            }
        }
    }

    fun rejectIncomingCall(onDone: () -> Unit) {
        if (incomingHandled) return
        incomingHandled = true
        cancelAllTimers()
        onStopIncomingAlert(activeCallId)

        viewModelScope.launch {
            callRepository.updateCallState(activeCallId, "reject")
            emitCallSignal(
                "call.reject",
                JSONObject().apply {
                    put("callId", activeCallId)
                    put("conversationId", conversationId)
                    put("targetUserId", peerUserId)
                }
            )
            webRtcManager.setLowLightBoost(false)
            webRtcManager.endSession()
            _uiState.value = _uiState.value.copy(
                stage = WebRtcConnectionStage.ENDED,
                isRingLightOn = false
            )
            onDone()
        }
    }

    fun endCall(onDone: () -> Unit) {
        incomingHandled = true
        cancelAllTimers()
        onStopIncomingAlert(activeCallId)
        val wasNeverConnected = _uiState.value.stage == WebRtcConnectionStage.CALLING ||
            _uiState.value.stage == WebRtcConnectionStage.RINGING
        viewModelScope.launch {
            if (activeCallId.isNotBlank()) {
                val action = if (!isIncoming && wasNeverConnected) "missed" else "end"
                callRepository.updateCallState(activeCallId, action)
                emitCallSignal(
                    "call.end",
                    JSONObject().apply {
                        put("callId", activeCallId)
                        put("conversationId", conversationId)
                        put("targetUserId", peerUserId)
                    }
                )
            }
            webRtcManager.setLowLightBoost(false)
            webRtcManager.endSession()
            _uiState.value = _uiState.value.copy(
                stage = WebRtcConnectionStage.ENDED,
                isRingLightOn = false
            )
            onDone()
        }
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        webRtcManager.setMicEnabled(!nextMuted)
        _uiState.value = _uiState.value.copy(isMuted = nextMuted)
    }

    fun toggleSpeaker() {
        val nextSpeaker = !_uiState.value.isSpeakerOn
        webRtcManager.configureAudioRouting(nextSpeaker)
        _uiState.value = _uiState.value.copy(isSpeakerOn = nextSpeaker)
    }

    fun toggleCamera() {
        val nextCam = !_uiState.value.isCameraOn
        webRtcManager.setCameraEnabled(nextCam)
        _uiState.value = _uiState.value.copy(isCameraOn = nextCam)
    }

    fun switchCamera() {
        webRtcManager.switchCamera()
    }

    fun selectVideoEffect(preset: VideoEffectPreset) {
        val currentGlow = _uiState.value.glowIntensity
        val resolvedGlow = when {
            preset == VideoEffectPreset.NONE -> 0.0f
            currentGlow < 0.05f -> preset.defaultGlow
            else -> currentGlow
        }
        _uiState.value = _uiState.value.copy(
            selectedEffect = preset,
            glowIntensity = resolvedGlow
        )
        webRtcManager.setVideoEffect(preset, resolvedGlow)
    }

    fun setGlowIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0f, 1f)
        val currentPreset = _uiState.value.selectedEffect
        val resolvedPreset = if (currentPreset == VideoEffectPreset.NONE && clamped > 0.05f) {
            VideoEffectPreset.FACE_GLOW
        } else {
            currentPreset
        }
        _uiState.value = _uiState.value.copy(
            selectedEffect = resolvedPreset,
            glowIntensity = clamped
        )
        webRtcManager.setVideoEffect(resolvedPreset, clamped)
    }

    fun toggleRingLight() {
        if (!_uiState.value.isVideo) return
        val next = !_uiState.value.isRingLightOn
        _uiState.value = _uiState.value.copy(isRingLightOn = next)
    }

    fun selectRingLightStyle(style: RingLightStyle) {
        if (!_uiState.value.isVideo) return
        _uiState.value = _uiState.value.copy(
            isRingLightOn = true,
            ringLightStyle = style
        )
    }

    fun nextRingLightStyle() {
        if (!_uiState.value.isVideo) return
        selectRingLightStyle(_uiState.value.ringLightStyle.next())
    }

    fun previousRingLightStyle() {
        if (!_uiState.value.isVideo) return
        selectRingLightStyle(_uiState.value.ringLightStyle.previous())
    }

    private fun onStageChanged(stage: WebRtcConnectionStage) {
        val current = _uiState.value.stage
        // Prevent late WebRTC connection state callbacks from regressing an active CONNECTED call back to CONNECTING
        if (stage == WebRtcConnectionStage.CONNECTING &&
            (current == WebRtcConnectionStage.CONNECTED || current == WebRtcConnectionStage.ENDED || current == WebRtcConnectionStage.FAILED)
        ) {
            return
        }
        if (current == WebRtcConnectionStage.ENDED && stage != WebRtcConnectionStage.ENDED) {
            return
        }

        if (stage == WebRtcConnectionStage.FAILED &&
            peerConnectionReady &&
            (hasRemoteOffer || hasRemoteAnswer || !isIncoming) &&
            attemptIceRestart(force = true)
        ) {
            _uiState.value = _uiState.value.copy(stage = WebRtcConnectionStage.RECONNECTING)
            startConnectingWatchdog()
            return
        }

        if (stage == WebRtcConnectionStage.RECONNECTING) {
            startDisconnectedRecoveryTimer()
        } else if (stage == WebRtcConnectionStage.CONNECTED ||
            stage == WebRtcConnectionStage.ENDED ||
            stage == WebRtcConnectionStage.FAILED
        ) {
            disconnectedRecoveryJob?.cancel()
            disconnectedRecoveryJob = null
            if (stage == WebRtcConnectionStage.CONNECTED) {
                iceRestartAttempts = 0
            }
        }

        if (stage == WebRtcConnectionStage.CONNECTING ||
            stage == WebRtcConnectionStage.CONNECTED ||
            stage == WebRtcConnectionStage.ENDED ||
            stage == WebRtcConnectionStage.FAILED
        ) {
            statusPollJob?.cancel()
            ringTimeoutJob?.cancel()
            onStopIncomingAlert(activeCallId)
        }
        if (stage == WebRtcConnectionStage.CONNECTING) {
            startConnectingWatchdog()
        } else {
            connectingWatchdogJob?.cancel()
        }
        if (stage == WebRtcConnectionStage.CONNECTED ||
            stage == WebRtcConnectionStage.ENDED ||
            stage == WebRtcConnectionStage.FAILED
        ) {
            signalPollJob?.cancel()
            offerRetryJob?.cancel()
            acceptRetryJob?.cancel()
        }

        val isTerminal = stage == WebRtcConnectionStage.ENDED || stage == WebRtcConnectionStage.FAILED
        if (isTerminal) {
            socketManager.setCallUrgent(false)
            webRtcManager.setLowLightBoost(false)
        }
        _uiState.value = _uiState.value.copy(
            stage = stage,
            isRingLightOn = if (isTerminal) false else _uiState.value.isRingLightOn
        )
        if (stage == WebRtcConnectionStage.CONNECTED && durationJob == null) {
            durationJob = viewModelScope.launch {
                while (isActive) {
                    delay(1000)
                    _uiState.value = _uiState.value.copy(
                        durationSeconds = _uiState.value.durationSeconds + 1
                    )
                }
            }
        }
    }

    private fun startDisconnectedRecoveryTimer() {
        if (disconnectedRecoveryJob?.isActive == true) return
        disconnectedRecoveryJob = viewModelScope.launch {
            delay(3_000L)
            if (_uiState.value.stage == WebRtcConnectionStage.RECONNECTING && networkMonitor.isOnline.value) {
                recoverCallAfterNetworkChange(reason = "disconnected_timeout")
            }
            delay(6_000L)
            if (_uiState.value.stage == WebRtcConnectionStage.RECONNECTING && networkMonitor.isOnline.value) {
                recoverCallAfterNetworkChange(reason = "disconnected_retry")
            }
        }
    }

    private fun startConnectingWatchdog() {
        if (connectingWatchdogJob?.isActive == true) return
        connectingWatchdogJob = viewModelScope.launch {
            delay(12_000L)
            if (_uiState.value.stage == WebRtcConnectionStage.CONNECTING) {
                if (!isIncoming && peerConnectionReady) {
                    webRtcManager.createAndSendOffer(iceRestart = true)
                } else if (isIncoming && !hasRemoteOffer) {
                    sendAcceptSignal()
                }
            }
            delay(23_000L)
            if (_uiState.value.stage == WebRtcConnectionStage.CONNECTING) {
                signalPollJob?.cancel()
                if (activeCallId.isNotBlank()) {
                    runCatching { callRepository.updateCallState(activeCallId, "end") }
                    emitCallSignal(
                        "call.end",
                        JSONObject().apply {
                            put("callId", activeCallId)
                            put("conversationId", conversationId)
                            put("targetUserId", peerUserId)
                        }
                    )
                }
                webRtcManager.setLowLightBoost(false)
                webRtcManager.endSession()
                _uiState.value = _uiState.value.copy(
                    stage = WebRtcConnectionStage.FAILED,
                    isRingLightOn = false,
                    error = AppError.CallFailure
                )
            }
        }
    }

    private fun listenToSignaling() {
        viewModelScope.launch {
            socketManager.events.collect { event ->
                when (event) {
                    is RealtimeEvent.PresenceChanged -> {
                        if (event.userId == peerUserId) {
                            _uiState.value = _uiState.value.copy(
                                peerIsOnline = event.isOnline,
                                peerLastSeenMs = event.lastSeenMs ?: _uiState.value.peerLastSeenMs
                            )
                        }
                    }
                    is RealtimeEvent.CallMissed -> {
                        if (activeCallId.isNotBlank() && event.callId == activeCallId) {
                            cancelAllTimers()
                            onStopIncomingAlert(activeCallId)
                            webRtcManager.setLowLightBoost(false)
                            webRtcManager.endSession()
                            _uiState.value = _uiState.value.copy(
                                stage = WebRtcConnectionStage.ENDED,
                                isRingLightOn = false
                            )
                        }
                    }
                    is RealtimeEvent.CallStateChanged -> {
                        if (activeCallId.isNotBlank() && event.callId == activeCallId) {
                            when (event.status) {
                                "accepted" -> if (!isIncoming) {
                                    handlePeerAccepted()
                                }
                                "rejected", "ended", "missed" -> {
                                    cancelAllTimers()
                                    onStopIncomingAlert(activeCallId)
                                    webRtcManager.setLowLightBoost(false)
                                    webRtcManager.endSession()
                                    _uiState.value = _uiState.value.copy(
                                        stage = WebRtcConnectionStage.ENDED,
                                        isRingLightOn = false
                                    )
                                }
                            }
                        }
                    }
                    is RealtimeEvent.CallSignal -> {
                        if (activeCallId.isBlank() || event.callId != activeCallId) return@collect
                        when (event.type) {
                            "call.ringing" -> {
                                if (_uiState.value.stage == WebRtcConnectionStage.CALLING) {
                                    _uiState.value = _uiState.value.copy(stage = WebRtcConnectionStage.RINGING)
                                }
                            }
                            "call.accept" -> {
                                if (!isIncoming) {
                                    handlePeerAccepted()
                                }
                            }
                            "call.offer" -> {
                                val sdp = event.payload.optString("sdp")
                                if (sdp.isNotBlank()) {
                                    acceptRetryJob?.cancel()
                                    if (peerConnectionReady) {
                                        hasRemoteOffer = true
                                        webRtcManager.handleRemoteOfferAndSendAnswer(sdp)
                                    } else {
                                        pendingOfferSdp = sdp
                                    }
                                }
                            }
                            "call.answer" -> {
                                val sdp = event.payload.optString("sdp")
                                if (sdp.isNotBlank()) {
                                    hasRemoteAnswer = true
                                    offerRetryJob?.cancel()
                                    webRtcManager.handleRemoteAnswer(sdp)
                                }
                            }
                            "call.ice" -> {
                                val sdpMid = event.payload.opt("sdpMid")
                                    ?.takeIf { it !== JSONObject.NULL }
                                    ?.toString()
                                    ?: ""
                                val mLineIdx = event.payload.optInt("sdpMLineIndex", 0)
                                val cand = event.payload.optString("candidate")
                                if (cand.isNotBlank()) {
                                    webRtcManager.handleRemoteIceCandidate(sdpMid, mLineIdx, cand)
                                }
                            }
                            "call.ice_restart" -> {
                                if (!isIncoming && peerConnectionReady) {
                                    lastIceRestartAtMs = System.currentTimeMillis()
                                    startSignalPolling(activeCallId)
                                    webRtcManager.createAndSendOffer(iceRestart = true)
                                }
                            }
                            "call.reject", "call.end" -> {
                                cancelAllTimers()
                                incomingHandled = true
                                onStopIncomingAlert(activeCallId)
                                webRtcManager.setLowLightBoost(false)
                                webRtcManager.endSession()
                                _uiState.value = _uiState.value.copy(
                                    stage = WebRtcConnectionStage.ENDED,
                                    isRingLightOn = false
                                )
                            }
                        }
                    }
                    is RealtimeEvent.BlockStatusChanged -> {
                        if ((event.actorUserId == peerUserId || event.targetUserId == peerUserId) && event.blockedBetween) {
                            cancelAllTimers()
                            incomingHandled = true
                            onStopIncomingAlert(activeCallId)
                            webRtcManager.setLowLightBoost(false)
                            webRtcManager.endSession()
                            _uiState.value = _uiState.value.copy(
                                stage = WebRtcConnectionStage.FAILED,
                                isRingLightOn = false,
                                error = AppError.UserBlocked
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun handlePeerAccepted() {
        statusPollJob?.cancel()
        ringTimeoutJob?.cancel()
        onStopIncomingAlert(activeCallId)
        val stage = _uiState.value.stage
        if (stage == WebRtcConnectionStage.CALLING || stage == WebRtcConnectionStage.RINGING) {
            _uiState.value = _uiState.value.copy(stage = WebRtcConnectionStage.CONNECTING)
            startConnectingWatchdog()
        }
        val now = System.currentTimeMillis()
        if (peerConnectionReady) {
            if (!offerSent) {
                lastPeerAcceptedHandledAtMs = now
                triggerCreateOfferOnce()
            } else if (!hasRemoteAnswer && (now - lastPeerAcceptedHandledAtMs) > 1_200L) {
                lastPeerAcceptedHandledAtMs = now
                webRtcManager.createAndSendOffer()
            }
        } else {
            pendingCreateOfferOnReady = true
        }
    }

    private fun triggerCreateOfferOnce() {
        if (offerSent) return
        offerSent = true
        webRtcManager.createAndSendOffer()
        startOfferRetryIfNoAnswer()
    }

    private fun startOfferRetryIfNoAnswer() {
        offerRetryJob?.cancel()
        offerRetryJob = viewModelScope.launch {
            for (waitMs in listOf(1_200L, 2_200L, 3_200L, 4_500L)) {
                delay(waitMs)
                if (hasRemoteAnswer || _uiState.value.stage != WebRtcConnectionStage.CONNECTING) {
                    break
                }
                if (peerConnectionReady) {
                    webRtcManager.createAndSendOffer()
                }
            }
        }
    }

    private fun cancelAllTimers() {
        statusPollJob?.cancel()
        signalPollJob?.cancel()
        ringTimeoutJob?.cancel()
        connectingWatchdogJob?.cancel()
        disconnectedRecoveryJob?.cancel()
        offerRetryJob?.cancel()
        acceptRetryJob?.cancel()
        durationJob?.cancel()
    }

    private fun defaultStunServers(): List<IceServerConfig> = listOf(
        IceServerConfig(
            urls = listOf(
                "stun:stun.cloudflare.com:3478",
                "stun:stun.l.google.com:19302",
                "stun:stun1.l.google.com:19302",
                "stun:stun2.l.google.com:19302"
            )
        )
    )

    override fun onCleared() {
        super.onCleared()
        cancelAllTimers()
        socketManager.setCallUrgent(false)
        onStopIncomingAlert(activeCallId)
        webRtcManager.release()
    }

    private companion object {
        const val MAX_ICE_RESTARTS = 5
        const val ICE_RESTART_COOLDOWN_MS = 2_500L
        const val ICE_CACHE_TURN_TTL_MS = 20 * 60 * 1000L
        const val ICE_CACHE_STUN_TTL_MS = 30 * 1000L

        @Volatile
        private var sharedIceCache: Pair<List<IceServerConfig>, Boolean>? = null
        @Volatile
        private var sharedIceCacheExpiresAtMs: Long = 0L

        fun getCachedIceServersIfValid(): Pair<List<IceServerConfig>, Boolean>? {
            val cached = sharedIceCache ?: return null
            return if (System.currentTimeMillis() < sharedIceCacheExpiresAtMs) cached else null
        }

        fun putCachedIceServers(servers: List<IceServerConfig>, turnConfigured: Boolean) {
            sharedIceCache = servers to turnConfigured
            sharedIceCacheExpiresAtMs = System.currentTimeMillis() +
                if (turnConfigured) ICE_CACHE_TURN_TTL_MS else ICE_CACHE_STUN_TTL_MS
        }
    }
}
