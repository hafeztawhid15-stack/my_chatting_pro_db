package com.mychattingpro

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mychattingpro.core.network.RealtimeEvent
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.mychattingpro.core.datastore.AppPreferences
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.localization.ProvideAppLocalization
import com.mychattingpro.core.navigation.AppRoute
import com.mychattingpro.core.common.findActivity
import com.mychattingpro.core.theme.MyChattingProTheme
import com.mychattingpro.features.ai.GtsacmAiCallScreen
import com.mychattingpro.features.ai.GtsacmAiChatScreen
import com.mychattingpro.features.ai.GtsacmAiViewModel
import com.mychattingpro.features.auth.AuthViewModel
import com.mychattingpro.features.auth.CreateAccountScreen
import com.mychattingpro.features.auth.LoginScreen
import com.mychattingpro.features.auth.SplashScreen
import com.mychattingpro.features.auth.WelcomeScreen
import com.mychattingpro.features.calls.CallHistoryScreen
import com.mychattingpro.features.calls.CallHistoryViewModel
import com.mychattingpro.features.calls.CallScreen
import com.mychattingpro.features.calls.CallViewModel
import com.mychattingpro.features.chats.ChatsViewModel
import com.mychattingpro.features.chats.MainTabsScreen
import com.mychattingpro.features.messages.ChatDetailScreen
import com.mychattingpro.features.messages.ChatDetailViewModel
import com.mychattingpro.features.messages.MediaViewerScreen
import com.mychattingpro.features.notifications.AppNotificationManager
import com.mychattingpro.features.notifications.NotificationsScreen
import com.mychattingpro.features.notifications.FcmPushHelper
import com.mychattingpro.features.notifications.RealtimeSyncService
import com.mychattingpro.features.privatechat.PrivateChatViewModel
import com.mychattingpro.features.privatechat.PrivateChatsScreen
import com.mychattingpro.features.privatechat.PrivatePinScreen
import com.mychattingpro.features.profile.ProfileScreen
import com.mychattingpro.features.profile.ProfileViewModel
import com.mychattingpro.features.settings.ActiveDevicesScreen
import com.mychattingpro.features.settings.BlockedUsersScreen
import com.mychattingpro.features.settings.ChangeLoginPinScreen
import com.mychattingpro.features.settings.ForgotLoginPinScreen
import com.mychattingpro.features.settings.NotificationSettingsScreen
import com.mychattingpro.features.common.MaintenanceScreen
import com.mychattingpro.features.settings.OwnerActivityScreen
import com.mychattingpro.features.settings.OwnerWorldMapScreen
import com.mychattingpro.features.settings.RecoveryCodeScreen
import com.mychattingpro.features.settings.ServerRoomScreen
import com.mychattingpro.features.settings.SettingsViewModel
import com.mychattingpro.features.share.IncomingShareOverlay
import com.mychattingpro.features.share.IncomingSharePayload
import com.mychattingpro.features.share.IncomingShareParser
import com.mychattingpro.features.share.ShareTargetViewModel
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private data class PendingCallLaunch(
    val callId: String,
    val conversationId: String,
    val peerUserId: String,
    val peerName: String,
    val peerAvatarMediaId: String?,
    val isVideo: Boolean,
    val autoAccept: Boolean
)

class MainActivity : ComponentActivity() {
    private var pendingCallLaunch by mutableStateOf<PendingCallLaunch?>(null)
    private var pendingNavigationTarget by mutableStateOf<String?>(null)
    private var pendingConversationId by mutableStateOf<String?>(null)
    private var pendingIncomingShare by mutableStateOf<IncomingSharePayload?>(null)
    private var cachedHasSession = false
    private var cachedBackgroundSyncEnabled = false
    private var isInPipMode by mutableStateOf(false)
    private var pipCallActive = false
    private var pipCallIsVideo = false

