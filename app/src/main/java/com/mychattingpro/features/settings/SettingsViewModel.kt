package com.mychattingpro.features.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.common.Country
import com.mychattingpro.core.common.CountryCatalog
import com.mychattingpro.core.datastore.AppPreferences
import com.mychattingpro.core.datastore.AppPreferencesDataStore
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.core.security.StoredSession
import com.mychattingpro.core.theme.ThemePreference
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.models.ActiveDeviceSession
import com.mychattingpro.domain.models.AppUpdateInfo
import com.mychattingpro.domain.models.BlockedUser
import com.mychattingpro.domain.models.OwnerActivitySnapshot
import com.mychattingpro.domain.models.OwnerBannedPhonesSnapshot
import com.mychattingpro.domain.models.OwnerReportsSnapshot
import com.mychattingpro.domain.repository.AuthRepository
import com.mychattingpro.domain.repository.OwnerRepository
import com.mychattingpro.domain.repository.PrivateChatRepository
import com.mychattingpro.domain.repository.SafetyRepository
import com.mychattingpro.features.notifications.BackgroundSyncJobService
import com.mychattingpro.features.notifications.FcmPushHelper
import com.mychattingpro.features.notifications.RealtimeSyncService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoggingOut: Boolean = false,
    val isDeletingAccount: Boolean = false,
    val isWipingAllData: Boolean = false,
    val deletionCompletedNotice: String? = null,
    val error: AppError? = null,
    val securityNotice: String? = null,
    val blockedUsers: List<BlockedUser> = emptyList(),
    val isLoadingBlocked: Boolean = false,
    val unblockingUserId: String? = null,
    val activeSessions: List<ActiveDeviceSession> = emptyList(),
    val isLoadingSessions: Boolean = false,
    val revokingSessionId: String? = null,
    val isLoggingOutAllDevices: Boolean = false,
    val hasSavedOwnerKey: Boolean = false,
    val ownerActivity: OwnerActivitySnapshot? = null,
    val isLoadingOwnerActivity: Boolean = false,
    val isLoadingMoreOwnerUsers: Boolean = false,
    val ownerSearchQuery: String = "",
    val ownerUsersFilter: String = "all",
    val ownerError: AppError? = null,
    val ownerActiveTab: Int = 0,
    val ownerReportsFilter: String = "open",
    val ownerReportsSnapshot: OwnerReportsSnapshot? = null,
    val isLoadingOwnerReports: Boolean = false,
    val isLoadingMoreOwnerReports: Boolean = false,
    val ownerWarnings: List<com.mychattingpro.core.network.OwnerWarningItemDto> = emptyList(),
    val isLoadingOwnerWarnings: Boolean = false,
    val ownerBannedPhonesSnapshot: OwnerBannedPhonesSnapshot? = null,
    val isLoadingBannedPhones: Boolean = false,
    val isLoadingMoreBannedPhones: Boolean = false,
    val isUnbanningKey: String? = null,
    val isModeratingUserId: String? = null,
    val ownerNotice: String? = null,
    val hasPrivatePin: Boolean? = null,
    val isPrivatePinBusy: Boolean = false,
    val privatePinError: AppError? = null,
    val privatePinNoticeResId: Int? = null,
    // Login PIN Security & Recovery Code
    val isPinSecurityBusy: Boolean = false,
    val pinSecurityError: AppError? = null,
    val pinSecurityNoticeResId: Int? = null,
    val generatedRecoveryCode: String? = null,
    val resetPinSuccess: Boolean = false,
    // 4-step Email OTP PIN Reset
    val otpResetStep: Int = 1, // 1: Phone, 2: Email OTP (60s), 3: New PIN, 4: Confirm PIN
    val otpResetPhoneE164: String = "",
    val otpResetMaskedEmail: String = "",
    val otpResetDeadlineElapsedMs: Long = 0L,
    val otpResetToken: String = "",
    val otpResetUseRecoveryMode: Boolean = false,
    // App Update Check
    val isCheckingUpdate: Boolean = false,
    val appUpdateInfo: AppUpdateInfo? = null,
    val updateCheckError: String? = null,
    // Owner Server Room Master Switch
    val serverIsOnline: Boolean = true,
    val serverStatusUpdatedAtMs: Long = 0L,
    val isLoadingServerStatus: Boolean = false,
    val isTogglingServerStatus: Boolean = false
)

