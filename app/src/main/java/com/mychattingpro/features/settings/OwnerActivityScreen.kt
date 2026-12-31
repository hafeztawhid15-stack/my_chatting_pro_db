package com.mychattingpro.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.mychattingpro.features.warnings.FullScreenBitmapPreviewDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerActivityScreen(
    viewModel: SettingsViewModel,
    initialTab: Int = 0,
    onBack: () -> Unit,
    onOpenServerRoom: () -> Unit = {},
    onOpenWorldMap: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val myUserId = session?.userId

    var ownerKeyInput by remember { mutableStateOf("") }
    var showOwnerKey by remember { mutableStateOf(false) }
    var warnTarget by remember { mutableStateOf<WarnTarget?>(null) }
    var suspendTarget by remember { mutableStateOf<SuspendTarget?>(null) }
    var unsuspendTarget by remember { mutableStateOf<UnsuspendTarget?>(null) }
    var unbanPhoneTarget by remember { mutableStateOf<UnbanPhoneTarget?>(null) }
    var deleteWarningTarget by remember { mutableStateOf<com.mychattingpro.core.network.OwnerWarningItemDto?>(null) }
    var previewWarningBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    var hasInitialized by rememberSaveable { mutableStateOf(false) }

    val handleBack: () -> Unit = {
        if (uiState.ownerActiveTab != 0) {
            viewModel.selectOwnerTab(0)
        } else {
            onBack()
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(initialTab) {
        if (!hasInitialized) {
            hasInitialized = true
            viewModel.initOwnerMonitor(initialTab)
        }
    }

    val knownUsersById = remember(uiState.ownerActivity?.users) {
        uiState.ownerActivity?.users.orEmpty().associateBy { it.userId }
    }
    val knownOwnerUserIds = remember(uiState.ownerActivity?.users, myUserId) {
        buildSet {
            if (!myUserId.isNullOrBlank()) add(myUserId)
            uiState.ownerActivity?.users?.forEach { u ->
                if (u.userRole == "owner" || u.isSelf) add(u.userId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (uiState.ownerActivity != null) {
                        val glowPulse = rememberInfiniteTransition(label = "earth_btn_glow")
                        val glowAlpha by glowPulse.animateFloat(
                            initialValue = 0.45f,
                            targetValue = 0.92f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "earth_btn_glow_alpha"
                        )
                        val previewPainter = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.img_real_earth_space)
                        } else {
                            null
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    onClick = onOpenWorldMap,
                                    onClickLabel = stringResource(R.string.world_usage_earth_btn_cd)
                                )
                                .testTag("owner_world_earth_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(modifier = Modifier.size(42.dp)) {
                                AsyncImage(
                                    model = R.drawable.img_real_earth_space,
                                    contentDescription = stringResource(R.string.world_usage_earth_btn_cd),
                                    placeholder = previewPainter,
                                    error = previewPainter,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .align(Alignment.Center)
                                        .clip(CircleShape)
                                        .border(
                                            width = 1.2.dp,
                                            color = Color(0xFF38BDF8).copy(alpha = glowAlpha),
                                            shape = CircleShape
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(Color(0xFF07192B))
                                        .border(
                                            width = 1.1.dp,
                                            color = Color(0xFF2DD4BF),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Home,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.settings_owner_monitor),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = handleBack, modifier = Modifier.testTag("owner_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (uiState.ownerActivity != null) {
                        IconButton(
                            onClick = onOpenServerRoom,
                            modifier = Modifier.testTag("owner_server_room_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = stringResource(R.string.server_room_open_cd),
                                tint = if (uiState.serverIsOnline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.refreshOwnerActivity()
                                if (uiState.ownerActiveTab == 1 || uiState.ownerReportsSnapshot != null) {
                                    viewModel.refreshOwnerReports()
                                }
                                if (uiState.ownerActiveTab == 2 || uiState.ownerWarnings.isNotEmpty()) {
                                    viewModel.refreshOwnerWarnings()
                                }
                            },
                            enabled = !uiState.isLoadingOwnerActivity && !uiState.isLoadingOwnerReports && !uiState.isLoadingOwnerWarnings,
                            modifier = Modifier.testTag("owner_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_retry)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.lockOwnerMonitor() },
                            modifier = Modifier.testTag("owner_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.owner_lock_btn)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val snapshot = uiState.ownerActivity
            if (snapshot == null && !uiState.hasSavedOwnerKey) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_owner_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_owner_monitor_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ownerKeyInput,
                        onValueChange = {
                            ownerKeyInput = it
                            viewModel.clearError()
                        },
                        label = { Text(stringResource(R.string.owner_key_label)) },
                        placeholder = { Text(stringResource(R.string.owner_key_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (showOwnerKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showOwnerKey = !showOwnerKey },
                                modifier = Modifier.testTag("owner_key_visibility_toggle")
                            ) {
                                Icon(
                                    imageVector = if (showOwnerKey) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = stringResource(R.string.owner_key_label)
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { viewModel.unlockAndLoadOwnerActivity(ownerKeyInput) }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_key_input")
                    )
                    uiState.ownerError?.let { err ->
                        Text(
                            text = err.toLocalizedMessage(context),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Button(
                        onClick = { viewModel.unlockAndLoadOwnerActivity(ownerKeyInput) },
                        enabled = !uiState.isLoadingOwnerActivity,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("owner_unlock_button")
                    ) {
                        if (uiState.isLoadingOwnerActivity) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(stringResource(R.string.owner_unlock_btn))
                        }
                    }
                }
            } else if (uiState.isLoadingOwnerActivity && snapshot == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (snapshot != null) {
                val reportsSnapshot = uiState.ownerReportsSnapshot
                val openReportsCount = reportsSnapshot?.openCount ?: snapshot.summary.openReportsCount

                val isAnyBusy = uiState.isLoadingOwnerActivity ||
                    uiState.isLoadingOwnerReports ||
                    uiState.isLoadingOwnerWarnings ||
                    uiState.isLoadingBannedPhones ||
                    uiState.isModeratingUserId != null ||
                    uiState.isUnbanningKey != null
                val notice = uiState.ownerNotice
                val error = uiState.ownerError

                Column(modifier = Modifier.fillMaxSize()) {
                    if (isAnyBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("owner_progress_indicator")
                        )
                    }
                    if (!notice.isNullOrBlank() || error != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (error != null) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("owner_status_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = error?.toLocalizedMessage(context) ?: notice.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (error != null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearOwnerNotice() },
                                    modifier = Modifier.testTag("owner_notice_dismiss_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        item {
                            OwnerDashboardSummaryGrid(
                                summary = snapshot.summary,
                                openReportsCount = openReportsCount,
                                language = language,
                                onTotalUsersClick = { viewModel.openOwnerUsersMonitor("all") },
                                onOnlineNowClick = { viewModel.openOwnerUsersMonitor("online") },
                                onActive24hClick = { viewModel.openOwnerUsersMonitor("all") },
                                onSessionsClick = { viewModel.openOwnerUsersMonitor("online") },
                                onSuspendedClick = { viewModel.openSuspendedMonitor() },
                                onOpenReportsClick = { viewModel.selectOwnerTab(1) }
                            )
                        }

                    item {
                        PrimaryTabRow(selectedTabIndex = uiState.ownerActiveTab) {
                            Tab(
                                selected = uiState.ownerActiveTab == 0,
                                onClick = { viewModel.selectOwnerTab(0) },
                                text = { Text(stringResource(R.string.owner_tab_users)) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Group,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("owner_tab_users")
                            )
                            Tab(
                                selected = uiState.ownerActiveTab == 1,
                                onClick = { viewModel.selectOwnerTab(1) },
                                text = { Text(stringResource(R.string.owner_tab_reports, openReportsCount), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Report,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("owner_tab_reports")
                            )
                            Tab(
                                selected = uiState.ownerActiveTab == 2,
                                onClick = { viewModel.selectOwnerTab(2) },
                                text = { Text(stringResource(R.string.owner_tab_warnings), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("owner_tab_warnings")
                            )
                        }
                    }

                    if (uiState.ownerActiveTab == 0) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = uiState.ownerSearchQuery,
                                    onValueChange = { viewModel.updateOwnerSearchQuery(it) },
                                    placeholder = { Text(stringResource(R.string.owner_search_hint)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { viewModel.searchOwnerUsers() }
                                    ),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null
                                        )
                                    },
                                    trailingIcon = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (uiState.ownerSearchQuery.isNotEmpty()) {
                                                IconButton(
                                                    onClick = {
                                                        viewModel.updateOwnerSearchQuery("")
                                                        viewModel.searchOwnerUsers()
                                                    },
                                                    modifier = Modifier.testTag("owner_search_clear_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = stringResource(R.string.action_cancel)
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { viewModel.searchOwnerUsers() },
                                                modifier = Modifier.testTag("owner_search_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = stringResource(R.string.owner_search_action)
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("owner_search_input")
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = uiState.ownerUsersFilter == "all",
                                        onClick = { viewModel.updateOwnerUsersFilter("all") },
                                        label = { Text(stringResource(R.string.owner_users_filter_all)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("owner_users_filter_all")
                                    )
                                    FilterChip(
                                        selected = uiState.ownerUsersFilter == "online",
                                        onClick = { viewModel.updateOwnerUsersFilter("online") },
                                        label = { Text(stringResource(R.string.owner_users_filter_online)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("owner_users_filter_online")
                                    )
                                    FilterChip(
                                        selected = uiState.ownerUsersFilter == "suspended",
                                        onClick = { viewModel.updateOwnerUsersFilter("suspended") },
                                        label = { Text(stringResource(R.string.owner_users_filter_suspended)) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("owner_users_filter_suspended")
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.owner_recent_users),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.owner_showing_count,
                                            snapshot.users.size,
                                            snapshot.totalCount
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (snapshot.users.isEmpty()) {
                            item {
                                OwnerEmptyStateCard(
                                    icon = Icons.Outlined.Group,
                                    message = stringResource(R.string.owner_users_empty)
                                )
                            }
                        } else {
                            items(snapshot.users, key = { it.userId }) { user ->
                                val isProtected = user.userRole == "owner" ||
                                    user.isSelf ||
                                    (!myUserId.isNullOrBlank() && user.userId == myUserId)
                                OwnerUserCard(
                                    user = user,
                                    myUserId = myUserId,
                                    language = language,
                                    isModerating = uiState.isModeratingUserId != null || uiState.isUnbanningKey != null,
                                    onWarnClick = {
                                        if (!isProtected) {
                                            warnTarget = WarnTarget(
                                                userId = user.userId,
                                                displayName = user.displayName
                                            )
                                        }
                                    },
                                    onSuspendClick = {
                                        if (!isProtected) {
                                            suspendTarget = SuspendTarget(
                                                userId = user.userId,
                                                displayName = user.displayName,
                                                maskedPhone = user.maskedPhone
                                            )
                                        }
                                    },
                                    onUnsuspendClick = {
                                        if (!isProtected) {
                                            unsuspendTarget = UnsuspendTarget(
                                                userId = user.userId,
                                                displayName = user.displayName,
                                                maskedPhone = user.maskedPhone
                                            )
                                        }
                                    }
                                )
                            }
                        }

                        if (snapshot.hasMore) {
                            item {
                                OutlinedButton(
                                    onClick = { viewModel.loadMoreOwnerUsers() },
                                    enabled = !uiState.isLoadingMoreOwnerUsers,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("owner_load_more_button")
                                ) {
                                    if (uiState.isLoadingMoreOwnerUsers) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Text(stringResource(R.string.owner_load_more))
                                    }
                                }
                            }
                        }

                        if (uiState.ownerUsersFilter == "suspended") {
                            val bannedSnapshot = uiState.ownerBannedPhonesSnapshot
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.owner_banned_phones_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.owner_banned_phones_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (uiState.isLoadingBannedPhones && (bannedSnapshot == null || bannedSnapshot.bannedPhones.isEmpty())) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            } else if (bannedSnapshot == null || bannedSnapshot.bannedPhones.isEmpty()) {
                                item {
                                    OwnerEmptyStateCard(
                                        icon = Icons.Outlined.Block,
                                        message = stringResource(R.string.owner_banned_phones_empty)
                                    )
                                }
                            } else {
                                items(bannedSnapshot.bannedPhones, key = { "ban_${it.banId}" }) { item ->
                                    OwnerBannedPhoneCard(
                                        item = item,
                                        language = language,
                                        isBusy = uiState.isModeratingUserId != null || uiState.isUnbanningKey != null,
                                        onUnbanClick = {
                                            unbanPhoneTarget = UnbanPhoneTarget(
                                                banId = item.banId,
                                                userId = item.userId,
                                                label = item.displayName.ifBlank { item.maskedPhone },
                                                maskedPhone = item.maskedPhone
                                            )
                                        }
                                    )
                                }
                                if (bannedSnapshot.hasMore) {
                                    item {
                                        OutlinedButton(
                                            onClick = { viewModel.loadMoreBannedPhones() },
                                            enabled = !uiState.isLoadingMoreBannedPhones,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("owner_banned_phones_load_more")
                                        ) {
                                            if (uiState.isLoadingMoreBannedPhones) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Text(stringResource(R.string.owner_load_more))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (uiState.ownerActiveTab == 1) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = uiState.ownerReportsFilter == "open",
                                    onClick = { viewModel.updateOwnerReportsFilter("open") },
                                    label = { Text(stringResource(R.string.owner_reports_filter_open)) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("owner_filter_open")
                                )
                                FilterChip(
                                    selected = uiState.ownerReportsFilter == "reviewed",
                                    onClick = { viewModel.updateOwnerReportsFilter("reviewed") },
                                    label = { Text(stringResource(R.string.owner_reports_filter_reviewed)) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("owner_filter_reviewed")
                                )
                                FilterChip(
                                    selected = uiState.ownerReportsFilter == "resolved",
                                    onClick = { viewModel.updateOwnerReportsFilter("resolved") },
                                    label = { Text(stringResource(R.string.owner_reports_filter_resolved)) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("owner_filter_resolved")
                                )
                                FilterChip(
                                    selected = uiState.ownerReportsFilter == "dismissed",
                                    onClick = { viewModel.updateOwnerReportsFilter("dismissed") },
                                    label = { Text(stringResource(R.string.owner_reports_filter_dismissed)) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("owner_filter_dismissed")
                                )
                                FilterChip(
                                    selected = uiState.ownerReportsFilter == "all",
                                    onClick = { viewModel.updateOwnerReportsFilter("all") },
                                    label = { Text(stringResource(R.string.owner_reports_filter_all)) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("owner_filter_all")
                                )
                            }
                        }

                        item {
                            Text(
                                text = stringResource(R.string.owner_reports_auto_cleanup_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .testTag("owner_reports_auto_cleanup_note")
                            )
                        }

                        if (uiState.isLoadingOwnerReports && (reportsSnapshot == null || reportsSnapshot.reports.isEmpty())) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }
                        } else if (reportsSnapshot == null || reportsSnapshot.reports.isEmpty()) {
                            item {
                                OwnerEmptyStateCard(
                                    icon = Icons.Outlined.Report,
                                    message = stringResource(R.string.owner_reports_empty)
                                )
                            }
                        } else {
                            items(reportsSnapshot.reports, key = { it.reportId }) { report ->
                                val isTargetProtected = report.targetIsOwner ||
                                    report.targetIsSelf ||
                                    knownOwnerUserIds.contains(report.targetUserId)
                                OwnerReportCard(
                                    report = report,
                                    myUserId = myUserId,
                                    knownOwnerUserIds = knownOwnerUserIds,
                                    fallbackTargetUser = knownUsersById[report.targetUserId],
                                    language = language,
                                    isModerating = uiState.isModeratingUserId != null || uiState.isUnbanningKey != null,
                                    onWarnTarget = {
                                        if (!isTargetProtected) {
                                            warnTarget = WarnTarget(
                                                userId = report.targetUserId,
                                                displayName = report.targetName,
                                                reportId = report.reportId
                                            )
                                        }
                                    },
                                    onSuspendTarget = {
                                        if (!isTargetProtected) {
                                            suspendTarget = SuspendTarget(
                                                userId = report.targetUserId,
                                                displayName = report.targetName,
                                                maskedPhone = report.targetMaskedPhone,
                                                reportId = report.reportId
                                            )
                                        }
                                    },
                                    onUnsuspendTarget = {
                                        if (!isTargetProtected) {
                                            unsuspendTarget = UnsuspendTarget(
                                                userId = report.targetUserId,
                                                displayName = report.targetName,
                                                maskedPhone = report.targetMaskedPhone
                                            )
                                        }
                                    },
                                    onResolveReport = {
                                        viewModel.updateOwnerReportStatus(report.reportId, "resolved")
                                    },
                                    onDismissReport = {
                                        viewModel.updateOwnerReportStatus(report.reportId, "dismissed")
                                    }
                                )
                            }

                            if (reportsSnapshot.hasMore) {
                                item {
                                    OutlinedButton(
                                        onClick = { viewModel.loadMoreOwnerReports() },
                                        enabled = !uiState.isLoadingMoreOwnerReports,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("owner_reports_load_more")
                                    ) {
                                        if (uiState.isLoadingMoreOwnerReports) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Text(stringResource(R.string.owner_load_more))
                                        }
                                    }
                                }
                            }
                        }
                    } else if (uiState.ownerActiveTab == 2) {
                        if (uiState.isLoadingOwnerWarnings && uiState.ownerWarnings.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }
                        } else if (uiState.ownerWarnings.isEmpty()) {
                            item {
                                OwnerEmptyStateCard(
                                    icon = Icons.Outlined.WarningAmber,
                                    message = stringResource(R.string.owner_warnings_empty_body)
                                )
                            }
                        } else {
                            items(
                                items = uiState.ownerWarnings,
                                key = { "warning_${it.id}" }
                            ) { warningItem ->
                                OwnerWarningReplyCard(
                                    item = warningItem,
                                    language = language,
                                    isBusy = uiState.isModeratingUserId != null || uiState.isUnbanningKey != null,
                                    onOpenPhoto = { bmp -> previewWarningBitmap = bmp },
                                    onReplyClick = {
                                        warnTarget = WarnTarget(
                                            userId = warningItem.userId,
                                            displayName = warningItem.userDisplayName,
                                            reportId = warningItem.reportId
                                        )
                                    },
                                    onDeleteClick = {
                                        deleteWarningTarget = warningItem
                                    }
                                )
                            }
                        }
                    }

                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = uiState.ownerError?.toLocalizedMessage(context)
                            ?: stringResource(R.string.err_server),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Button(
                        onClick = { viewModel.refreshOwnerActivity() },
                        modifier = Modifier.testTag("owner_retry_button")
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                    TextButton(onClick = { viewModel.lockOwnerMonitor() }) {
                        Text(stringResource(R.string.owner_lock_btn))
                    }
                }
            }
        }
    }

    OwnerModerationDialogs(
        warnTarget = warnTarget,
        suspendTarget = suspendTarget,
        unsuspendTarget = unsuspendTarget,
        unbanPhoneTarget = unbanPhoneTarget,
        isBusy = uiState.isModeratingUserId != null || uiState.isUnbanningKey != null,
        onDismissAll = {
            warnTarget = null
            suspendTarget = null
            unsuspendTarget = null
            unbanPhoneTarget = null
        },
        onConfirmWarn = { target, msg ->
            viewModel.warnOwnerUser(target.userId, target.displayName, msg, target.reportId)
            warnTarget = null
        },
        onConfirmSuspend = { target, reason ->
            viewModel.suspendOwnerUser(target.userId, target.displayName, reason, target.reportId)
            suspendTarget = null
        },
        onConfirmUnsuspend = { target ->
            viewModel.unsuspendOwnerUser(target.userId, target.displayName)
            unsuspendTarget = null
        },
        onConfirmUnbanPhone = { target ->
            viewModel.unbanOwnerPhone(target.banId, target.userId, target.label)
            unbanPhoneTarget = null
        }
    )

    deleteWarningTarget?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (uiState.isModeratingUserId == null) deleteWarningTarget = null },
            title = { Text(stringResource(R.string.owner_warning_delete_title)) },
            text = { Text(stringResource(R.string.owner_warning_delete_desc, target.userDisplayName)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteOwnerWarning(target.id)
                        deleteWarningTarget = null
                    },
                    enabled = uiState.isModeratingUserId == null,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("owner_warning_delete_confirm")
                ) {
                    Text(stringResource(R.string.owner_warning_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteWarningTarget = null },
                    enabled = uiState.isModeratingUserId == null,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    previewWarningBitmap?.let { bmp ->
        FullScreenBitmapPreviewDialog(
            bitmap = bmp,
            onDismiss = { previewWarningBitmap = null }
        )
    }
}