    private fun buildVideoPipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return PictureInPictureParams.Builder().apply {
            setAspectRatio(Rational(3, 4))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setAutoEnterEnabled(autoEnter)
                setSeamlessResizeEnabled(true)
            }
        }.build()
    }

    private fun updateCallPipState(active: Boolean, isVideo: Boolean) {
        pipCallActive = active
        pipCallIsVideo = isVideo
        val hasPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (!hasPip) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                buildVideoPipParams(autoEnter = active && isVideo)?.let {
                    setPictureInPictureParams(it)
                }
            }
        }
    }

    private fun minimizeActiveCall(isVideo: Boolean) {
        val hasPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (isVideo && hasPip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val entered = runCatching {
                val params = buildVideoPipParams(autoEnter = true) ?: return
                enterPictureInPictureMode(params)
            }.getOrDefault(false)
            if (entered) return
        }
        runCatching { moveTaskToBack(true) }
    }

    private fun applyCallLockscreenFlags(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enabled)
            setTurnScreenOn(enabled)
        }
        if (enabled) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as MyChattingProApp
        val container = app.container
        handleLaunchIntent(intent, container)

        setContent {
            val prefs by container.prefsStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = AppPreferences(
                    language = container.prefsStore.latestLanguage,
                    themePreference = container.prefsStore.latestThemePreference
                )
            )
            val session by container.tokenStore.sessionFlow.collectAsStateWithLifecycle(
                initialValue = null
            )
            val isSessionLoaded by container.tokenStore.isSessionLoaded.collectAsStateWithLifecycle()

            LaunchedEffect(prefs.language) {
                Locale.setDefault(prefs.language.toLocale())
                container.notificationManager.createChannels(prefs.language)
            }

            LaunchedEffect(prefs.backgroundSyncEnabled, session?.userId, isSessionLoaded) {
                if (!isSessionLoaded) return@LaunchedEffect
                cachedHasSession = session != null
                cachedBackgroundSyncEnabled = prefs.backgroundSyncEnabled
                val fcmConfigured = FcmPushHelper.isConfigured(applicationContext)
                if (session != null) {
                    container.networkModule.realtimeSocketManager.start()
                    if (fcmConfigured) {
                        runCatching { container.authRepository.syncNotificationEndpoint() }
                    }
                } else {
                    container.networkModule.realtimeSocketManager.stop()
                }
                val useBackgroundFg = prefs.backgroundSyncEnabled &&
                    session != null &&
                    !fcmConfigured
                if (useBackgroundFg) {
                    RealtimeSyncService.start(applicationContext)
                } else {
                    RealtimeSyncService.stop(applicationContext)
                }
            }

            ProvideAppLocalization(language = prefs.language) {
                MyChattingProTheme(
                    themePreference = prefs.themePreference,
                    appFontScale = prefs.fontScale
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        MyChattingProNavRoot(
                            container = container,
                            pendingCallLaunch = pendingCallLaunch,
                            onCallLaunchConsumed = { pendingCallLaunch = null },
                            pendingNavigationTarget = pendingNavigationTarget,
                            onNavigationTargetConsumed = { pendingNavigationTarget = null },
                            pendingConversationId = pendingConversationId,
                            onConversationIdConsumed = { pendingConversationId = null },
                            pendingIncomingShare = pendingIncomingShare,
                            onClearIncomingShare = {
                                IncomingShareParser.cleanupStagedFiles(pendingIncomingShare)
                                pendingIncomingShare = null
                            },
                            isInPipMode = isInPipMode,
                            onUpdatePipState = ::updateCallPipState,
                            onMinimizeCall = ::minimizeActiveCall
                        )
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val container = (application as? MyChattingProApp)?.container ?: return
        LocaleManager.applyLanguageConfiguration(this, container.prefsStore.latestLanguage)
        LocaleManager.applyLanguageConfiguration(applicationContext, container.prefsStore.latestLanguage)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as? MyChattingProApp)?.container ?: return
        handleLaunchIntent(intent, container)
    }

    private fun handleLaunchIntent(intent: Intent?, container: AppContainer) {
        if (intent == null) return

        val rawShare = IncomingShareParser.extractRawShareData(intent)
        if (rawShare != null) {
            IncomingShareParser.markIntentConsumed(intent)
            lifecycleScope.launch {
                val staged = IncomingShareParser.stageRawShareData(applicationContext, rawShare)
                if (staged != null) {
                    IncomingShareParser.cleanupStagedFiles(pendingIncomingShare)
                    pendingIncomingShare = staged
                } else {
                    val msg = LocaleManager.localizedString(
                        applicationContext,
                        container.prefsStore,
                        R.string.share_unreadable_notice
                    )
                    Toast.makeText(
                        this@MainActivity,
                        msg,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            return
        }

        val navTarget = intent.getStringExtra(AppNotificationManager.EXTRA_NAVIGATE_TO)
        if (!navTarget.isNullOrBlank()) {
            pendingNavigationTarget = navTarget
            intent.removeExtra(AppNotificationManager.EXTRA_NAVIGATE_TO)
        }
        val callId = intent.getStringExtra(AppNotificationManager.EXTRA_CALL_ID).orEmpty()
        if (callId.isBlank()) {
            val convId = intent.getStringExtra(AppNotificationManager.EXTRA_CONVERSATION_ID)
            if (!convId.isNullOrBlank()) {
                pendingConversationId = convId
                intent.removeExtra(AppNotificationManager.EXTRA_CONVERSATION_ID)
            }
            return
        }

        // Immediately reveal activity over lockscreen when waking for an incoming call
        applyCallLockscreenFlags(true)

        val actionMode = intent.getStringExtra(AppNotificationManager.EXTRA_CALL_ACTION)
        val autoAccept = actionMode == AppNotificationManager.CALL_ACTION_ANSWER
        if (autoAccept) {
            container.stopIncomingCallAlert(callId)
        }

        val currentPrompt = container.incomingCall.value
        val conversationId = intent.getStringExtra(AppNotificationManager.EXTRA_CONVERSATION_ID)
            ?.takeIf { it.isNotBlank() }
            ?: currentPrompt?.conversationId.orEmpty()
        val callerId = intent.getStringExtra(AppNotificationManager.EXTRA_CALLER_ID)
            ?.takeIf { it.isNotBlank() }
            ?: currentPrompt?.callerId.orEmpty()
        val callerName = intent.getStringExtra(AppNotificationManager.EXTRA_CALLER_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: currentPrompt?.callerName
            ?: LocaleManager.localizedString(applicationContext, container.prefsStore.latestLanguage, R.string.app_name)
        val callerAvatar = intent.getStringExtra(AppNotificationManager.EXTRA_CALLER_AVATAR)
            ?: currentPrompt?.callerAvatarMediaId
        val isVideo = intent.getBooleanExtra(
            AppNotificationManager.EXTRA_IS_VIDEO,
            currentPrompt?.isVideo ?: false
        )

        container.consumeIncomingCallPrompt()
        pendingCallLaunch = PendingCallLaunch(
            callId = callId,
            conversationId = conversationId,
            peerUserId = callerId,
            peerName = callerName,
            peerAvatarMediaId = callerAvatar,
            isVideo = isVideo,
            autoAccept = autoAccept
        )
    }

    override fun onStart() {
        super.onStart()
        val container = (application as? MyChattingProApp)?.container ?: return
        container.scheduleLocalRetentionPurge()
        lifecycleScope.launch {
            container.checkSystemStatus()
        }
        if (cachedHasSession) {
            container.networkModule.realtimeSocketManager.sendPresencePing()
            lifecycleScope.launch {
                container.refreshSecurityAlertsAndNotify()
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pipCallActive && pipCallIsVideo && Build.VERSION.SDK_INT in Build.VERSION_CODES.O..Build.VERSION_CODES.R) {
            val hasPip = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            if (hasPip) {
                runCatching {
                    buildVideoPipParams(autoEnter = false)?.let { enterPictureInPictureMode(it) }
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            val container = (application as? MyChattingProApp)?.container ?: return
            if (!isInPipMode) {
                container.privateChatLockManager.lock()
            }
            if (cachedHasSession && !cachedBackgroundSyncEnabled && !container.isCallActive) {
                container.networkModule.realtimeSocketManager.pauseForBackground()
            }
        }
    }
}

@Composable
private fun MyChattingProNavRoot(
    container: AppContainer,
    pendingCallLaunch: PendingCallLaunch?,
    onCallLaunchConsumed: () -> Unit,
    pendingNavigationTarget: String?,
    onNavigationTargetConsumed: () -> Unit,
    pendingConversationId: String?,
    onConversationIdConsumed: () -> Unit,
    pendingIncomingShare: IncomingSharePayload?,
    onClearIncomingShare: () -> Unit,
    isInPipMode: Boolean,
    onUpdatePipState: (Boolean, Boolean) -> Unit,
    onMinimizeCall: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val incomingCall by container.incomingCall.collectAsStateWithLifecycle()
    val session by container.tokenStore.sessionFlow.collectAsStateWithLifecycle(
        initialValue = container.tokenStore.currentSessionOrNull()
    )
    val hasSavedOwnerKey by container.tokenStore.hasOwnerKeyFlow.collectAsStateWithLifecycle(initialValue = false)
    val isOwnerSession by container.isOwnerSession.collectAsStateWithLifecycle()
    val isMaintenanceMode by container.isMaintenanceMode.collectAsStateWithLifecycle()
    val appPrefs by container.prefsStore.preferencesFlow.collectAsStateWithLifecycle(
        initialValue = AppPreferences(
            language = container.prefsStore.latestLanguage,
            themePreference = container.prefsStore.latestThemePreference
        )
    )
    val coroutineScope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route.orEmpty()
    var activeCallScreenId by remember { mutableStateOf<String?>(null) }
    var ownerRecoveryBypass by remember { mutableStateOf(false) }
    var allowAuthAfterLogout by remember { mutableStateOf(false) }
    val officialWarningUnreadCount by container.officialWarningUnreadCount.collectAsStateWithLifecycle()
    val officialWarningLatestPreview by container.officialWarningLatestPreview.collectAsStateWithLifecycle()
    val officialWarningLatestAtMs by container.officialWarningLatestAtMs.collectAsStateWithLifecycle()

    LaunchedEffect(isMaintenanceMode) {
        if (!isMaintenanceMode) {
            ownerRecoveryBypass = false
            allowAuthAfterLogout = false
        }
    }

    LaunchedEffect(session?.userId) {
        if (session != null) {
            container.checkSystemStatus()
            container.refreshOfficialWarningsSummary()
            allowAuthAfterLogout = false
        } else {
            container.clearOwnerSession()
        }
    }

    LaunchedEffect(pendingIncomingShare?.shareId, session?.userId) {
        if (pendingIncomingShare != null && session == null) {
            if (container.tokenStore.getSession() == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.share_login_required_notice),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    LaunchedEffect(pendingNavigationTarget, session?.userId) {
        val target = pendingNavigationTarget ?: return@LaunchedEffect
        if (session == null) return@LaunchedEffect
        onNavigationTargetConsumed()
        when (target) {
            AppNotificationManager.NAV_ACTIVE_DEVICES -> {
                navController.navigate(AppRoute.ActiveDevices) {
                    launchSingleTop = true
                }
            }
            AppNotificationManager.NAV_NOTIFICATIONS -> {
                navController.navigate(AppRoute.Notifications) {
                    launchSingleTop = true
                }
            }
            AppNotificationManager.NAV_CALL_HISTORY -> {
                navController.navigate(AppRoute.CallHistory) {
                    launchSingleTop = true
                }
            }
            AppNotificationManager.NAV_OWNER_MONITOR -> {
                navController.navigate(AppRoute.OwnerActivity(initialTab = 0)) {
                    launchSingleTop = true
                }
            }
            AppNotificationManager.NAV_OWNER_REPORTS -> {
                navController.navigate(AppRoute.OwnerActivity(initialTab = 1)) {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(pendingConversationId, session?.userId) {
        val targetConvId = pendingConversationId ?: return@LaunchedEffect
        if (session == null) return@LaunchedEffect
        onConversationIdConsumed()
        var conv = container.database.conversationDao().getById(targetConvId)
        if (conv == null) {
            runCatching { container.chatRepository.refreshConversations() }
            conv = container.database.conversationDao().getById(targetConvId)
        }
        if (conv != null) {
            if (conv.isPrivate) {
                navController.navigate(AppRoute.PrivatePin) {
                    launchSingleTop = true
                }
            } else {
                navController.navigate(
                    AppRoute.ChatDetail(
                        conversationId = conv.id,
                        peerUserId = conv.peerUserId,
                        peerName = conv.peerDisplayName,
                        isPrivate = false
                    )
                ) {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        container.securityAlerts.collect { alert ->
            if (alert.alertType == "account_deleted" ||
                alert.alertType == "account_suspended" ||
                alert.alertType == "session_revoked" ||
                alert.alertType == "logout_all_devices"
            ) {
                val msg = alert.body.ifBlank { alert.title }.ifBlank {
                    context.getString(R.string.err_session_revoked)
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                navController.navigate(AppRoute.Welcome) {
                    popUpTo(0) { inclusive = true }
                }
            }
        }
    }

    LaunchedEffect(incomingCall) {
        val invite = incomingCall ?: return@LaunchedEffect
        // Consume navigation prompt ONLY — ringtone keeps playing until Accept, Reject, or Disconnect
        container.consumeIncomingCallPrompt()
        if (activeCallScreenId == invite.callId) {
            return@LaunchedEffect
        }
        navController.navigate(
            AppRoute.Call(
                callId = invite.callId,
                conversationId = invite.conversationId,
                peerUserId = invite.callerId,
                peerName = invite.callerName,
                peerAvatarMediaId = invite.callerAvatarMediaId,
                isVideo = invite.isVideo,
                isIncoming = true,
                autoAccept = false
            )
        ) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(pendingCallLaunch) {
        val launch = pendingCallLaunch ?: return@LaunchedEffect
        onCallLaunchConsumed()
        if (activeCallScreenId == launch.callId) {
            if (launch.autoAccept) {
                container.requestExternalCallAccept(launch.callId)
            }
            return@LaunchedEffect
        }
        navController.navigate(
            AppRoute.Call(
                callId = launch.callId,
                conversationId = launch.conversationId,
                peerUserId = launch.peerUserId,
                peerName = launch.peerName,
                peerAvatarMediaId = launch.peerAvatarMediaId,
                isVideo = launch.isVideo,
                isIncoming = true,
                autoAccept = launch.autoAccept
            )
        ) {
            launchSingleTop = true
        }
    }

    val authVm: AuthViewModel = viewModel(
        factory = singleVmFactory {
            AuthViewModel(
                authRepository = container.authRepository,
                prefsStore = container.prefsStore,
                simVerifier = container.simVerificationProvider
            )
        }
    )

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = AppRoute.Splash
        ) {
        composable<AppRoute.Splash> {
            SplashScreen(
                tokenStore = container.tokenStore,
                skipDelay = pendingCallLaunch != null || pendingConversationId != null || pendingNavigationTarget != null,
                onAuthenticated = {
                    navController.navigate(AppRoute.MainTabs) {
                        popUpTo(AppRoute.Splash) { inclusive = true }
                    }
                },
                onUnauthenticated = {
                    navController.navigate(AppRoute.Welcome) {
                        popUpTo(AppRoute.Splash) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.Welcome> {
            val prefs by container.prefsStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = AppPreferences(
                    language = container.prefsStore.latestLanguage,
                    themePreference = container.prefsStore.latestThemePreference
                )
            )
            WelcomeScreen(
                currentLanguage = prefs.language,
                onLanguageSelected = { authVm.setLanguage(it) },
                onNavigateToLogin = {
                    authVm.resetFlow()
                    navController.navigate(AppRoute.Login)
                },
                onNavigateToCreateAccount = {
                    authVm.resetFlow()
                    navController.navigate(AppRoute.CreateAccount)
                }
            )
        }

        composable<AppRoute.Login> {
            LoginScreen(
                viewModel = authVm,
                onBack = { navController.popBackStack() },
                onLoginSuccess = {
                    navController.navigate(AppRoute.MainTabs) {
                        popUpTo(AppRoute.Welcome) { inclusive = true }
                    }
                },
                onSwitchToCreateAccount = {
                    authVm.resetFlow()
                    navController.navigate(AppRoute.CreateAccount) {
                        popUpTo(AppRoute.Login) { inclusive = true }
                    }
                },
                onCreateAccountWithPhone = {
                    authVm.prepareCreateFromLogin()
                    navController.navigate(AppRoute.CreateAccount) {
                        popUpTo(AppRoute.Login) { inclusive = true }
                    }
                },
                onForgotPin = {
                    navController.navigate(AppRoute.ForgotLoginPin)
                }
            )
        }

        composable<AppRoute.CreateAccount> {
            CreateAccountScreen(
                viewModel = authVm,
                onBack = { navController.popBackStack() },
                onAccountCreated = {
                    navController.navigate(AppRoute.MainTabs) {
                        popUpTo(AppRoute.Welcome) { inclusive = true }
                    }
                },
                onSwitchToLogin = {
                    authVm.resetFlow()
                    navController.navigate(AppRoute.Login) {
                        popUpTo(AppRoute.CreateAccount) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.MainTabs> {
            val chatsVm: ChatsViewModel = viewModel(
                factory = singleVmFactory {
                    ChatsViewModel(
                        chatRepository = container.chatRepository,
                        tokenStore = container.tokenStore,
                        prefsStore = container.prefsStore,
                        networkMonitor = container.networkModule.networkMonitor,
                        socketManager = container.networkModule.realtimeSocketManager,
                        safetyRepository = container.safetyRepository,
                        authRepository = container.authRepository,
                        notificationManager = container.notificationManager,
                        appContext = container.appContext
                    )
                }
            )
            val settingsVm: SettingsViewModel = viewModel(
                factory = singleVmFactory {
                    SettingsViewModel(
                        appContext = container.appContext,
                        prefsStore = container.prefsStore,
                        tokenStore = container.tokenStore,
                        authRepository = container.authRepository,
                        safetyRepository = container.safetyRepository,
                        ownerRepository = container.ownerRepository,
                        privateChatRepository = container.privateChatRepository,
                        appUpdateChecker = container.appUpdateChecker,
                        onServerStatusChanged = { isOnline, updatedAtMs ->
                            container.setMaintenanceMode(isOffline = !isOnline, updatedAtMs = updatedAtMs)
                        }
                    )
                }
            )

            MainTabsScreen(
                chatsViewModel = chatsVm,
                settingsViewModel = settingsVm,
                networkModule = container.networkModule,
                onOpenProfile = { navController.navigate(AppRoute.Profile) },
                onOpenConversation = { conv ->
                    navController.navigate(
                        AppRoute.ChatDetail(
                            conversationId = conv.id,
                            peerUserId = conv.peerUserId,
                            peerName = conv.peerDisplayName,
                            isPrivate = false
                        )
                    )
                },
                onOpenBlockedUsers = { navController.navigate(AppRoute.BlockedUsers) },
                onOpenActiveDevices = { navController.navigate(AppRoute.ActiveDevices) },
                onOpenOwnerMonitor = { navController.navigate(AppRoute.OwnerActivity(initialTab = 0)) },
                onOpenOwnerReports = { navController.navigate(AppRoute.OwnerActivity(initialTab = 1)) },
                isOwner = session != null && isOwnerSession,
                onOpenGtsacmAi = { navController.navigate(AppRoute.GtsacmAiChat) },
                onOpenPrivateChat = { navController.navigate(AppRoute.PrivatePin) },
                onOpenNotifications = { navController.navigate(AppRoute.Notifications) },
                onOpenCallHistory = { navController.navigate(AppRoute.CallHistory) },
                onOpenNotificationSettings = { navController.navigate(AppRoute.NotificationSettings) },
                onOpenChangeLoginPin = { navController.navigate(AppRoute.ChangeLoginPin) },
                onOpenRecoveryCode = { navController.navigate(AppRoute.RecoveryCode) },
                onOpenForgotLoginPin = { navController.navigate(AppRoute.ForgotLoginPin) },
                officialWarningUnreadCount = officialWarningUnreadCount,
                officialWarningPreview = officialWarningLatestPreview,
                officialWarningAtMs = officialWarningLatestAtMs,
                onOpenOfficialWarningsChat = { navController.navigate(AppRoute.OfficialWarningsChat) },
                onLoggedOutOrDeleted = {
                    navController.navigate(AppRoute.Welcome) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.ChatDetail> { backStackEntry ->
            val route = backStackEntry.toRoute<AppRoute.ChatDetail>()
            DisposableEffect(route.conversationId) {
                container.activeConversationId = route.conversationId
                onDispose {
                    if (container.activeConversationId == route.conversationId) {
                        container.activeConversationId = null
                    }
                }
            }

            val detailVm: ChatDetailViewModel = viewModel(
                key = "chat_detail_${route.conversationId}_${route.isPrivate}",
                factory = singleVmFactory {
                    ChatDetailViewModel(
                        context = container.appContext,
                        conversationId = route.conversationId,
                        peerUserId = route.peerUserId,
                        chatRepository = container.chatRepository,
                        messageRepository = container.messageRepository,
                        safetyRepository = container.safetyRepository,
                        tokenStore = container.tokenStore,
                        prefsStore = container.prefsStore,
                        socketManager = container.networkModule.realtimeSocketManager,
                        okHttpClient = container.networkModule.okHttpClient,
                        networkMonitor = container.networkModule.networkMonitor,
                        isPrivate = route.isPrivate,
                        privateChatRepository = container.privateChatRepository,
                        callRepository = container.callRepository,
                        baseUrl = container.networkModule.baseUrl,
                        notificationManager = container.notificationManager
                    )
                }
            )

            val conv by detailVm.conversation.collectAsStateWithLifecycle()

            ChatDetailScreen(
                viewModel = detailVm,
                initialPeerName = route.peerName,
                networkModule = container.networkModule,
                onBack = { navController.popBackStack() },
                onStartAudioCall = {
                    navController.navigate(
                        AppRoute.Call(
                            callId = UUID.randomUUID().toString(),
                            conversationId = route.conversationId,
                            peerUserId = route.peerUserId,
                            peerName = conv?.peerDisplayName ?: route.peerName,
                            peerAvatarMediaId = conv?.peerAvatarMediaId,
                            isVideo = false,
                            isIncoming = false
                        )
                    )
                },
                onStartVideoCall = {
                    navController.navigate(
                        AppRoute.Call(
                            callId = UUID.randomUUID().toString(),
                            conversationId = route.conversationId,
                            peerUserId = route.peerUserId,
                            peerName = conv?.peerDisplayName ?: route.peerName,
                            peerAvatarMediaId = conv?.peerAvatarMediaId,
                            isVideo = true,
                            isIncoming = false
                        )
                    )
                },
                onOpenMediaViewer = { messageId, mediaId, mimeType, filename, isVideo, isMine ->
                    navController.navigate(
                        AppRoute.MediaViewer(
                            mediaId = mediaId,
                            mimeType = mimeType,
                            filename = filename,
                            isVideo = isVideo,
                            messageId = messageId,
                            isMine = isMine,
                            isPrivate = route.isPrivate
                        )
                    )
                },
                onPrivateLockedOut = {
                    navController.navigate(AppRoute.PrivatePin) {
                        launchSingleTop = true
                        popUpTo(AppRoute.MainTabs) { inclusive = false }
                    }
                }
            )
        }

        composable<AppRoute.PrivatePin> {
            val privateVm: PrivateChatViewModel = viewModel(
                factory = singleVmFactory {
                    PrivateChatViewModel(
                        privateChatRepository = container.privateChatRepository,
                        tokenStore = container.tokenStore,
                        prefsStore = container.prefsStore,
                        networkMonitor = container.networkModule.networkMonitor,
                        socketManager = container.networkModule.realtimeSocketManager,
                        safetyRepository = container.safetyRepository,
                        notificationManager = container.notificationManager,
                        appContext = container.appContext
                    )
                }
            )
            PrivatePinScreen(
                viewModel = privateVm,
                onBack = { navController.popBackStack() },
                onUnlocked = {
                    navController.navigate(AppRoute.PrivateChats) {
                        popUpTo(AppRoute.PrivatePin) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.PrivateChats> {
            val privateVm: PrivateChatViewModel = viewModel(
                factory = singleVmFactory {
                    PrivateChatViewModel(
                        privateChatRepository = container.privateChatRepository,
                        tokenStore = container.tokenStore,
                        prefsStore = container.prefsStore,
                        networkMonitor = container.networkModule.networkMonitor,
                        socketManager = container.networkModule.realtimeSocketManager,
                        safetyRepository = container.safetyRepository,
                        notificationManager = container.notificationManager,
                        appContext = container.appContext
                    )
                }
            )
            PrivateChatsScreen(
                viewModel = privateVm,
                networkModule = container.networkModule,
                onBackAndLock = {
                    privateVm.lockNow()
                    navController.popBackStack()
                },
                onLockedOut = {
                    navController.navigate(AppRoute.PrivatePin) {
                        launchSingleTop = true
                        popUpTo(AppRoute.MainTabs) { inclusive = false }
                    }
                },
                onOpenPrivateConversation = { conv ->
                    navController.navigate(
                        AppRoute.ChatDetail(
                            conversationId = conv.id,
                            peerUserId = conv.peerUserId,
                            peerName = conv.peerDisplayName,
                            isPrivate = true
                        )
                    )
                }
            )
        }

        composable<AppRoute.Profile> {
            val profileVm: ProfileViewModel = viewModel(
                factory = singleVmFactory {
                    ProfileViewModel(container.profileRepository, container.tokenStore)
                }
            )
            ProfileScreen(
                viewModel = profileVm,
                networkModule = container.networkModule,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.CallHistory> {
            val callHistoryVm: CallHistoryViewModel = viewModel(
                factory = singleVmFactory {
                    CallHistoryViewModel(container.callRepository, container.chatRepository, container.prefsStore)
                }
            )
            CallHistoryScreen(
                viewModel = callHistoryVm,
                networkModule = container.networkModule,
                onBack = { navController.popBackStack() },
                onStartCallback = { item, isVideo ->
                    navController.navigate(
                        AppRoute.Call(
                            callId = UUID.randomUUID().toString(),
                            conversationId = item.conversationId,
                            peerUserId = item.peerUserId,
                            peerName = item.peerDisplayName,
                            peerAvatarMediaId = item.peerAvatarMediaId,
                            isVideo = isVideo,
                            isIncoming = false
                        )
                    )
                }
            )
        }

        composable<AppRoute.Notifications> {
            NotificationsScreen(
                authRepository = container.authRepository,
                prefsStore = container.prefsStore,
                onBack = { navController.popBackStack() },
                onOpenActiveDevices = { navController.navigate(AppRoute.ActiveDevices) }
            )
        }

        composable<AppRoute.NotificationSettings> {
            val settingsVm = rememberSettingsVm(container)
            NotificationSettingsScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.ChangeLoginPin> {
            val settingsVm = rememberSettingsVm(container)
            ChangeLoginPinScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.RecoveryCode> {
            val settingsVm = rememberSettingsVm(container)
            RecoveryCodeScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.ForgotLoginPin> {
            val settingsVm = rememberSettingsVm(container)
            ForgotLoginPinScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
                onResetSuccess = {
                    navController.navigate(AppRoute.MainTabs) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.BlockedUsers> {
            val settingsVm = rememberSettingsVm(container)
            BlockedUsersScreen(
                viewModel = settingsVm,
                networkModule = container.networkModule,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.ActiveDevices> {
            val settingsVm = rememberSettingsVm(container)
            ActiveDevicesScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
                onLoggedOutAllDevices = {
                    navController.navigate(AppRoute.Welcome) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable<AppRoute.OwnerActivity>(
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) { backStackEntry ->
            val route = backStackEntry.toRoute<AppRoute.OwnerActivity>()
            val settingsVm = rememberSettingsVm(container)
            OwnerActivityScreen(
                viewModel = settingsVm,
                initialTab = route.initialTab,
                onBack = {
                    if (backStackEntry.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) {
                        navController.popBackStack()
                    }
                },
                onOpenServerRoom = {
                    navController.navigate(AppRoute.OwnerServerRoom) {
                        launchSingleTop = true
                    }
                },
                onOpenWorldMap = {
                    navController.navigate(AppRoute.OwnerWorldMap) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable<AppRoute.OwnerWorldMap> { backStackEntry ->
            val ownerEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry<AppRoute.OwnerActivity>() }.getOrNull()
            }
            val settingsVm = rememberSettingsVm(container, ownerEntry ?: backStackEntry)
            OwnerWorldMapScreen(
                viewModel = settingsVm,
                onBack = {
                    if (backStackEntry.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) {
                        navController.popBackStack()
                    }
                }
            )
        }

        composable<AppRoute.OwnerServerRoom>(
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) { backStackEntry ->
            val ownerEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry<AppRoute.OwnerActivity>() }.getOrNull()
            }
            val settingsVm = rememberSettingsVm(container, ownerEntry ?: backStackEntry)
            ServerRoomScreen(
                viewModel = settingsVm,
                onBack = {
                    if (backStackEntry.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) {
                        val popped = navController.popBackStack()
                        if (!popped) {
                            navController.navigate(AppRoute.OwnerActivity(initialTab = 0)) {
                                launchSingleTop = true
                            }
                        }
                    }
                },
                onOpenOwnerMonitor = {
                    ownerRecoveryBypass = true
                    navController.navigate(AppRoute.OwnerActivity(initialTab = 0)) {
                        launchSingleTop = true
                    }
                }
            )
        }

        composable<AppRoute.Call> { backStackEntry ->
            val route = backStackEntry.toRoute<AppRoute.Call>()
            val callContext = LocalContext.current
            val activity = remember(callContext) { callContext.findActivity() }
            DisposableEffect(route.callId) {
                activeCallScreenId = route.callId
                onDispose {
                    if (activeCallScreenId == route.callId) {
                        activeCallScreenId = null
                    }
                }
            }
            DisposableEffect(activity) {
                if (activity != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        activity.setShowWhenLocked(true)
                        activity.setTurnScreenOn(true)
                    } else {
                        @Suppress("DEPRECATION")
                        activity.window.addFlags(
                            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                        )
                    }
                }
                onDispose {
                    if (activity != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            activity.setShowWhenLocked(false)
                            activity.setTurnScreenOn(false)
                        } else {
                            @Suppress("DEPRECATION")
                            activity.window.clearFlags(
                                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                            )
                        }
                    }
                }
            }
            val callVm: CallViewModel = viewModel(
                key = "call_${route.callId}_${route.isIncoming}",
                factory = singleVmFactory {
                    CallViewModel(
                        context = container.appContext,
                        initialCallId = if (route.isIncoming) route.callId else "",
                        conversationId = route.conversationId,
                        peerUserId = route.peerUserId,
                        isVideo = route.isVideo,
                        isIncoming = route.isIncoming,
                        callRepository = container.callRepository,
                        socketManager = container.networkModule.realtimeSocketManager,
                        networkMonitor = container.networkModule.networkMonitor,
                        autoAccept = route.autoAccept,
                        onStopIncomingAlert = { cid ->
                            container.stopIncomingCallAlert(cid.ifBlank { route.callId })
                        },
                        chatRepository = container.chatRepository
                    )
                }
            )
            LaunchedEffect(route.callId, callVm) {
                container.externalCallAccept.collect { acceptedCallId ->
                    if (acceptedCallId == route.callId) {
                        callVm.acceptFromExternalTrigger()
                    }
                }
            }
            CallScreen(
                viewModel = callVm,
                peerName = route.peerName,
                peerAvatarMediaId = route.peerAvatarMediaId,
                networkModule = container.networkModule,
                isInPipMode = isInPipMode,
                onUpdatePipState = onUpdatePipState,
                onMinimizeCall = onMinimizeCall,
                onExitCall = {
                    onUpdatePipState(false, false)
                    container.stopIncomingCallAlert(route.callId)
                    navController.popBackStack()
                }
            )
        }

        composable<AppRoute.MediaViewer> { backStackEntry ->
            val route = backStackEntry.toRoute<AppRoute.MediaViewer>()
            MediaViewerScreen(
                mediaId = route.mediaId,
                filename = route.filename,
                isVideo = route.isVideo,
                messageId = route.messageId,
                isMine = route.isMine,
                isPrivate = route.isPrivate,
                networkModule = container.networkModule,
                messageRepository = container.messageRepository,
                privateChatRepository = container.privateChatRepository,
                onBack = { navController.popBackStack() }
            )
        }

        composable<AppRoute.GtsacmAiChat> {
            val currentUserId = session?.userId.orEmpty()
            val aiVm: GtsacmAiViewModel = viewModel(
                key = "gtsacm_ai_chat_$currentUserId",
                factory = singleVmFactory {
                    GtsacmAiViewModel(
                        appContext = container.appContext,
                        apiService = container.networkModule.apiService,
                        userId = currentUserId,
                        currentLanguage = { container.prefsStore.latestLanguage },
                        networkMonitor = container.networkModule.networkMonitor
                    )
                }
            )
            GtsacmAiChatScreen(
                viewModel = aiVm,
                onBack = { navController.popBackStack() },
                onStartAudioCall = {
                    navController.navigate(AppRoute.GtsacmAiCall(isVideo = false))
                },
                onStartVideoCall = {
                    navController.navigate(AppRoute.GtsacmAiCall(isVideo = true))
                }
            )
        }

        composable<AppRoute.GtsacmAiCall> { backStackEntry ->
            val route = backStackEntry.toRoute<AppRoute.GtsacmAiCall>()
            val currentUserId = session?.userId.orEmpty()
            val prefs by container.prefsStore.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = AppPreferences(
                    language = container.prefsStore.latestLanguage,
                    themePreference = container.prefsStore.latestThemePreference
                )
            )
            val aiVm: GtsacmAiViewModel = viewModel(
                key = "gtsacm_ai_call_$currentUserId",
                factory = singleVmFactory {
                    GtsacmAiViewModel(
                        appContext = container.appContext,
                        apiService = container.networkModule.apiService,
                        userId = currentUserId,
                        currentLanguage = { container.prefsStore.latestLanguage },
                        networkMonitor = container.networkModule.networkMonitor
                    )
                }
            )
            GtsacmAiCallScreen(
                viewModel = aiVm,
                initialVideo = route.isVideo,
                appLanguage = prefs.language,
                onExitCall = { navController.popBackStack() }
            )
        }

        composable<AppRoute.OfficialWarningsChat> {
            com.mychattingpro.features.warnings.OfficialWarningsChatScreen(
                apiService = container.networkModule.apiService,
                incomingEvents = container.officialWarningEvents,
                language = appPrefs.language,
                onReadCleared = { container.clearOfficialWarningsUnreadLocal() },
                onBack = { navController.popBackStack() }
            )
        }
    }

        val activeShare = pendingIncomingShare
        if (activeShare != null && session != null) {
            val shareVm: ShareTargetViewModel = viewModel(
                factory = singleVmFactory {
                    ShareTargetViewModel(
                        chatRepository = container.chatRepository,
                        messageRepository = container.messageRepository
                    )
                }
            )
            IncomingShareOverlay(
                payload = activeShare,
                viewModel = shareVm,
                networkModule = container.networkModule,
                onCancel = onClearIncomingShare,
                onShareCompleted = { firstConv ->
                    onClearIncomingShare()
                    navController.navigate(
                        AppRoute.ChatDetail(
                            conversationId = firstConv.id,
                            peerUserId = firstConv.peerUserId,
                            peerName = firstConv.peerDisplayName,
                            isPrivate = firstConv.isPrivate
                        )
                    ) {
                        launchSingleTop = true
                    }
                }
            )
        }

        val isCurrentUserOwner = session != null && (isOwnerSession || hasSavedOwnerKey)
        val onAuthAfterLogout = allowAuthAfterLogout && (
            currentDestination?.hasRoute<AppRoute.Welcome>() == true ||
                currentDestination?.hasRoute<AppRoute.Login>() == true ||
                currentDestination?.hasRoute<AppRoute.ForgotLoginPin>() == true
            )
        val onOwnerAllowedRoute = isCurrentUserOwner && (
            currentDestination?.hasRoute<AppRoute.OwnerActivity>() == true ||
                currentDestination?.hasRoute<AppRoute.OwnerServerRoom>() == true ||
                currentDestination?.hasRoute<AppRoute.OwnerWorldMap>() == true ||
                (ownerRecoveryBypass && currentDestination?.hasRoute<AppRoute.Login>() == true)
            )
        if (isMaintenanceMode && !onOwnerAllowedRoute && !onAuthAfterLogout) {
            MaintenanceScreen(
                isOwner = isCurrentUserOwner,
                isLoggedIn = session != null,
                selectedLanguage = appPrefs.language,
                onLanguageSelected = { lang ->
                    coroutineScope.launch { container.prefsStore.setLanguage(lang) }
                },
                onCheckStatus = { container.checkSystemStatus() },
                onOpenServerRoom = {
                    ownerRecoveryBypass = true
                    val target = if (hasSavedOwnerKey) {
                        AppRoute.OwnerServerRoom
                    } else {
                        AppRoute.OwnerActivity(initialTab = 0)
                    }
                    navController.navigate(target) {
                        launchSingleTop = true
                    }
                },
                onLogout = {
                    coroutineScope.launch {
                        ownerRecoveryBypass = false
                        allowAuthAfterLogout = true
                        container.authRepository.logout()
                        navController.navigate(AppRoute.Welcome) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                },
                onExitApp = {
                    val activity = context.findActivity()
                    if (activity != null) {
                        runCatching { activity.finishAndRemoveTask() }
                            .onFailure { activity.finishAffinity() }
                    }
                }
            )
        }
    }
}

@Composable
private fun rememberSettingsVm(
    container: AppContainer,
    owner: androidx.lifecycle.ViewModelStoreOwner = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current!!
): SettingsViewModel {
    return viewModel(
        viewModelStoreOwner = owner,
        factory = singleVmFactory {
            SettingsViewModel(
                appContext = container.appContext,
                prefsStore = container.prefsStore,
                tokenStore = container.tokenStore,
                authRepository = container.authRepository,
                safetyRepository = container.safetyRepository,
                ownerRepository = container.ownerRepository,
                privateChatRepository = container.privateChatRepository,
                appUpdateChecker = container.appUpdateChecker,
                onServerStatusChanged = { isOnline, updatedAtMs ->
                    container.setMaintenanceMode(isOffline = !isOnline, updatedAtMs = updatedAtMs)
                }
            )
        }
    )
}

@Composable
private fun <T : ViewModel> singleVmFactory(creator: () -> T): ViewModelProvider.Factory {
    return rememberFactory(creator)
}

@Composable
private fun <T : ViewModel> rememberFactory(creator: () -> T): ViewModelProvider.Factory {
    return remember {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
                return creator() as VM
            }
        }
    }
}
