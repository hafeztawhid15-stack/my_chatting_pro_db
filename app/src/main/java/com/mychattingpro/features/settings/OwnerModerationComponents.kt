package com.mychattingpro.features.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.mychattingpro.core.common.CountryCatalog
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.theme.OnlineGreen
import com.mychattingpro.domain.models.OwnerActivitySummary
import com.mychattingpro.domain.models.OwnerBannedPhoneItem
import com.mychattingpro.domain.models.OwnerReportItem
import com.mychattingpro.domain.models.OwnerTrackedUser

@Composable
internal fun OwnerPhoneCopyRow(
    phone: String,
    testTag: String,
    modifier: Modifier = Modifier,
    metaText: String? = null,
    metaColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val context = LocalContext.current
    val cleanPhone = phone.trim()
    val canCopy = cleanPhone.isNotBlank() && cleanPhone != "—" && !cleanPhone.contains("•")
    val copyLabel = stringResource(R.string.action_copy)
    val copiedMsg = stringResource(R.string.msg_copied)

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SelectionContainer(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = cleanPhone.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canCopy) {
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("owner_user_phone", cleanPhone))
                        Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag(testTag)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = copyLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        if (!metaText.isNullOrBlank()) {
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = metaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatCountryLabel(rawCountry: String?, language: AppLanguage): String? {
    val clean = rawCountry?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (clean.length == 2 && clean.all { it.isLetter() }) {
        val matched = CountryCatalog.allCountries.firstOrNull {
            it.iso2.equals(clean, ignoreCase = true)
        }
        if (matched != null) {
            "${matched.flagEmoji} ${CountryCatalog.localizedName(matched, language)}"
        } else {
            clean.uppercase()
        }
    } else {
        clean
    }
}

internal fun formatApproxLocation(
    city: String?,
    country: String?,
    fallbackCountryIso2: String? = null,
    language: AppLanguage = AppLanguage.ENGLISH
): String? {
    val cleanCity = city?.trim()?.takeIf { it.isNotEmpty() }
    val cleanCountry = formatCountryLabel(country, language)
        ?: formatCountryLabel(fallbackCountryIso2, language)
    return when {
        cleanCity != null && cleanCountry != null -> "$cleanCity, $cleanCountry"
        cleanCity != null -> cleanCity
        cleanCountry != null -> cleanCountry
        else -> null
    }
}

private fun initialFor(name: String): String {
    val trimmed = name.trim()
    return if (trimmed.isNotEmpty()) trimmed.first().uppercaseChar().toString() else "?"
}

@Composable
internal fun OwnerDashboardSummaryGrid(
    summary: OwnerActivitySummary,
    openReportsCount: Int,
    language: AppLanguage,
    onTotalUsersClick: () -> Unit = {},
    onOnlineNowClick: () -> Unit = {},
    onActive24hClick: () -> Unit = {},
    onSessionsClick: () -> Unit = {},
    onSuspendedClick: () -> Unit,
    onOpenReportsClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.owner_dashboard_subtitle),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        R.string.owner_last_updated,
                        DateTimeFormatters.formatChatListTime(context, summary.generatedAtMs, language)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OwnerCompactStatTile(
                    icon = Icons.Outlined.Group,
                    label = stringResource(R.string.owner_stat_total_users),
                    value = summary.totalRegisteredUsers.toString(),
                    accent = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    onClick = onTotalUsersClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_total_users")
                )
                OwnerCompactStatTile(
                    icon = Icons.Rounded.Circle,
                    label = stringResource(R.string.owner_stat_online_now),
                    value = summary.currentlyOnlineUsers.toString(),
                    accent = OnlineGreen,
                    containerColor = OnlineGreen.copy(alpha = 0.12f),
                    iconSize = 10.dp,
                    onClick = onOnlineNowClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_online_now")
                )
                OwnerCompactStatTile(
                    icon = Icons.Outlined.Schedule,
                    label = stringResource(R.string.owner_stat_active_24h),
                    value = summary.activeLast24hUsers.toString(),
                    accent = MaterialTheme.colorScheme.secondary,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    onClick = onActive24hClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_active_24h")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OwnerCompactStatTile(
                    icon = Icons.Outlined.Devices,
                    label = stringResource(R.string.owner_stat_sessions),
                    value = summary.activeSessionsCount.toString(),
                    accent = MaterialTheme.colorScheme.tertiary,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                    onClick = onSessionsClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_sessions")
                )
                OwnerCompactStatTile(
                    icon = Icons.Outlined.Block,
                    label = stringResource(R.string.owner_stat_suspended),
                    value = summary.suspendedUsersCount.toString(),
                    accent = if (summary.suspendedUsersCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    containerColor = if (summary.suspendedUsersCount > 0) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    onClick = onSuspendedClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_suspended")
                )
                OwnerCompactStatTile(
                    icon = Icons.Outlined.Report,
                    label = stringResource(R.string.owner_stat_open_reports),
                    value = openReportsCount.toString(),
                    accent = if (openReportsCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    containerColor = if (openReportsCount > 0) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    onClick = onOpenReportsClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("owner_stat_open_reports")
                )
            }
        }
    }
}

