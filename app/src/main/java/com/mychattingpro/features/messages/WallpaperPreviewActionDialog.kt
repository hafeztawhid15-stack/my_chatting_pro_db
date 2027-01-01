package com.mychattingpro.features.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.mychattingpro.core.network.NetworkModule
import java.io.File

data class WallpaperPreviewSelection(
    val wallpaperId: String,
    val imageUrl: String,
    val title: String,
    val categoryLabel: String = "",
    val resolution: String = "",
    val localFilePath: String? = null,
    val builtInOption: ChatWallpaperOption? = null
)

private enum class PendingWallpaperPopup {
    NONE,
    CONFIRM_CHAT,
    CONFIRM_HOME,
    CONFIRM_LOCK,
    CHOOSE_DOWNLOAD
}

/**
 * Full-preview popup for any selected wallpaper with 4 separate action buttons:
 * Chat Screen, Home Screen, Lock Screen, and Download (Gallery or Downloads folder).
 * Each action opens its own separate confirmation popup.
 */
@Composable
fun WallpaperPreviewActionDialog(
    selection: WallpaperPreviewSelection,
    isBusy: Boolean,
    networkModule: NetworkModule,
    onConfirmChatScreen: () -> Unit,
    onConfirmSystemWallpaper: (SystemWallpaperTarget) -> Unit,
    onConfirmDownload: (WallpaperExportTarget) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activePopup by remember { mutableStateOf(PendingWallpaperPopup.NONE) }
    var pendingExportTarget by remember { mutableStateOf<WallpaperExportTarget?>(null) }

    val legacyWritePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = pendingExportTarget
        pendingExportTarget = null
        if (granted && target != null) {
            onConfirmDownload(target)
        }
    }

    fun triggerDownload(target: WallpaperExportTarget) {
        activePopup = PendingWallpaperPopup.NONE
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingExportTarget = target
                legacyWritePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        onConfirmDownload(target)
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .testTag("wallpaper_preview_action_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Full-bleed Wallpaper Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 320.dp, max = 440.dp)
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    val localFile = remember(selection.localFilePath) {
                        selection.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 1024L }
                    }
                    when {
                        selection.builtInOption != null -> {
                            ChatWallpaperBackground(
                                wallpaper = selection.builtInOption,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        localFile != null || selection.imageUrl.startsWith("https://") -> {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(localFile ?: selection.imageUrl)
                                    .crossfade(true)
                                    .build(),
                                imageLoader = networkModule.imageLoader,
                                contentDescription = selection.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Bottom gradient for legible title & metadata
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                )
                            )
                    )

                    // Close button
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    ) {
                        IconButton(
                            onClick = { if (!isBusy) onDismiss() },
                            modifier = Modifier.testTag("wallpaper_preview_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = Color.White
                            )
                        }
                    }

                    // Title + Category / Resolution chip
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = selection.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaParts = listOfNotNull(
                            selection.categoryLabel.takeIf { it.isNotBlank() },
                            selection.resolution.takeIf { it.isNotBlank() }
                        )
                        if (metaParts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isBusy) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.36f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                        }
                    }
                }

                // 4 Separate Action Buttons (each opens its own popup)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.wallpaper_choose_action_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WallpaperActionTile(
                            icon = Icons.Rounded.Chat,
                            label = stringResource(R.string.wallpaper_action_chat_screen),
                            highlighted = true,
                            enabled = !isBusy,
                            testTag = "wallpaper_action_chat",
                            onClick = { activePopup = PendingWallpaperPopup.CONFIRM_CHAT },
                            modifier = Modifier.weight(1f)
                        )
                        WallpaperActionTile(
                            icon = Icons.Rounded.Home,
                            label = stringResource(R.string.wallpaper_action_home_screen),
                            highlighted = false,
                            enabled = !isBusy,
                            testTag = "wallpaper_action_home",
                            onClick = { activePopup = PendingWallpaperPopup.CONFIRM_HOME },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WallpaperActionTile(
                            icon = Icons.Rounded.Lock,
                            label = stringResource(R.string.wallpaper_action_lock_screen),
                            highlighted = false,
                            enabled = !isBusy,
                            testTag = "wallpaper_action_lock",
                            onClick = { activePopup = PendingWallpaperPopup.CONFIRM_LOCK },
                            modifier = Modifier.weight(1f)
                        )
                        WallpaperActionTile(
                            icon = Icons.Rounded.Download,
                            label = stringResource(R.string.wallpaper_action_download),
                            highlighted = false,
                            enabled = !isBusy,
                            testTag = "wallpaper_action_download",
                            onClick = { activePopup = PendingWallpaperPopup.CHOOSE_DOWNLOAD },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // Separate Confirmation Popup for Chat Screen
    if (activePopup == PendingWallpaperPopup.CONFIRM_CHAT) {
        AlertDialog(
            onDismissRequest = { activePopup = PendingWallpaperPopup.NONE },
            icon = { Icon(Icons.Rounded.Chat, contentDescription = null) },
            title = { Text(stringResource(R.string.wallpaper_confirm_chat_title)) },
            text = {
                Text(
                    text = if (selection.wallpaperId.startsWith("local:")) {
                        stringResource(R.string.wallpaper_confirm_chat_local_body)
                    } else {
                        stringResource(R.string.wallpaper_confirm_chat_body)
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        activePopup = PendingWallpaperPopup.NONE
                        onConfirmChatScreen()
                    },
                    modifier = Modifier.testTag("wallpaper_confirm_chat_btn")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { activePopup = PendingWallpaperPopup.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Separate Confirmation Popup for Phone Home Screen
    if (activePopup == PendingWallpaperPopup.CONFIRM_HOME) {
        AlertDialog(
            onDismissRequest = { activePopup = PendingWallpaperPopup.NONE },
            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
            title = { Text(stringResource(R.string.wallpaper_confirm_home_title)) },
            text = { Text(stringResource(R.string.wallpaper_confirm_home_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        activePopup = PendingWallpaperPopup.NONE
                        onConfirmSystemWallpaper(SystemWallpaperTarget.HOME)
                    },
                    modifier = Modifier.testTag("wallpaper_confirm_home_btn")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { activePopup = PendingWallpaperPopup.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Separate Confirmation Popup for Phone Lock Screen
    if (activePopup == PendingWallpaperPopup.CONFIRM_LOCK) {
        AlertDialog(
            onDismissRequest = { activePopup = PendingWallpaperPopup.NONE },
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            title = { Text(stringResource(R.string.wallpaper_confirm_lock_title)) },
            text = { Text(stringResource(R.string.wallpaper_confirm_lock_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        activePopup = PendingWallpaperPopup.NONE
                        onConfirmSystemWallpaper(SystemWallpaperTarget.LOCK)
                    },
                    modifier = Modifier.testTag("wallpaper_confirm_lock_btn")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { activePopup = PendingWallpaperPopup.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Separate Download Choice Popup (Gallery vs Downloads folder)
    if (activePopup == PendingWallpaperPopup.CHOOSE_DOWNLOAD) {
        AlertDialog(
            onDismissRequest = { activePopup = PendingWallpaperPopup.NONE },
            icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
            title = { Text(stringResource(R.string.wallpaper_download_popup_title)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.wallpaper_download_popup_body),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = { triggerDownload(WallpaperExportTarget.GALLERY) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_download_gallery_btn")
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_download_to_gallery))
                    }
                    OutlinedButton(
                        onClick = { triggerDownload(WallpaperExportTarget.DOWNLOADS) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_download_folder_btn")
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_download_to_folder))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { activePopup = PendingWallpaperPopup.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun WallpaperActionTile(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = RoundedCornerShape(16.dp),
        border = if (highlighted) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = modifier
            .heightIn(min = 54.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
