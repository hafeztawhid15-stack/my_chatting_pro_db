package com.mychattingpro.features.chats

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.common.CacheManager
import com.mychattingpro.core.common.findActivity
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.core.theme.OnlineGreen
import com.mychattingpro.core.theme.ReadTickCyan
import com.mychattingpro.domain.models.Conversation
import com.mychattingpro.domain.models.MessageStatus
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.features.ai.AiListPreview
import com.mychattingpro.features.ai.GtsacmAiOrb
import com.mychattingpro.features.ai.GtsacmAiSettingsStore
import com.mychattingpro.features.common.ConversationActionModals
import com.mychattingpro.features.common.ConversationActionsDropdownMenu
import com.mychattingpro.features.common.ConversationMenuCallbacks
import com.mychattingpro.features.common.LinkSafetyCheckerDialog
import com.mychattingpro.features.common.NetworkStatusBanner
import com.mychattingpro.features.common.PresenceBadge
import com.mychattingpro.features.common.UserAvatar
import com.mychattingpro.features.common.rememberConversationMenuController
import com.mychattingpro.features.notifications.AppNotificationManager
import kotlinx.coroutines.launch

private const val WEBSITE_URL = "https://sites.google.com/view/you-pr/%E0%A6%B9%E0%A6%AE"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    viewModel: ChatsViewModel,
    networkModule: NetworkModule,
    onOpenProfile: () -> Unit,
    onOpenConversation: (Conversation) -> Unit,
    onOpenPrivateChat: () -> Unit = {},
    onOpenOwnerMonitor: () -> Unit = {},
    onOpenOwnerReports: () -> Unit = {},
    isOwner: Boolean = false,
    onOpenGtsacmAi: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenCallHistory: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    officialWarningUnreadCount: Int = 0,
    officialWarningPreview: String? = null,
    officialWarningAtMs: Long = 0L,
    onOpenOfficialWarningsChat: () -> Unit = {}
) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val lastMessageStatuses by viewModel.lastMessageStatuses.collectAsStateWithLifecycle()
    val unreadAlertsCount by viewModel.unreadSecurityAlertsCount.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val socketState by viewModel.socketState.collectAsStateWithLifecycle()
    val peerProfileModal by viewModel.peerProfileModal.collectAsStateWithLifecycle()
    val actionNotice by viewModel.actionNotice.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val menuController = rememberConversationMenuController()

    val bgBannerDismissed by viewModel.bgAlertBannerDismissed.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()

    var hasPostNotifPermission by remember {
        mutableStateOf(AppNotificationManager.hasNotificationPermission(context))
    }
    var canUseFullScreenCalls by remember { mutableStateOf(AppNotificationManager.canUseFullScreenIntent(context)) }
    var ignoringBattery by remember { mutableStateOf(AppNotificationManager.isIgnoringBatteryOptimizations(context)) }
    var showBgReadinessDialog by remember { mutableStateOf(false) }

    LaunchedEffect(canUseFullScreenCalls, ignoringBattery) {
        if (canUseFullScreenCalls && ignoringBattery) {
            showBgReadinessDialog = false
        }
    }

    val currentUserId = session?.userId.orEmpty()
    val aiSettingsStore = remember(context) { GtsacmAiSettingsStore(context) }
    var aiListPreview by remember(currentUserId) { mutableStateOf(aiSettingsStore.loadListPreview(currentUserId)) }

    DisposableEffect(lifecycleOwner, aiSettingsStore, currentUserId) {
        val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            aiListPreview = aiSettingsStore.loadListPreview(currentUserId)
        }
        aiSettingsStore.registerChangeListener(prefListener)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
                aiListPreview = aiSettingsStore.loadListPreview(currentUserId)
                hasPostNotifPermission = AppNotificationManager.hasNotificationPermission(context)
                canUseFullScreenCalls = AppNotificationManager.canUseFullScreenIntent(context)
                ignoringBattery = AppNotificationManager.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            aiSettingsStore.unregisterChangeListener(prefListener)
        }
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showArchivedSection by remember { mutableStateOf(false) }
    var showLinkCheckerDialog by remember { mutableStateOf(false) }

    LaunchedEffect(actionNotice) {
        actionNotice?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearActionFeedback()
        }
    }

    LaunchedEffect(actionError) {
        actionError?.let {
            Toast.makeText(context, it.toLocalizedMessage(context), Toast.LENGTH_LONG).show()
            viewModel.clearActionFeedback()
        }
    }

    val conversationCallbacks = remember(viewModel, context) {
        ConversationMenuCallbacks(
            onViewPeerProfile = { conv -> viewModel.viewPeerProfile(context, conv) },
            onSetMute = { conv, untilMs -> viewModel.setMutedUntil(conv, untilMs) },
            onSetCustomSound = { conv, uri, label -> viewModel.setCustomSound(conv, uri, label) },
            onTogglePin = { conv -> viewModel.togglePin(conv) },
            onToggleMarkUnread = { conv -> viewModel.toggleMarkUnread(conv) },
            onToggleArchive = { conv -> viewModel.toggleArchive(conv) },
            onClearChat = { conv -> viewModel.clearChat(conv) },
            onToggleBlock = { conv -> viewModel.toggleBlockPeer(conv) },
            onReportUser = { conv, reason, details -> viewModel.reportPeer(conv, reason, details) },
            onDeleteChat = { conv -> viewModel.deleteChat(conv) },
            onMoveToPrivateChat = { conv -> viewModel.moveToPrivateChat(context, conv) }
        )
    }

    ConversationActionModals(
        controller = menuController,
        callbacks = conversationCallbacks,
        peerProfileState = peerProfileModal,
        onDismissPeerProfile = viewModel::dismissPeerProfile,
        networkModule = networkModule,
        language = language
    )

    if (showLinkCheckerDialog) {
        LinkSafetyCheckerDialog(
            isBengali = language == AppLanguage.BENGALI,
            onDismiss = { showLinkCheckerDialog = false }
        )
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text(stringResource(R.string.clear_cache_confirm_title)) },
            text = { Text(stringResource(R.string.clear_cache_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCacheDialog = false
                        scope.launch {
                            CacheManager.clearTemporaryCache(context)
                            Toast.makeText(
                                context,
                                context.getString(R.string.clear_cache_success),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.testTag("confirm_clear_cache_button")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBgReadinessDialog) {
        AlertDialog(
            onDismissRequest = { showBgReadinessDialog = false },
            modifier = Modifier.testTag("chats_bg_setup_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.chats_bg_setup_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.chats_bg_setup_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (canUseFullScreenCalls) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (canUseFullScreenCalls) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (canUseFullScreenCalls) R.string.notif_fullscreen_granted
                                    else R.string.notif_fullscreen_needed
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (canUseFullScreenCalls) {
                                Text(
                                    text = stringResource(R.string.chats_bg_setup_granted_badge),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                FilledTonalButton(
                                    onClick = {
                                        if (!AppNotificationManager.openFullScreenIntentSettings(context)) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.notif_settings_open_failed),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("chats_bg_setup_fullscreen_btn")
                                ) {
                                    Text(stringResource(R.string.chats_bg_setup_allow_btn))
                                }
                            }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (ignoringBattery) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (ignoringBattery) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (ignoringBattery) R.string.notif_battery_granted
                                    else R.string.notif_battery_restricted
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (ignoringBattery) {
                                Text(
                                    text = stringResource(R.string.chats_bg_setup_granted_badge),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                FilledTonalButton(
                                    onClick = {
                                        if (!AppNotificationManager.openBatteryOptimizationSettings(context)) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.notif_settings_open_failed),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("chats_bg_setup_battery_btn")
                                ) {
                                    Text(stringResource(R.string.chats_bg_setup_allow_btn))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBgReadinessDialog = false
                        onOpenNotificationSettings()
                    },
                    modifier = Modifier.testTag("chats_bg_setup_more_settings_btn")
                ) {
                    Text(stringResource(R.string.chats_bg_setup_more_settings))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBgReadinessDialog = false
                        viewModel.dismissBgAlertBanner()
                    },
                    modifier = Modifier.testTag("chats_bg_setup_not_now_btn")
                ) {
                    Text(stringResource(R.string.chats_bg_setup_done_btn))
                }
            }
        )
    }

    val activeConversations = remember(conversations) { conversations.filterNot { it.isArchived } }
    val archivedConversations = remember(conversations) { conversations.filter { it.isArchived } }
    val mergedActiveEntries = remember(activeConversations, aiListPreview.lastActivityAtMs, officialWarningAtMs) {
        val pinned = activeConversations
            .filter { it.isPinned }
            .sortedByDescending { it.lastMessageAtMs ?: 0L }
            .map { ChatsListEntry.Peer(it) }
        val unpinnedAndAi = buildList<ChatsListEntry> {
            activeConversations
                .filterNot { it.isPinned }
                .forEach { add(ChatsListEntry.Peer(it)) }
            add(ChatsListEntry.OfficialTawhid)
            add(ChatsListEntry.GtsacmAi)
        }.sortedByDescending { entry ->
            when (entry) {
                is ChatsListEntry.Peer -> entry.conversation.lastMessageAtMs ?: 0L
                ChatsListEntry.OfficialTawhid -> officialWarningAtMs
                ChatsListEntry.GtsacmAi -> aiListPreview.lastActivityAtMs
            }
        }
        pinned + unpinnedAndAi
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
        CenterAlignedTopAppBar(
            navigationIcon = {
                Box(modifier = Modifier.padding(start = 12.dp)) {
                    UserAvatar(
                        displayName = session?.displayName ?: "M",
                        avatarMediaId = session?.avatarMediaId,
                        networkModule = networkModule,
                        size = 40.dp,
                        onClick = onOpenProfile,
                        modifier = Modifier.testTag("chats_profile_avatar")
                    )
                }
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_art_clean),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                IconButton(
                    onClick = onOpenNotifications,
                    modifier = Modifier.testTag("chats_notifications_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadAlertsCount > 0) {
                                Badge {
                                    Text(
                                        text = if (unreadAlertsCount > 99) "99+" else unreadAlertsCount.toString()
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = stringResource(R.string.notif_center_title)
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("chats_three_dot_menu")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.menu_label)
                        )
                    }
                    // Top-right 3-dot Menu: Clear Cache, Details, Private Chat, App Usage Monitor (Owner)
                    com.mychattingpro.features.common.ReliableMenuDialog(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        alignment = Alignment.TopEnd
                    ) {
                        com.mychattingpro.features.common.ReliableMenuItem(
                            leadingIcon = {
                                GtsacmAiOrb(size = 24.dp, pulsing = false)
                            },
                            text = { Text(stringResource(R.string.gtsacm_ai_name)) },
                            onClick = {
                                menuExpanded = false
                                onOpenGtsacmAi()
                            },
                            modifier = Modifier.testTag("menu_gtsacm_ai")
                        )
                        com.mychattingpro.features.common.ReliableMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            text = { Text(stringResource(R.string.link_checker_title)) },
                            onClick = {
                                menuExpanded = false
                                showLinkCheckerDialog = true
                            },
                            modifier = Modifier.testTag("menu_link_checker")
                        )
                        com.mychattingpro.features.common.ReliableMenuItem(
                            text = { Text(stringResource(R.string.menu_clear_cache)) },
                            onClick = {
                                menuExpanded = false
                                showClearCacheDialog = true
                            },
                            modifier = Modifier.testTag("menu_clear_cache")
                        )
                        com.mychattingpro.features.common.ReliableMenuItem(
                            text = { Text(stringResource(R.string.menu_website)) },
                            onClick = {
                                menuExpanded = false
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE_URL)).apply {
                                    if (context.findActivity() == null) {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.err_no_browser),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.testTag("menu_website")
                        )
                        com.mychattingpro.features.common.ReliableMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            text = { Text(stringResource(R.string.call_history_title)) },
                            onClick = {
                                menuExpanded = false
                                onOpenCallHistory()
                            },
                            modifier = Modifier.testTag("menu_call_history")
                        )
                        com.mychattingpro.features.common.ReliableMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            text = { Text(stringResource(R.string.menu_private_chat)) },
                            onClick = {
                                menuExpanded = false
                                onOpenPrivateChat()
                            },
                            modifier = Modifier.testTag("menu_private_chat")
                        )
                        if (isOwner && session != null) {
                            com.mychattingpro.features.common.ReliableMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                text = { Text(stringResource(R.string.settings_owner_monitor)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenOwnerMonitor()
                                },
                                modifier = Modifier.testTag("menu_owner_monitor")
                            )
                        }
                    }
                }
            }
        )

        NetworkStatusBanner(isOnline = isOnline, socketState = socketState)

        val needsBgReadinessFix = notificationsEnabled &&
            hasPostNotifPermission &&
            (!canUseFullScreenCalls || !ignoringBattery)
        if (needsBgReadinessFix && bgBannerDismissed == false) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("chats_bg_readiness_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val bannerTitleRes = when {
                        !canUseFullScreenCalls && !ignoringBattery -> R.string.chats_bg_alert_missing_both_title
                        !canUseFullScreenCalls -> R.string.chats_bg_alert_missing_fullscreen_title
                        else -> R.string.chats_bg_alert_missing_battery_title
                    }
                    val bannerDescRes = when {
                        !canUseFullScreenCalls && !ignoringBattery -> R.string.chats_bg_alert_missing_both_desc
                        !canUseFullScreenCalls -> R.string.chats_bg_alert_missing_fullscreen_desc
                        else -> R.string.chats_bg_alert_missing_battery_desc
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(bannerTitleRes),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = stringResource(bannerDescRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = {
                            if (!canUseFullScreenCalls && !ignoringBattery) {
                                showBgReadinessDialog = true
                            } else if (!ignoringBattery) {
                                if (!AppNotificationManager.openBatteryOptimizationSettings(context)) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.notif_settings_open_failed),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } else if (!canUseFullScreenCalls) {
                                if (!AppNotificationManager.openFullScreenIntentSettings(context)) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.notif_settings_open_failed),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("chats_bg_readiness_fix_btn")
                    ) {
                        Text(stringResource(R.string.chats_bg_alert_fix_btn))
                    }
                    IconButton(
                        onClick = { viewModel.dismissBgAlertBanner() },
                        modifier = Modifier.testTag("chats_bg_readiness_dismiss_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.chats_bg_alert_dismiss_cd),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 88.dp)
        ) {
            item(key = "link_safety_checker_entry") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showLinkCheckerDialog = true }
                        .testTag("chats_link_checker_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = stringResource(R.string.link_checker_banner_title),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.link_checker_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.link_checker_banner_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (archivedConversations.isNotEmpty()) {
                item(key = "archived_header") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showArchivedSection = !showArchivedSection }
                            .testTag("archived_chats_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Archive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = stringResource(R.string.archived_chats_header, archivedConversations.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (showArchivedSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null
                            )
                        }
                    }
                    HorizontalDivider()
                }
                if (showArchivedSection) {
                    items(archivedConversations, key = { "arch_${it.id}" }) { conv ->
                        ConversationRow(
                            conversation = conv,
                            lastMessageStatus = lastMessageStatuses[conv.id],
                            isPhoneOnline = isOnline,
                            myUserId = session?.userId,
                            language = language,
                            networkModule = networkModule,
                            menuController = menuController,
                            menuCallbacks = conversationCallbacks,
                            onClick = { onOpenConversation(conv) }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 82.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    }
                }
            }

            items(
                items = mergedActiveEntries,
                key = { entry ->
                    when (entry) {
                        is ChatsListEntry.Peer -> entry.conversation.id
                        ChatsListEntry.OfficialTawhid -> "official_tawhid_sheikh_row"
                        ChatsListEntry.GtsacmAi -> "gtsacm_ai_row"
                    }
                }
            ) { entry ->
                when (entry) {
                    is ChatsListEntry.Peer -> {
                        val conv = entry.conversation
                        ConversationRow(
                            conversation = conv,
                            lastMessageStatus = lastMessageStatuses[conv.id],
                            isPhoneOnline = isOnline,
                            myUserId = session?.userId,
                            language = language,
                            networkModule = networkModule,
                            menuController = menuController,
                            menuCallbacks = conversationCallbacks,
                            onClick = { onOpenConversation(conv) }
                        )
                    }
                    ChatsListEntry.OfficialTawhid -> {
                        OfficialTawhidChatListRow(
                            previewText = officialWarningPreview,
                            lastAtMs = officialWarningAtMs,
                            unreadCount = officialWarningUnreadCount,
                            language = language,
                            onClick = onOpenOfficialWarningsChat
                        )
                    }
                    ChatsListEntry.GtsacmAi -> {
                        GtsacmAiChatListRow(
                            aiPreview = aiListPreview,
                            isPhoneOnline = isOnline,
                            language = language,
                            onClick = onOpenGtsacmAi
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 84.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }

            if (conversations.isEmpty()) {
                item(key = "empty_chats_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_chats),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(164.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.empty_chats_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.empty_chats_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        }

        Surface(
            onClick = onOpenGtsacmAi,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.scrim,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .testTag("chats_gtsacm_ai_fab")
        ) {
            GtsacmAiOrb(size = 64.dp, pulsing = true)
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    lastMessageStatus: MessageStatus?,
    isPhoneOnline: Boolean,
    myUserId: String?,
    language: AppLanguage,
    networkModule: NetworkModule,
    menuController: com.mychattingpro.features.common.ConversationMenuController,
    menuCallbacks: ConversationMenuCallbacks,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var rowMenuExpanded by remember { mutableStateOf(false) }
    val timeText = remember(conversation.lastMessageAtMs, language) {
        conversation.lastMessageAtMs?.let {
            DateTimeFormatters.formatChatListTime(context, it, language)
        }.orEmpty()
    }
    val hasUnread = conversation.unreadCount > 0 || conversation.markedUnread

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
            .testTag("chat_item_${conversation.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            displayName = conversation.peerDisplayName,
            avatarMediaId = conversation.peerAvatarMediaId,
            networkModule = networkModule,
            size = 54.dp,
            isOnline = conversation.peerIsOnline,
            showOfflineDot = true
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conversation.peerDisplayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    PresenceBadge(isOnline = conversation.peerIsOnline)
                }
                Spacer(modifier = Modifier.width(6.dp))
                if (conversation.isPinned) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = stringResource(R.string.chat_menu_pin),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (conversation.isMutedNow()) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsOff,
                        contentDescription = stringResource(R.string.chat_menu_mute),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasUnread) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isOwnLastMessage = conversation.lastMessageSenderId != null && conversation.lastMessageSenderId == myUserId
                val hasUnsentOwnMessage = lastMessageStatus == MessageStatus.SENDING ||
                    (lastMessageStatus == MessageStatus.FAILED && !isPhoneOnline)
                if (isOwnLastMessage || hasUnsentOwnMessage) {
                    val effectiveStatus = lastMessageStatus ?: MessageStatus.SENT
                    when {
                        effectiveStatus == MessageStatus.SENDING ||
                            (effectiveStatus == MessageStatus.FAILED && !isPhoneOnline) -> Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = stringResource(R.string.msg_status_sending),
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        effectiveStatus == MessageStatus.READ -> Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = stringResource(R.string.msg_status_read),
                            modifier = Modifier.size(16.dp),
                            tint = ReadTickCyan
                        )
                        effectiveStatus == MessageStatus.DELIVERED -> Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = stringResource(R.string.msg_status_delivered),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        effectiveStatus == MessageStatus.FAILED -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = stringResource(R.string.msg_status_failed),
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.Done,
                            contentDescription = stringResource(R.string.msg_status_sent),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                val isDeletedPreview = conversation.lastMessagePreview == "Message deleted"
                if (!isDeletedPreview) {
                    when (conversation.lastMessageType) {
                        MessageType.IMAGE -> {
                            Icon(
                                Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        MessageType.VIDEO -> {
                            Icon(
                                Icons.Rounded.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        MessageType.VOICE, MessageType.AUDIO -> {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        MessageType.FILE -> {
                            Icon(
                                Icons.Rounded.InsertDriveFile,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        else -> Unit
                    }
                }

                val previewText = when {
                    isDeletedPreview -> stringResource(R.string.msg_deleted_placeholder)
                    conversation.lastMessagePreview == "Photo" && conversation.lastMessageType == MessageType.IMAGE ->
                        stringResource(R.string.reply_quoted_photo)
                    conversation.lastMessagePreview == "Video" && conversation.lastMessageType == MessageType.VIDEO ->
                        stringResource(R.string.reply_quoted_video)
                    conversation.lastMessagePreview == "Voice message" && conversation.lastMessageType == MessageType.VOICE ->
                        stringResource(R.string.reply_quoted_voice)
                    conversation.lastMessagePreview == "Audio file" && conversation.lastMessageType == MessageType.AUDIO ->
                        stringResource(R.string.reply_quoted_audio)
                    conversation.lastMessagePreview == "Document / File" && conversation.lastMessageType == MessageType.FILE ->
                        stringResource(R.string.reply_quoted_file)
                    else -> conversation.lastMessagePreview ?: conversation.peerAbout
                }

                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (conversation.unreadCount > 0 || conversation.markedUnread) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        val badgeLabel = if (conversation.unreadCount > 0) {
                            conversation.unreadCount.coerceAtMost(99).toString()
                        } else {
                            " "
                        }
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(
                                horizontal = if (conversation.unreadCount > 0) 8.dp else 5.dp,
                                vertical = 3.dp
                            )
                        )
                    }
                }
            }
        }

        Box {
            IconButton(
                onClick = { rowMenuExpanded = true },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chat_row_menu_${conversation.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.chat_options_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ConversationActionsDropdownMenu(
                expanded = rowMenuExpanded,
                conversation = conversation,
                controller = menuController,
                callbacks = menuCallbacks,
                onDismiss = { rowMenuExpanded = false },
                isPrivate = false
            )
        }
    }
}

private sealed interface ChatsListEntry {
    data class Peer(val conversation: Conversation) : ChatsListEntry
    data object OfficialTawhid : ChatsListEntry
    data object GtsacmAi : ChatsListEntry
}

@Composable
private fun OfficialTawhidChatListRow(
    previewText: String?,
    lastAtMs: Long,
    unreadCount: Int,
    language: AppLanguage,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val timeText = remember(lastAtMs, language) {
        if (lastAtMs > 0L) {
            DateTimeFormatters.formatChatListTime(context, lastAtMs, language)
        } else {
            ""
        }
    }
    val hasUnread = unreadCount > 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_item_official_tawhid"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_art_clean),
            contentDescription = stringResource(R.string.official_chat_title),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = stringResource(R.string.official_chat_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.official_chat_verified_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (timeText.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasUnread) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = previewText?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.official_chat_empty_preview),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasUnread) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (hasUnread) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (hasUnread) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.error
                    ) {
                        Text(
                            text = unreadCount.coerceAtMost(99).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GtsacmAiChatListRow(
    aiPreview: AiListPreview,
    isPhoneOnline: Boolean,
    language: AppLanguage,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val timeText = remember(aiPreview.lastActivityAtMs, language) {
        if (aiPreview.lastActivityAtMs > 0L) {
            DateTimeFormatters.formatChatListTime(context, aiPreview.lastActivityAtMs, language)
        } else {
            ""
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_item_gtsacm_ai"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.scrim,
                modifier = Modifier.size(54.dp)
            ) {
                GtsacmAiOrb(size = 54.dp, pulsing = false)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(OnlineGreen)
                        .border(0.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.gtsacm_ai_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                PresenceBadge(isOnline = true)
            }
            if (timeText.isNotBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