@Composable
private fun OwnerCompactStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    iconSize: androidx.compose.ui.unit.Dp = 15.dp,
    onClick: (() -> Unit)? = null
) {
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(iconSize)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    maxLines = 1
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            modifier = modifier.heightIn(min = 64.dp)
        ) { body() }
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            modifier = modifier.heightIn(min = 64.dp)
        ) { body() }
    }
}

@Composable
internal fun OwnerEmptyStateCard(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun OwnerBadgePill(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun OwnerUserAvatar(
    name: String,
    containerColor: Color,
    contentColor: Color,
    statusDotColor: Color? = null,
    size: androidx.compose.ui.unit.Dp = 42.dp
) {
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initialFor(name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
        }
        if (statusDotColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OwnerUserCard(
    user: OwnerTrackedUser,
    myUserId: String?,
    language: AppLanguage,
    isModerating: Boolean,
    onWarnClick: () -> Unit,
    onSuspendClick: () -> Unit,
    onUnsuspendClick: () -> Unit
) {
    val context = LocalContext.current
    val liveCountryIso = user.approxCountry
        ?.trim()
        ?.uppercase()
        ?.takeIf { it.length == 2 && it != "XX" && it != "T1" }
        ?: user.countryIso2
    val country = CountryCatalog.findByIso(liveCountryIso)
    val isSuspended = user.accountStatus == "suspended"
    val isSelf = user.isSelf || (!myUserId.isNullOrBlank() && user.userId == myUserId)
    val isProtectedOwner = user.userRole == "owner" || isSelf
    val hasApproxCity = !user.approxCity.isNullOrBlank()
    val approxArea = formatApproxLocation(
        city = user.approxCity,
        country = user.approxCountry,
        fallbackCountryIso2 = user.countryIso2,
        language = language
    )

    val statusDot = when {
        isSuspended -> MaterialTheme.colorScheme.error
        user.isOnline -> OnlineGreen
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    ElevatedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_user_card_${user.userId}")
    ) {
        Surface(
            color = when {
                isSuspended -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.14f)
                isProtectedOwner -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f)
                else -> MaterialTheme.colorScheme.surface
            },
            border = when {
                isSuspended -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                isProtectedOwner -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                else -> null
            },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OwnerUserAvatar(
                        name = user.displayName,
                        containerColor = when {
                            isSuspended -> MaterialTheme.colorScheme.errorContainer
                            isProtectedOwner -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = when {
                            isSuspended -> MaterialTheme.colorScheme.error
                            isProtectedOwner -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        statusDotColor = statusDot
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "${country.flagEmoji} ${user.displayName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        OwnerPhoneCopyRow(
                            phone = user.maskedPhone,
                            testTag = "owner_copy_phone_${user.userId}",
                            metaText = if (user.isOnline && !isSuspended) {
                                stringResource(R.string.status_online)
                            } else {
                                val ts = user.lastSeenMs ?: user.createdAtMs
                                stringResource(
                                    R.string.status_last_seen,
                                    DateTimeFormatters.formatChatListTime(context, ts, language)
                                )
                            },
                            metaColor = if (user.isOnline && !isSuspended) {
                                OnlineGreen
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if (isSelf || isProtectedOwner || isSuspended || user.openReportsCount > 0) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isSelf) {
                            OwnerBadgePill(
                                text = stringResource(R.string.owner_status_you),
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        if (isProtectedOwner) {
                            OwnerBadgePill(
                                text = stringResource(R.string.owner_status_owner),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isSuspended) {
                            OwnerBadgePill(
                                text = stringResource(R.string.owner_status_suspended),
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        }
                        if (user.openReportsCount > 0) {
                            OwnerBadgePill(
                                text = stringResource(R.string.owner_open_reports_badge, user.openReportsCount),
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (approxArea != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    approxArea != null && hasApproxCity ->
                                        stringResource(R.string.owner_location_approx, approxArea)
                                    approxArea != null ->
                                        stringResource(R.string.owner_location_country_only, approxArea)
                                    else ->
                                        stringResource(R.string.owner_location_unknown)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (approxArea != null) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.PhoneAndroid,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${user.latestDeviceName} (v${user.latestAppVersion}) • ${
                                    stringResource(R.string.owner_sessions_short, user.activeSessionCount)
                                } • ${
                                    stringResource(
                                        R.string.owner_joined_label,
                                        DateTimeFormatters.formatChatListTime(
                                            context,
                                            user.createdAtMs,
                                            language
                                        )
                                    )
                                }",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (isSuspended && !user.banReason.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.owner_ban_reason_label, user.banReason),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (isProtectedOwner) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.owner_protected_account_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onWarnClick,
                            enabled = !isModerating,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("owner_warn_btn_${user.userId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.owner_action_warn), maxLines = 1)
                        }

                        if (isSuspended) {
                            Button(
                                onClick = onUnsuspendClick,
                                enabled = !isModerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("owner_unsuspend_btn_${user.userId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.owner_action_unsuspend), maxLines = 1)
                            }
                        } else {
                            Button(
                                onClick = onSuspendClick,
                                enabled = !isModerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("owner_suspend_btn_${user.userId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.owner_action_suspend), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OwnerBannedPhoneCard(
    item: OwnerBannedPhoneItem,
    language: AppLanguage,
    isBusy: Boolean,
    onUnbanClick: () -> Unit
) {
    val context = LocalContext.current
    val country = item.countryIso2.takeIf { it.isNotBlank() }?.let { CountryCatalog.findByIso(it) }
    val titleText = "${country?.flagEmoji ?: "🚫"} ${item.displayName.ifBlank { item.maskedPhone }}"

    ElevatedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_banned_phone_card_${item.banId}")
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Block,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        OwnerPhoneCopyRow(
                            phone = item.maskedPhone,
                            testTag = "owner_copy_banned_phone_${item.banId}",
                            metaText = DateTimeFormatters.formatFullDateTime(context, item.bannedAtMs, language),
                            metaColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!item.reason.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.owner_ban_reason_label, item.reason),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Button(
                    onClick = onUnbanClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("owner_unban_phone_btn_${item.banId}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.owner_unban_phone_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OwnerReportCard(
    report: OwnerReportItem,
    myUserId: String?,
    knownOwnerUserIds: Set<String>,
    fallbackTargetUser: OwnerTrackedUser? = null,
    language: AppLanguage,
    isModerating: Boolean,
    onWarnTarget: () -> Unit,
    onSuspendTarget: () -> Unit,
    onUnsuspendTarget: (() -> Unit)? = null,
    onResolveReport: () -> Unit,
    onDismissReport: () -> Unit
) {
    val context = LocalContext.current
    val isTargetSuspended = report.targetAccountStatus == "suspended"
    val isReporterSelf = !myUserId.isNullOrBlank() && report.reporterUserId == myUserId
    val isTargetSelf = report.targetIsSelf || (!myUserId.isNullOrBlank() && report.targetUserId == myUserId)
    val isTargetProtectedOwner =
        report.targetIsOwner || isTargetSelf || knownOwnerUserIds.contains(report.targetUserId)

    val approxArea = formatApproxLocation(
        city = report.targetApproxCity ?: fallbackTargetUser?.approxCity,
        country = report.targetApproxCountry ?: fallbackTargetUser?.approxCountry,
        fallbackCountryIso2 = report.targetCountryIso2 ?: fallbackTargetUser?.countryIso2,
        language = language
    )
    val statusLabel = when (report.status) {
        "reviewed" -> stringResource(R.string.owner_report_status_reviewed)
        "resolved" -> stringResource(R.string.owner_report_status_resolved)
        "dismissed" -> stringResource(R.string.owner_report_status_dismissed)
        else -> stringResource(R.string.owner_report_status_open)
    }
    val statusContainer = when (report.status) {
        "open" -> MaterialTheme.colorScheme.errorContainer
        "reviewed" -> MaterialTheme.colorScheme.secondaryContainer
        "resolved" -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val statusContent = when (report.status) {
        "open" -> MaterialTheme.colorScheme.error
        "reviewed" -> MaterialTheme.colorScheme.onSecondaryContainer
        "resolved" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val localizedReason = when (report.reason.trim().lowercase()) {
        "spam" -> stringResource(R.string.report_reason_spam)
        "abuse" -> stringResource(R.string.report_reason_abuse)
        "harassment" -> stringResource(R.string.report_reason_harassment)
        "other" -> stringResource(R.string.report_reason_other)
        else -> report.reason
    }

    ElevatedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_report_card_${report.reportId}")
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = if (report.status == "open") {
                BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f))
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: Status pill + timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OwnerBadgePill(
                        text = statusLabel,
                        containerColor = statusContainer,
                        contentColor = statusContent
                    )
                    Text(
                        text = DateTimeFormatters.formatFullDateTime(context, report.createdAtMs, language),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Clear Reporter -> Reported User visual panel
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // REPORTER
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OwnerUserAvatar(
                                name = report.reporterName,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.owner_report_role_reporter),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (isReporterSelf) {
                                        OwnerBadgePill(
                                            text = stringResource(R.string.owner_status_you),
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                                Text(
                                    text = report.reporterName.ifBlank { report.reporterMaskedPhone },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                OwnerPhoneCopyRow(
                                    phone = report.reporterMaskedPhone,
                                    testTag = "owner_copy_reporter_phone_${report.reportId}"
                                )
                            }
                        }

                        // Clear directional divider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.owner_report_arrow_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        }

                        // REPORTED USER (TARGET)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OwnerUserAvatar(
                                name = report.targetName,
                                containerColor = if (isTargetProtectedOwner) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                contentColor = if (isTargetProtectedOwner) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.owner_report_role_target),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isTargetProtectedOwner) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (isTargetSelf) {
                                        OwnerBadgePill(
                                            text = stringResource(R.string.owner_status_you),
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    if (isTargetProtectedOwner) {
                                        OwnerBadgePill(
                                            text = stringResource(R.string.owner_status_owner),
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (isTargetSuspended) {
                                        OwnerBadgePill(
                                            text = stringResource(R.string.owner_status_suspended),
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                                Text(
                                    text = report.targetName.ifBlank { report.targetMaskedPhone },
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                OwnerPhoneCopyRow(
                                    phone = report.targetMaskedPhone,
                                    testTag = "owner_copy_target_phone_${report.reportId}",
                                    metaText = approxArea,
                                    metaColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Reason & details box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Flag,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.owner_report_reason, localizedReason),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!report.details.isNullOrBlank()) {
                            Text(
                                text = report.details,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!report.resolutionNote.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.owner_report_resolution_note, report.resolutionNote),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Moderation actions (blocked completely for self/owner accounts)
                if (isTargetProtectedOwner) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.owner_report_target_protected),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onWarnTarget,
                            enabled = !isModerating,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("owner_report_warn_${report.reportId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.owner_action_warn), maxLines = 1)
                        }
                        if (isTargetSuspended && onUnsuspendTarget != null) {
                            Button(
                                onClick = onUnsuspendTarget,
                                enabled = !isModerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("owner_report_unsuspend_${report.reportId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.owner_action_unsuspend), maxLines = 1)
                            }
                        } else if (!isTargetSuspended) {
                            Button(
                                onClick = onSuspendTarget,
                                enabled = !isModerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("owner_report_suspend_${report.reportId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.owner_action_suspend), maxLines = 1)
                            }
                        }
                    }
                }

                // Report resolution row
                if (report.status == "open" || report.status == "reviewed") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onResolveReport,
                            enabled = !isModerating,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("owner_report_resolve_${report.reportId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.owner_action_resolve), maxLines = 1)
                        }
                        TextButton(
                            onClick = onDismissReport,
                            enabled = !isModerating,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("owner_report_dismiss_${report.reportId}")
                        ) {
                            Text(stringResource(R.string.owner_action_dismiss), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
