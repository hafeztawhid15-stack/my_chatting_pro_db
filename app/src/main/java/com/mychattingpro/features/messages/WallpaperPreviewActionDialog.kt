package com.mychattingpro.features.messages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wallpaper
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
    val builtInOption: ChatWallpaperOption? = null,
    val thumbnailUrl: String = "",
    val thumbCacheKey: String? = null
)

private enum class PreviewPopupState {
    NONE,
    DOWNLOAD_OPTIONS,
    SET_OPTIONS
}

/**
 * Full-screen wallpaper preview with 3 sleek bottom buttons:
 * Download (Gallery vs App local storage popup),
 * Set (Chat screen, Home screen, Lock screen popup),
 * and Share (Android share sheet).
 */
@Composable
fun WallpaperPreviewActionDialog(
    selection: WallpaperPreviewSelection,
    isBusy: Boolean,
    networkModule: NetworkModule,
    onConfirmChatScreen: () -> Unit,
    onConfirmSystemWallpaper: (SystemWallpaperTarget) -> Unit,
    onSaveToGallery: () -> Unit,
    onSaveToAppStorage: () -> Unit,
    onShareWallpaper: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activePopup by remember { mutableStateOf(PreviewPopupState.NONE) }
    var pendingGallerySave by remember { mutableStateOf(false) }

    val legacyWritePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldSave = pendingGallerySave
        pendingGallerySave = false
        if (granted && shouldSave) {
            onSaveToGallery()
        }
    }

    fun triggerGalleryDownload() {
        activePopup = PreviewPopupState.NONE
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingGallerySave = true
                legacyWritePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        onSaveToGallery()
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ConfigureFullScreenDialogWindow()
        val (safeTopInset, safeBottomInset) = rememberSafeSystemBarInsets()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("wallpaper_preview_action_dialog")
        ) {
            // Full-bleed Wallpaper Preview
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
                    val resolvedKey = selection.thumbCacheKey ?: "wp_thumb:${selection.wallpaperId}"
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(localFile ?: selection.imageUrl)
                            .placeholderMemoryCacheKey(resolvedKey)
                            .crossfade(160)
                            .build(),
                        imageLoader = networkModule.imageLoader,
                        contentDescription = selection.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Top Scrim + Header
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .padding(top = safeTopInset)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.42f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = { if (!isBusy) onDismiss() },
                            modifier = Modifier.testTag("wallpaper_preview_close")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = Color.White
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selection.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            selection.categoryLabel.takeIf { it.isNotBlank() },
                            selection.resolution.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Bottom Glass Dock with 3 Actions: Download, Set, Share
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .padding(bottom = maxOf(safeBottomInset, 28.dp) + 14.dp)
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.52f),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PreviewDockButton(
                            icon = Icons.Rounded.Download,
                            label = stringResource(R.string.wallpaper_action_download),
                            enabled = !isBusy,
                            testTag = "wallpaper_action_download",
                            onClick = { activePopup = PreviewPopupState.DOWNLOAD_OPTIONS },
                            modifier = Modifier.weight(1f)
                        )
                        PreviewDockButton(
                            icon = Icons.Rounded.Wallpaper,
                            label = stringResource(R.string.wallpaper_action_set),
                            highlighted = true,
                            enabled = !isBusy,
                            testTag = "wallpaper_action_set",
                            onClick = { activePopup = PreviewPopupState.SET_OPTIONS },
                            modifier = Modifier.weight(1f)
                        )
                        PreviewDockButton(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.action_share),
                            enabled = !isBusy,
                            testTag = "wallpaper_action_share",
                            onClick = onShareWallpaper,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                }
            }
        }
    }

    // Download Choice Popup: Gallery vs App Local Storage
    if (activePopup == PreviewPopupState.DOWNLOAD_OPTIONS) {
        AlertDialog(
            onDismissRequest = { activePopup = PreviewPopupState.NONE },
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
                        onClick = { triggerGalleryDownload() },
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
                        onClick = {
                            activePopup = PreviewPopupState.NONE
                            onSaveToAppStorage()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_download_app_btn")
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_download_to_app))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { activePopup = PreviewPopupState.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Set Wallpaper Choice Popup: Chat Screen / Home Screen / Lock Screen
    if (activePopup == PreviewPopupState.SET_OPTIONS) {
        AlertDialog(
            onDismissRequest = { activePopup = PreviewPopupState.NONE },
            icon = { Icon(Icons.Rounded.Wallpaper, contentDescription = null) },
            title = { Text(stringResource(R.string.wallpaper_set_popup_title)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            activePopup = PreviewPopupState.NONE
                            onConfirmChatScreen()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_set_chat_btn")
                    ) {
                        Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_action_chat_screen))
                    }
                    OutlinedButton(
                        onClick = {
                            activePopup = PreviewPopupState.NONE
                            onConfirmSystemWallpaper(SystemWallpaperTarget.HOME)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_set_home_btn")
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_action_home_screen))
                    }
                    OutlinedButton(
                        onClick = {
                            activePopup = PreviewPopupState.NONE
                            onConfirmSystemWallpaper(SystemWallpaperTarget.LOCK)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_set_lock_btn")
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.wallpaper_action_lock_screen))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { activePopup = PreviewPopupState.NONE }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PreviewDockButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (highlighted) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .heightIn(min = 54.dp)
            .padding(horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else Color.White,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimary else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