class SettingsViewModel(
    private val appContext: Context,
    private val prefsStore: AppPreferencesDataStore,
    private val tokenStore: EncryptedTokenStore,
    private val authRepository: AuthRepository,
    private val safetyRepository: SafetyRepository,
    private val ownerRepository: OwnerRepository,
    private val privateChatRepository: PrivateChatRepository? = null,
    private val appUpdateChecker: AppUpdateChecker? = null,
    private val onServerStatusChanged: ((isOnline: Boolean, updatedAtMs: Long) -> Unit)? = null
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = prefsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    val session: StateFlow<StoredSession?> = tokenStore.sessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val language: StateFlow<AppLanguage> = prefsStore.preferencesFlow
        .map { it.language }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), prefsStore.latestLanguage)

    val recentCountryIsos: StateFlow<List<String>> = prefsStore.preferencesFlow
        .map { it.recentCountryIsoCodes }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf("BD", "US", "GB"))

    @Volatile
    private var activeOwnerKey: String? = null

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun lStr(@StringRes resId: Int, vararg formatArgs: Any): String =
        LocaleManager.localizedString(appContext, prefsStore.latestLanguage, resId, *formatArgs)

    private suspend fun resolveOwnerKey(): String? {
        activeOwnerKey?.takeIf { it.isNotBlank() }?.let { return it }
        return tokenStore.getOwnerKey()?.trim()?.takeIf { it.isNotEmpty() }?.also {
            activeOwnerKey = it
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsStore.setLanguage(language) }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { prefsStore.setThemePreference(theme) }
    }

    // 14 Notification Settings Mutators
    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setNotificationsEnabled(enabled) }
    }

    fun setMessageNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setMessageNotificationsEnabled(enabled) }
    }

    fun setPrivateChatNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setPrivateChatNotificationsEnabled(enabled) }
    }

    fun setShowMessagePreview(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setShowMessagePreview(enabled) }
    }

    fun setMessageSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setMessageSoundEnabled(enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setVibrationEnabled(enabled) }
    }

    fun setInAppAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setInAppAlertsEnabled(enabled) }
    }

    fun setCallNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setCallNotificationsEnabled(enabled) }
    }

    fun setMissedCallNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setMissedCallNotificationsEnabled(enabled) }
    }

    fun setCallVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setCallVibrationEnabled(enabled) }
    }

    fun setSecurityAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setSecurityAlertsEnabled(enabled) }
    }

    fun setAccountAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAccountAlertsEnabled(enabled) }
    }

    fun setBackgroundSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setBackgroundSyncEnabled(enabled)
            if (enabled) {
                if (FcmPushHelper.isConfigured(appContext)) {
                    RealtimeSyncService.stop(appContext)
                    runCatching { authRepository.syncNotificationEndpoint() }
                } else {
                    RealtimeSyncService.start(appContext)
                }
                BackgroundSyncJobService.schedule(appContext)
            } else {
                RealtimeSyncService.stop(appContext)
                BackgroundSyncJobService.cancel(appContext)
            }
        }
    }

    fun saveUnifiedPushConfig(enabled: Boolean, endpointUrl: String) {
        viewModelScope.launch {
            prefsStore.setUnifiedPushConfig(enabled, endpointUrl)
            authRepository.syncNotificationEndpoint()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        securityNotice = lStr(R.string.notif_push_synced)
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(error = appErr)
                }
        }
    }

    fun checkForUpdates() {
        val checker = appUpdateChecker ?: return
        if (_uiState.value.isCheckingUpdate) return
        _uiState.value = _uiState.value.copy(
            isCheckingUpdate = true,
            appUpdateInfo = null,
            updateCheckError = null
        )
        viewModelScope.launch {
            checker.checkForUpdate()
                .onSuccess { info ->
                    _uiState.value = _uiState.value.copy(
                        isCheckingUpdate = false,
                        appUpdateInfo = info
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isCheckingUpdate = false,
                        updateCheckError = err.message ?: lStr(R.string.update_check_failed)
                    )
                }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.value = _uiState.value.copy(appUpdateInfo = null, updateCheckError = null)
    }

    fun logout(onDone: () -> Unit) {
        if (_uiState.value.isLoggingOut) return
        _uiState.value = _uiState.value.copy(isLoggingOut = true, error = null)
        viewModelScope.launch {
            RealtimeSyncService.stop(appContext)
            BackgroundSyncJobService.cancel(appContext)
            authRepository.logout()
            _uiState.value = _uiState.value.copy(isLoggingOut = false)
            onDone()
        }
    }

    fun logoutAllDevices(keepCurrent: Boolean, onAllLoggedOut: () -> Unit = {}) {
        if (_uiState.value.isLoggingOutAllDevices) return
        _uiState.value = _uiState.value.copy(isLoggingOutAllDevices = true, error = null)
        viewModelScope.launch {
            authRepository.logoutAllDevices(keepCurrent)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isLoggingOutAllDevices = false,
                        securityNotice = if (keepCurrent) {
                            lStr(R.string.logout_other_devices_success)
                        } else {
                            lStr(R.string.logout_all_devices_success)
                        }
                    )
                    if (!keepCurrent) {
                        RealtimeSyncService.stop(appContext)
                        BackgroundSyncJobService.cancel(appContext)
                        onAllLoggedOut()
                    } else {
                        loadActiveSessions()
                    }
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isLoggingOutAllDevices = false,
                        error = appErr
                    )
                }
        }
    }

    fun changeLoginPin(currentPin: String, newPin: String, confirmNewPin: String) {
        if (currentPin.length != 5 || !currentPin.all { it.isDigit() } ||
            newPin.length != 5 || !newPin.all { it.isDigit() } ||
            confirmNewPin.length != 5 || !confirmNewPin.all { it.isDigit() }
        ) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPin)
            return
        }
        if (newPin != confirmNewPin) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.PinMismatch)
            return
        }
        if (_uiState.value.isPinSecurityBusy) return
        _uiState.value = _uiState.value.copy(isPinSecurityBusy = true, pinSecurityError = null)
        viewModelScope.launch {
            authRepository.changeLoginPin(currentPin, newPin, confirmNewPin)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityNoticeResId = R.string.login_pin_changed_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun generateRecoveryCode(currentPin: String) {
        if (currentPin.length != 5 || !currentPin.all { it.isDigit() }) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPin)
            return
        }
        if (_uiState.value.isPinSecurityBusy) return
        _uiState.value = _uiState.value.copy(isPinSecurityBusy = true, pinSecurityError = null)
        viewModelScope.launch {
            authRepository.generateRecoveryCode(currentPin)
                .onSuccess { code ->
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        generatedRecoveryCode = code,
                        pinSecurityNoticeResId = R.string.recovery_code_generated_notice
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun resetLoginPinWithRecoveryCode(
        country: Country,
        phoneInput: String,
        recoveryCode: String,
        newPin: String,
        confirmNewPin: String
    ) {
        val e164 = CountryCatalog.normalizeToE164(country, phoneInput)
        if (e164 == null) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPhone)
            return
        }
        val cleanCode = recoveryCode.trim().uppercase()
        if (cleanCode.length < 8) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidRecoveryCode)
            return
        }
        if (newPin.length != 5 || !newPin.all { it.isDigit() } ||
            confirmNewPin.length != 5 || !confirmNewPin.all { it.isDigit() }
        ) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPin)
            return
        }
        if (newPin != confirmNewPin) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.PinMismatch)
            return
        }
        if (_uiState.value.isPinSecurityBusy) return
        _uiState.value = _uiState.value.copy(isPinSecurityBusy = true, pinSecurityError = null)
        viewModelScope.launch {
            authRepository.resetLoginPinWithRecoveryCode(e164, cleanCode, newPin, confirmNewPin)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        resetPinSuccess = true,
                        pinSecurityNoticeResId = R.string.login_pin_reset_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun clearPinSecurityFeedback() {
        _uiState.value = _uiState.value.copy(
            pinSecurityError = null,
            pinSecurityNoticeResId = null,
            resetPinSuccess = false
        )
    }

    fun initOtpPinResetFlow() {
        _uiState.value = _uiState.value.copy(
            otpResetStep = 1,
            otpResetPhoneE164 = "",
            otpResetMaskedEmail = "",
            otpResetDeadlineElapsedMs = 0L,
            otpResetToken = "",
            otpResetUseRecoveryMode = false,
            pinSecurityError = null,
            pinSecurityNoticeResId = null,
            resetPinSuccess = false,
            isPinSecurityBusy = false
        )
    }

    fun toggleOtpResetRecoveryMode(useRecovery: Boolean) {
        _uiState.value = _uiState.value.copy(
            otpResetUseRecoveryMode = useRecovery,
            pinSecurityError = null
        )
    }

    fun requestPinResetOtp(country: Country, phoneInput: String, isResend: Boolean = false) {
        val e164 = CountryCatalog.normalizeToE164(country, phoneInput)
        if (e164 == null) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPhone)
            return
        }
        if (_uiState.value.isPinSecurityBusy) return
        _uiState.value = _uiState.value.copy(
            isPinSecurityBusy = true,
            pinSecurityError = null,
            pinSecurityNoticeResId = null
        )
        viewModelScope.launch {
            authRepository.requestPinResetOtp(e164)
                .onSuccess { challenge ->
                    val ttlSeconds = challenge.expiresInSeconds.coerceIn(1, 60)
                    val deadlineElapsed = android.os.SystemClock.elapsedRealtime() + ttlSeconds * 1000L
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        otpResetStep = 2,
                        otpResetPhoneE164 = e164,
                        otpResetMaskedEmail = challenge.maskedEmail,
                        otpResetDeadlineElapsedMs = deadlineElapsed,
                        otpResetToken = "",
                        pinSecurityError = null,
                        pinSecurityNoticeResId = if (isResend) R.string.pin_reset_otp_resent_notice else R.string.pin_reset_otp_sent_notice
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun verifyPinResetOtp(otpInput: String) {
        val state = _uiState.value
        val e164 = state.otpResetPhoneE164
        if (e164.isBlank()) {
            _uiState.value = state.copy(otpResetStep = 1, pinSecurityError = AppError.InvalidPhone)
            return
        }
        val cleanOtp = otpInput.trim()
        if (cleanOtp.length != 6 || !cleanOtp.all { it.isDigit() }) {
            _uiState.value = state.copy(pinSecurityError = AppError.InvalidOtp)
            return
        }
        if (state.otpResetDeadlineElapsedMs <= 0L ||
            android.os.SystemClock.elapsedRealtime() > state.otpResetDeadlineElapsedMs
        ) {
            _uiState.value = state.copy(pinSecurityError = AppError.OtpExpired)
            return
        }
        if (state.isPinSecurityBusy) return
        _uiState.value = state.copy(isPinSecurityBusy = true, pinSecurityError = null)
        viewModelScope.launch {
            authRepository.verifyPinResetOtp(e164, cleanOtp)
                .onSuccess { resetToken ->
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        otpResetStep = 3,
                        otpResetToken = resetToken,
                        pinSecurityError = null
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun advanceOtpResetToConfirmPin(newPin: String) {
        if (newPin.length != 5 || !newPin.all { it.isDigit() }) {
            _uiState.value = _uiState.value.copy(pinSecurityError = AppError.InvalidPin)
            return
        }
        _uiState.value = _uiState.value.copy(otpResetStep = 4, pinSecurityError = null)
    }

    fun stepBackOtpPinReset(): Boolean {
        val state = _uiState.value
        if (state.otpResetUseRecoveryMode) {
            _uiState.value = state.copy(otpResetUseRecoveryMode = false, pinSecurityError = null)
            return true
        }
        return when (state.otpResetStep) {
            4 -> {
                _uiState.value = state.copy(otpResetStep = 3, pinSecurityError = null)
                true
            }
            3 -> {
                _uiState.value = state.copy(otpResetStep = 2, pinSecurityError = null)
                true
            }
            2 -> {
                _uiState.value = state.copy(
                    otpResetStep = 1,
                    otpResetDeadlineElapsedMs = 0L,
                    otpResetToken = "",
                    pinSecurityError = null
                )
                true
            }
            else -> false
        }
    }

    fun confirmPinResetWithOtp(newPin: String, confirmNewPin: String) {
        val state = _uiState.value
        if (state.otpResetToken.isBlank()) {
            _uiState.value = state.copy(otpResetStep = 1, pinSecurityError = AppError.OtpExpired)
            return
        }
        if (newPin.length != 5 || !newPin.all { it.isDigit() } ||
            confirmNewPin.length != 5 || !confirmNewPin.all { it.isDigit() }
        ) {
            _uiState.value = state.copy(pinSecurityError = AppError.InvalidPin)
            return
        }
        if (newPin != confirmNewPin) {
            _uiState.value = state.copy(pinSecurityError = AppError.PinMismatch)
            return
        }
        if (state.isPinSecurityBusy) return
        _uiState.value = state.copy(isPinSecurityBusy = true, pinSecurityError = null)
        viewModelScope.launch {
            authRepository.confirmPinResetWithOtp(state.otpResetToken, newPin, confirmNewPin)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        otpResetToken = "",
                        otpResetDeadlineElapsedMs = 0L,
                        resetPinSuccess = true,
                        pinSecurityNoticeResId = R.string.login_pin_reset_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPinSecurityBusy = false,
                        otpResetStep = if (appErr is AppError.OtpExpired) 1 else _uiState.value.otpResetStep,
                        pinSecurityError = appErr
                    )
                }
        }
    }

    fun recordRecentCountry(iso2: String) {
        viewModelScope.launch { prefsStore.recordRecentCountry(iso2) }
    }

    fun deleteAccount(pin: String, confirmText: String = "DELETE") {
        if (pin.length != 5 || !pin.all { it.isDigit() }) {
            _uiState.value = _uiState.value.copy(error = AppError.InvalidPin)
            return
        }
        if (confirmText.trim().uppercase() != "DELETE") {
            _uiState.value = _uiState.value.copy(error = AppError.InvalidDeleteConfirmation)
            return
        }
        if (_uiState.value.isDeletingAccount) return
        _uiState.value = _uiState.value.copy(isDeletingAccount = true, error = null)
        viewModelScope.launch {
            val result = authRepository.deleteAccount(pin, confirmText.trim().uppercase())
            result.onSuccess { notice ->
                RealtimeSyncService.stop(appContext)
                BackgroundSyncJobService.cancel(appContext)
                _uiState.value = _uiState.value.copy(
                    isDeletingAccount = false,
                    deletionCompletedNotice = notice
                )
            }.onFailure { throwable ->
                val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(
                    isDeletingAccount = false,
                    error = appErr
                )
            }
        }
    }

    fun acknowledgeDeletionAndFinish(onDone: () -> Unit) {
        _uiState.value = _uiState.value.copy(deletionCompletedNotice = null)
        onDone()
    }

    fun wipeAllMediaAndChats() {
        if (_uiState.value.isWipingAllData) return
        _uiState.value = _uiState.value.copy(isWipingAllData = true, error = null)
        viewModelScope.launch {
            authRepository.wipeAllMediaAndChats()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isWipingAllData = false,
                        securityNotice = lStr(R.string.wipe_all_data_success)
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isWipingAllData = false,
                        error = appErr
                    )
                }
        }
    }


    fun loadBlockedUsers() {
        _uiState.value = _uiState.value.copy(isLoadingBlocked = true, error = null)
        viewModelScope.launch {
            safetyRepository.getBlockedUsers()
                .onSuccess { users ->
                    _uiState.value = _uiState.value.copy(
                        blockedUsers = users,
                        isLoadingBlocked = false
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isLoadingBlocked = false,
                        error = appErr
                    )
                }
        }
    }

    fun unblockUser(userId: String) {
        _uiState.value = _uiState.value.copy(unblockingUserId = userId, error = null)
        viewModelScope.launch {
            safetyRepository.unblockUser(userId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        blockedUsers = _uiState.value.blockedUsers.filterNot { it.userId == userId },
                        unblockingUserId = null
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        unblockingUserId = null,
                        error = appErr
                    )
                }
        }
    }

    fun loadActiveSessions() {
        _uiState.value = _uiState.value.copy(isLoadingSessions = true, error = null)
        viewModelScope.launch {
            authRepository.getActiveSessions()
                .onSuccess { sessions ->
                    _uiState.value = _uiState.value.copy(
                        activeSessions = sessions,
                        isLoadingSessions = false
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isLoadingSessions = false,
                        error = appErr
                    )
                }
        }
    }

    fun revokeSession(sessionId: String) {
        _uiState.value = _uiState.value.copy(revokingSessionId = sessionId, error = null)
        viewModelScope.launch {
            authRepository.revokeSession(sessionId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        activeSessions = _uiState.value.activeSessions.filterNot { it.sessionId == sessionId },
                        revokingSessionId = null
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        revokingSessionId = null,
                        error = appErr
                    )
                }
        }
    }

    fun initOwnerMonitor(initialTab: Int = 0) {
        val normalizedTab = if (initialTab in 0..2) initialTab else 0
        _uiState.value = _uiState.value.copy(ownerActiveTab = normalizedTab)
        viewModelScope.launch {
            val savedKey = resolveOwnerKey()
            if (!savedKey.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(hasSavedOwnerKey = true)
                fetchOwnerActivity(savedKey, page = 1, append = false)
                launch {
                    ownerRepository.fetchServerStatus(savedKey).onSuccess { status ->
                        _uiState.value = _uiState.value.copy(
                            serverIsOnline = status.isOnline,
                            serverStatusUpdatedAtMs = status.updatedAtMs
                        )
                        onServerStatusChanged?.invoke(status.isOnline, status.updatedAtMs)
                    }
                }
                if (normalizedTab == 1) {
                    fetchOwnerReportsInternal(savedKey, page = 1, append = false)
                } else if (normalizedTab == 2) {
                    fetchOwnerWarningsInternal(savedKey)
                }
            } else {
                _uiState.value = _uiState.value.copy(hasSavedOwnerKey = false, ownerActivity = null)
            }
        }
    }

    fun unlockAndLoadOwnerActivity(ownerKeyInput: String) {
        val key = ownerKeyInput.trim()
        if (key.isEmpty()) {
            _uiState.value = _uiState.value.copy(ownerError = AppError.InvalidOwnerKey)
            return
        }
        activeOwnerKey = key
        viewModelScope.launch {
            fetchOwnerActivity(key, page = 1, append = false, persistOnSuccess = true)
            if (_uiState.value.ownerActiveTab == 1 && _uiState.value.ownerActivity != null) {
                fetchOwnerReportsInternal(key, page = 1, append = false)
            }
        }
    }

    fun updateOwnerSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(ownerSearchQuery = query)
    }

    fun updateOwnerUsersFilter(filter: String) {
        val clean = when (filter) {
            "online" -> "online"
            "suspended" -> "suspended"
            else -> "all"
        }
        _uiState.value = _uiState.value.copy(
            ownerActiveTab = 0,
            ownerUsersFilter = clean,
            ownerError = null
        )
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerActivity = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            launch { fetchOwnerActivity(key, page = 1, append = false) }
            if (clean == "suspended") {
                launch { fetchBannedPhonesInternal(key, page = 1, append = false) }
            }
        }
    }

    fun openOwnerUsersMonitor(filter: String = "all") {
        val clean = when (filter) {
            "online" -> "online"
            "suspended" -> "suspended"
            else -> "all"
        }
        _uiState.value = _uiState.value.copy(
            ownerActiveTab = 0,
            ownerUsersFilter = clean,
            ownerError = null,
            ownerNotice = null
        )
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerActivity = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            launch { fetchOwnerActivity(key, page = 1, append = false) }
            if (clean == "suspended") {
                launch { fetchBannedPhonesInternal(key, page = 1, append = false) }
            }
        }
    }

    fun openSuspendedMonitor() {
        openOwnerUsersMonitor("suspended")
    }

    fun searchOwnerUsers() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerActivity = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            launch { fetchOwnerActivity(key, page = 1, append = false) }
            if (_uiState.value.ownerUsersFilter == "suspended" || _uiState.value.ownerBannedPhonesSnapshot != null) {
                launch { fetchBannedPhonesInternal(key, page = 1, append = false) }
            }
        }
    }

    fun refreshOwnerActivity() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerActivity = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            launch { fetchOwnerActivity(key, page = 1, append = false) }
            launch {
                ownerRepository.fetchServerStatus(key).onSuccess { status ->
                    _uiState.value = _uiState.value.copy(
                        serverIsOnline = status.isOnline,
                        serverStatusUpdatedAtMs = status.updatedAtMs
                    )
                    onServerStatusChanged?.invoke(status.isOnline, status.updatedAtMs)
                }
            }
            if (_uiState.value.ownerUsersFilter == "suspended" || _uiState.value.ownerBannedPhonesSnapshot != null) {
                launch { fetchBannedPhonesInternal(key, page = 1, append = false) }
            }
        }
    }

    fun loadMoreOwnerUsers() {
        val current = _uiState.value.ownerActivity ?: return
        if (!current.hasMore || _uiState.value.isLoadingMoreOwnerUsers) return
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingMoreOwnerUsers = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchOwnerActivity(key, page = current.page + 1, append = true)
        }
    }

    fun refreshBannedPhones() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingBannedPhones = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchBannedPhonesInternal(key, page = 1, append = false)
        }
    }

    fun loadMoreBannedPhones() {
        val current = _uiState.value.ownerBannedPhonesSnapshot ?: return
        if (!current.hasMore || _uiState.value.isLoadingMoreBannedPhones) return
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingMoreBannedPhones = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchBannedPhonesInternal(key, page = current.page + 1, append = true)
        }
    }

    private suspend fun fetchBannedPhonesInternal(
        ownerKey: String,
        page: Int,
        append: Boolean
    ) {
        _uiState.value = if (append) {
            _uiState.value.copy(isLoadingMoreBannedPhones = true, ownerError = null)
        } else {
            _uiState.value.copy(isLoadingBannedPhones = true, ownerError = null)
        }
        val query = _uiState.value.ownerSearchQuery
        ownerRepository.fetchBannedPhones(ownerKey = ownerKey, query = query, page = page, limit = 25)
            .onSuccess { snapshot ->
                val merged = if (append && _uiState.value.ownerBannedPhonesSnapshot != null) {
                    val existing = _uiState.value.ownerBannedPhonesSnapshot!!
                    val existingIds = existing.bannedPhones.map { it.banId }.toSet()
                    snapshot.copy(bannedPhones = existing.bannedPhones + snapshot.bannedPhones.filterNot { it.banId in existingIds })
                } else {
                    snapshot
                }
                _uiState.value = _uiState.value.copy(
                    ownerBannedPhonesSnapshot = merged,
                    isLoadingBannedPhones = false,
                    isLoadingMoreBannedPhones = false,
                    ownerError = null
                )
            }
            .onFailure { throwable ->
                val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                val shouldClearSavedKey = appErr is AppError.InvalidOwnerKey || appErr is AppError.OwnerAccessDenied
                if (shouldClearSavedKey) {
                    activeOwnerKey = null
                    tokenStore.saveOwnerKey(null)
                }
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = !shouldClearSavedKey && _uiState.value.hasSavedOwnerKey,
                    isLoadingBannedPhones = false,
                    isLoadingMoreBannedPhones = false,
                    ownerError = appErr
                )
            }
    }

    fun unbanOwnerPhone(banId: String?, userId: String?, displayLabel: String) {
        val actionKey = banId?.takeIf { it.isNotBlank() } ?: userId?.takeIf { it.isNotBlank() } ?: return
        if (_uiState.value.isUnbanningKey != null || _uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isUnbanningKey = actionKey, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isUnbanningKey = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            ownerRepository.unbanPhone(ownerKey = key, banId = banId, userId = userId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isUnbanningKey = null,
                        ownerNotice = lStr(R.string.owner_notice_phone_unbanned, displayLabel)
                    )
                    fetchOwnerActivity(key, page = 1, append = false)
                    fetchBannedPhonesInternal(key, page = 1, append = false)
                    if (_uiState.value.ownerReportsSnapshot != null || _uiState.value.ownerActiveTab == 1) {
                        fetchOwnerReportsInternal(key, page = 1, append = false)
                    }
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isUnbanningKey = null,
                        ownerError = appErr
                    )
                }
        }
    }

    private suspend fun fetchOwnerActivity(
        ownerKey: String,
        page: Int,
        append: Boolean,
        persistOnSuccess: Boolean = false
    ) {
        _uiState.value = if (append) {
            _uiState.value.copy(isLoadingMoreOwnerUsers = true, ownerError = null)
        } else {
            _uiState.value.copy(isLoadingOwnerActivity = true, ownerError = null)
        }

        val query = _uiState.value.ownerSearchQuery
        val status = _uiState.value.ownerUsersFilter
        ownerRepository.fetchOwnerActivityFiltered(
            ownerKey = ownerKey,
            query = query,
            status = status,
            page = page,
            limit = 20
        )
            .onSuccess { snapshot ->
                activeOwnerKey = ownerKey
                if (persistOnSuccess) {
                    tokenStore.saveOwnerKey(ownerKey)
                }
                val mergedSnapshot = if (append && _uiState.value.ownerActivity != null) {
                    val existing = _uiState.value.ownerActivity!!
                    val existingIds = existing.users.map { it.userId }.toSet()
                    val combinedUsers = existing.users + snapshot.users.filterNot { it.userId in existingIds }
                    snapshot.copy(users = combinedUsers)
                } else {
                    snapshot
                }
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = true,
                    ownerActivity = mergedSnapshot,
                    isLoadingOwnerActivity = false,
                    isLoadingMoreOwnerUsers = false,
                    ownerError = null
                )
            }
            .onFailure { throwable ->
                val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                val shouldClearSavedKey = appErr is AppError.InvalidOwnerKey || appErr is AppError.OwnerAccessDenied
                if (shouldClearSavedKey) {
                    activeOwnerKey = null
                    tokenStore.saveOwnerKey(null)
                }
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = !shouldClearSavedKey && _uiState.value.hasSavedOwnerKey,
                    isLoadingOwnerActivity = false,
                    isLoadingMoreOwnerUsers = false,
                    ownerError = appErr
                )
            }
    }

    fun selectOwnerTab(tab: Int) {
        val normalized = if (tab in 0..2) tab else 0
        _uiState.value = _uiState.value.copy(ownerActiveTab = normalized)
        when (normalized) {
            1 -> refreshOwnerReports()
            2 -> refreshOwnerWarnings()
        }
    }

    fun refreshOwnerWarnings() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerWarnings = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchOwnerWarningsInternal(key)
        }
    }

    private suspend fun fetchOwnerWarningsInternal(ownerKey: String) {
        _uiState.value = _uiState.value.copy(isLoadingOwnerWarnings = true, ownerError = null)
        ownerRepository.fetchOwnerWarnings(ownerKey)
            .onSuccess { list ->
                _uiState.value = _uiState.value.copy(
                    isLoadingOwnerWarnings = false,
                    ownerWarnings = list,
                    ownerError = null
                )
            }
            .onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                if (handleOwnerKeyFailure(appErr)) return@onFailure
                _uiState.value = _uiState.value.copy(
                    isLoadingOwnerWarnings = false,
                    ownerError = appErr
                )
            }
    }

    fun deleteOwnerWarning(warningId: String) {
        if (_uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isModeratingUserId = warningId, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isModeratingUserId = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            ownerRepository.deleteOwnerWarning(key, warningId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isModeratingUserId = null,
                        ownerWarnings = _uiState.value.ownerWarnings.filterNot { it.id == warningId },
                        ownerNotice = lStr(R.string.owner_warning_deleted_notice)
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isModeratingUserId = null,
                        ownerError = appErr
                    )
                }
        }
    }

    fun updateOwnerReportsFilter(filter: String) {
        val clean = when (filter) {
            "reviewed", "resolved", "dismissed", "all" -> filter
            else -> "open"
        }
        _uiState.value = _uiState.value.copy(ownerReportsFilter = clean)
        refreshOwnerReports()
    }

    fun refreshOwnerReports() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingOwnerReports = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchOwnerReportsInternal(key, page = 1, append = false)
        }
    }

    fun loadMoreOwnerReports() {
        val current = _uiState.value.ownerReportsSnapshot ?: return
        if (!current.hasMore || _uiState.value.isLoadingMoreOwnerReports) return
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingMoreOwnerReports = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            fetchOwnerReportsInternal(key, page = current.page + 1, append = true)
        }
    }

    private suspend fun fetchOwnerReportsInternal(
        ownerKey: String,
        page: Int,
        append: Boolean
    ) {
        _uiState.value = if (append) {
            _uiState.value.copy(isLoadingMoreOwnerReports = true, ownerError = null)
        } else {
            _uiState.value.copy(isLoadingOwnerReports = true, ownerError = null)
        }
        val filter = _uiState.value.ownerReportsFilter
        ownerRepository.fetchOwnerReports(ownerKey = ownerKey, status = filter, page = page, limit = 25)
            .onSuccess { snapshot ->
                val merged = if (append && _uiState.value.ownerReportsSnapshot != null) {
                    val existing = _uiState.value.ownerReportsSnapshot!!
                    val existingIds = existing.reports.map { it.reportId }.toSet()
                    snapshot.copy(reports = existing.reports + snapshot.reports.filterNot { it.reportId in existingIds })
                } else {
                    snapshot
                }
                _uiState.value = _uiState.value.copy(
                    ownerReportsSnapshot = merged,
                    isLoadingOwnerReports = false,
                    isLoadingMoreOwnerReports = false,
                    ownerError = null
                )
            }
            .onFailure { throwable ->
                val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                val shouldClearSavedKey = appErr is AppError.InvalidOwnerKey || appErr is AppError.OwnerAccessDenied
                if (shouldClearSavedKey) {
                    activeOwnerKey = null
                    tokenStore.saveOwnerKey(null)
                }
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = !shouldClearSavedKey && _uiState.value.hasSavedOwnerKey,
                    isLoadingOwnerReports = false,
                    isLoadingMoreOwnerReports = false,
                    ownerError = appErr
                )
            }
    }

    fun warnOwnerUser(
        userId: String,
        displayName: String,
        message: String,
        reportId: String? = null
    ) {
        if (_uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isModeratingUserId = userId, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isModeratingUserId = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            val effectiveMessage = message.trim().ifEmpty {
                lStr(R.string.owner_warn_default_message)
            }
            ownerRepository.warnUser(key, userId, effectiveMessage, reportId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isModeratingUserId = null,
                        ownerNotice = lStr(R.string.owner_notice_warn_sent, displayName)
                    )
                    fetchOwnerActivity(key, page = 1, append = false)
                    if (_uiState.value.ownerReportsSnapshot != null || _uiState.value.ownerActiveTab == 1) {
                        fetchOwnerReportsInternal(key, page = 1, append = false)
                    }
                    if (_uiState.value.ownerWarnings.isNotEmpty() || _uiState.value.ownerActiveTab == 2) {
                        fetchOwnerWarningsInternal(key)
                    }
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isModeratingUserId = null,
                        ownerError = appErr
                    )
                }
        }
    }

    fun suspendOwnerUser(
        userId: String,
        displayName: String,
        reason: String,
        reportId: String? = null
    ) {
        if (_uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isModeratingUserId = userId, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isModeratingUserId = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            val effectiveReason = reason.trim().ifEmpty {
                lStr(R.string.owner_suspend_default_reason)
            }
            ownerRepository.suspendUser(key, userId, effectiveReason, reportId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isModeratingUserId = null,
                        ownerNotice = lStr(R.string.owner_notice_user_suspended, displayName)
                    )
                    fetchOwnerActivity(key, page = 1, append = false)
                    if (_uiState.value.ownerUsersFilter == "suspended" || _uiState.value.ownerBannedPhonesSnapshot != null) {
                        fetchBannedPhonesInternal(key, page = 1, append = false)
                    }
                    if (_uiState.value.ownerReportsSnapshot != null || _uiState.value.ownerActiveTab == 1) {
                        fetchOwnerReportsInternal(key, page = 1, append = false)
                    }
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isModeratingUserId = null,
                        ownerError = appErr
                    )
                }
        }
    }

    fun unsuspendOwnerUser(userId: String, displayName: String) {
        if (_uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isModeratingUserId = userId, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isModeratingUserId = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            ownerRepository.unsuspendUser(key, userId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isModeratingUserId = null,
                        ownerNotice = lStr(R.string.owner_notice_user_unsuspended, displayName)
                    )
                    fetchOwnerActivity(key, page = 1, append = false)
                    if (_uiState.value.ownerUsersFilter == "suspended" || _uiState.value.ownerBannedPhonesSnapshot != null) {
                        fetchBannedPhonesInternal(key, page = 1, append = false)
                    }
                    if (_uiState.value.ownerReportsSnapshot != null || _uiState.value.ownerActiveTab == 1) {
                        fetchOwnerReportsInternal(key, page = 1, append = false)
                    }
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isModeratingUserId = null,
                        ownerError = appErr
                    )
                }
        }
    }

    fun updateOwnerReportStatus(reportId: String, status: String) {
        if (_uiState.value.isModeratingUserId != null) return
        _uiState.value = _uiState.value.copy(isModeratingUserId = reportId, ownerError = null, ownerNotice = null)
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isModeratingUserId = null,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            ownerRepository.updateOwnerReportStatus(key, reportId, status)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isModeratingUserId = null,
                        ownerNotice = lStr(R.string.owner_notice_report_updated)
                    )
                    fetchOwnerActivity(key, page = 1, append = false)
                    fetchOwnerReportsInternal(key, page = 1, append = false)
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isModeratingUserId = null,
                        ownerError = appErr
                    )
                }
        }
    }

    fun clearOwnerNotice() {
        _uiState.value = _uiState.value.copy(ownerNotice = null, ownerError = null)
    }

    fun lockOwnerMonitor() {
        activeOwnerKey = null
        viewModelScope.launch {
            tokenStore.saveOwnerKey(null)
            _uiState.value = _uiState.value.copy(
                hasSavedOwnerKey = false,
                ownerActivity = null,
                ownerReportsSnapshot = null,
                ownerWarnings = emptyList(),
                ownerBannedPhonesSnapshot = null,
                ownerActiveTab = 0,
                ownerUsersFilter = "all",
                ownerSearchQuery = "",
                ownerError = null,
                ownerNotice = null
            )
        }
    }

    fun loadPrivatePinStatus() {
        val repo = privateChatRepository ?: return
        viewModelScope.launch {
            repo.getPinStatus().onSuccess { status ->
                _uiState.value = _uiState.value.copy(hasPrivatePin = status.hasPrivatePin)
            }
        }
    }

    fun setupPrivatePinFromSettings(pin: String, confirmPin: String) {
        val repo = privateChatRepository ?: return
        if (pin.length != 5 || !pin.all { it.isDigit() } || confirmPin.length != 5 || !confirmPin.all { it.isDigit() }) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.InvalidPin)
            return
        }
        if (pin != confirmPin) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.PinMismatch)
            return
        }
        if (_uiState.value.isPrivatePinBusy) return
        _uiState.value = _uiState.value.copy(isPrivatePinBusy = true, privatePinError = null)
        viewModelScope.launch {
            repo.setupPrivatePin(pin, confirmPin)
                .onSuccess {
                    repo.lockPrivateChat()
                    _uiState.value = _uiState.value.copy(
                        hasPrivatePin = true,
                        isPrivatePinBusy = false,
                        privatePinError = null,
                        privatePinNoticeResId = R.string.private_pin_setup_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPrivatePinBusy = false,
                        privatePinError = appErr
                    )
                }
        }
    }

    fun changePrivatePin(oldPin: String, newPin: String, confirmNewPin: String) {
        val repo = privateChatRepository ?: return
        if (oldPin.length != 5 || !oldPin.all { it.isDigit() } ||
            newPin.length != 5 || !newPin.all { it.isDigit() } ||
            confirmNewPin.length != 5 || !confirmNewPin.all { it.isDigit() }
        ) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.InvalidPin)
            return
        }
        if (newPin != confirmNewPin) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.PinMismatch)
            return
        }
        if (_uiState.value.isPrivatePinBusy) return
        _uiState.value = _uiState.value.copy(isPrivatePinBusy = true, privatePinError = null)
        viewModelScope.launch {
            repo.changePrivatePin(oldPin, newPin, confirmNewPin)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        hasPrivatePin = true,
                        isPrivatePinBusy = false,
                        privatePinError = null,
                        privatePinNoticeResId = R.string.private_pin_change_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPrivatePinBusy = false,
                        privatePinError = appErr
                    )
                }
        }
    }

    fun resetPrivatePinWithLoginPin(loginPin: String, newPrivatePin: String, confirmNewPrivatePin: String) {
        val repo = privateChatRepository ?: return
        if (loginPin.length != 5 || !loginPin.all { it.isDigit() } ||
            newPrivatePin.length != 5 || !newPrivatePin.all { it.isDigit() } ||
            confirmNewPrivatePin.length != 5 || !confirmNewPrivatePin.all { it.isDigit() }
        ) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.InvalidPin)
            return
        }
        if (newPrivatePin != confirmNewPrivatePin) {
            _uiState.value = _uiState.value.copy(privatePinError = AppError.PinMismatch)
            return
        }
        if (_uiState.value.isPrivatePinBusy) return
        _uiState.value = _uiState.value.copy(isPrivatePinBusy = true, privatePinError = null)
        viewModelScope.launch {
            repo.resetPrivatePinWithAccountAuth(loginPin, newPrivatePin, confirmNewPrivatePin)
                .onSuccess {
                    repo.lockPrivateChat()
                    _uiState.value = _uiState.value.copy(
                        hasPrivatePin = true,
                        isPrivatePinBusy = false,
                        privatePinError = null,
                        privatePinNoticeResId = R.string.private_pin_reset_success
                    )
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(
                        isPrivatePinBusy = false,
                        privatePinError = appErr
                    )
                }
        }
    }

    fun clearPrivatePinFeedback() {
        _uiState.value = _uiState.value.copy(privatePinError = null, privatePinNoticeResId = null)
    }

    fun loadServerStatus() {
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isLoadingServerStatus = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(isLoadingServerStatus = true, ownerError = null)
            ownerRepository.fetchServerStatus(key)
                .onSuccess { status ->
                    _uiState.value = _uiState.value.copy(
                        serverIsOnline = status.isOnline,
                        serverStatusUpdatedAtMs = status.updatedAtMs,
                        isLoadingServerStatus = false,
                        ownerError = null
                    )
                    onServerStatusChanged?.invoke(status.isOnline, status.updatedAtMs)
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isLoadingServerStatus = false,
                        ownerError = appErr
                    )
                }
        }
    }

    fun toggleServerStatus(isOnline: Boolean) {
        if (_uiState.value.isTogglingServerStatus) return
        viewModelScope.launch {
            val key = resolveOwnerKey() ?: run {
                _uiState.value = _uiState.value.copy(
                    hasSavedOwnerKey = false,
                    isTogglingServerStatus = false,
                    ownerError = AppError.InvalidOwnerKey
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                isTogglingServerStatus = true,
                ownerError = null,
                ownerNotice = null
            )
            ownerRepository.setServerStatus(ownerKey = key, isOnline = isOnline)
                .onSuccess { status ->
                    _uiState.value = _uiState.value.copy(
                        serverIsOnline = status.isOnline,
                        serverStatusUpdatedAtMs = status.updatedAtMs,
                        isTogglingServerStatus = false,
                        ownerError = null,
                        ownerNotice = if (status.isOnline) {
                            lStr(R.string.server_room_turned_on_notice)
                        } else {
                            lStr(R.string.server_room_turned_off_notice)
                        }
                    )
                    onServerStatusChanged?.invoke(status.isOnline, status.updatedAtMs)
                }
                .onFailure { throwable ->
                    val appErr = (throwable as? AppException)?.appError ?: AppError.ServerError()
                    val cleared = handleOwnerKeyFailure(appErr)
                    _uiState.value = _uiState.value.copy(
                        hasSavedOwnerKey = !cleared && _uiState.value.hasSavedOwnerKey,
                        isTogglingServerStatus = false,
                        ownerError = appErr
                    )
                }
        }
    }

    private suspend fun handleOwnerKeyFailure(appErr: AppError): Boolean {
        val shouldClear = appErr is AppError.InvalidOwnerKey || appErr is AppError.OwnerAccessDenied
        if (shouldClear) {
            activeOwnerKey = null
            tokenStore.saveOwnerKey(null)
        }
        return shouldClear
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(
            error = null,
            ownerError = null,
            ownerNotice = null,
            privatePinError = null,
            securityNotice = null
        )
    }
}
