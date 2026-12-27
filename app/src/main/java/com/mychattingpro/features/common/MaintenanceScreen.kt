package com.mychattingpro.features.common

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay

@Composable
fun MaintenanceScreen(
    isOwner: Boolean,
    onCheckStatus: suspend () -> Boolean,
    onOpenOwnerMonitor: () -> Unit,
    onOpenServerRoom: () -> Unit,
    onExitApp: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgTop = if (isDark) Color(0xFF0A0D14) else Color(0xFFF8FAFC)
    val bgBottom = if (isDark) Color(0xFF131722) else Color(0xFFE8EEF5)
    val safetyAmber = if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
    val safetyRed = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
    val safetyText = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)

    var ownerMenuExpanded by remember { mutableStateOf(false) }

    BackHandler(onBack = onExitApp)

    // Periodically check if the owner has turned the server back ON
    LaunchedEffect(Unit) {
        while (true) {
            delay(12_000L)
            val isOnline = onCheckStatus()
            if (isOnline) break
        }
    }

    val infinite = rememberInfiniteTransition(label = "warning_logo_pulse")
    val ringScale by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )
    val glowAlpha by infinite.animateFloat(
        initialValue = if (isDark) 0.16f else 0.12f,
        targetValue = if (isDark) 0.34f else 0.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(bgTop, bgBottom, bgTop)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("maintenance_screen")
    ) {
        // Show ONLY the 3-dot menu for the verified Owner account; regular users see zero menus or controls
        if (isOwner) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                IconButton(
                    onClick = { ownerMenuExpanded = true },
                    modifier = Modifier.testTag("maintenance_owner_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.menu_label),
                        tint = safetyText
                    )
                }
                DropdownMenu(
                    expanded = ownerMenuExpanded,
                    onDismissRequest = { ownerMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        text = { Text(stringResource(R.string.settings_owner_monitor)) },
                        onClick = {
                            ownerMenuExpanded = false
                            onOpenOwnerMonitor()
                        },
                        modifier = Modifier.testTag("maintenance_menu_owner_monitor")
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        text = { Text(stringResource(R.string.server_room_title)) },
                        onClick = {
                            ownerMenuExpanded = false
                            onOpenServerRoom()
                        },
                        modifier = Modifier.testTag("maintenance_menu_server_room")
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 460.dp)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Animated Warning Icon
            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseR = size.minDimension * 0.38f

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                safetyAmber.copy(alpha = glowAlpha),
                                safetyRed.copy(alpha = glowAlpha * 0.45f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseR * 1.55f * ringScale
                        ),
                        radius = baseR * 1.55f * ringScale,
                        center = center
                    )

                    drawCircle(
                        color = safetyAmber.copy(alpha = if (isDark) 0.28f else 0.34f),
                        radius = baseR * 1.18f * ringScale,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    safetyAmber.copy(alpha = if (isDark) 0.22f else 0.16f),
                                    safetyRed.copy(alpha = if (isDark) 0.16f else 0.11f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = safetyAmber,
                        modifier = Modifier.size(58.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Warning Message
            Text(
                text = stringResource(R.string.maintenance_warning_message),
                style = MaterialTheme.typography.titleMedium.copy(
                    lineHeight = 28.sp
                ),
                fontWeight = FontWeight.Medium,
                color = safetyText,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("maintenance_warning_message_text")
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Close button to exit the app
            Button(
                onClick = onExitApp,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = safetyAmber,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 160.dp)
                    .testTag("maintenance_close_button")
            ) {
                Text(
                    text = stringResource(R.string.maintenance_close_button),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}
