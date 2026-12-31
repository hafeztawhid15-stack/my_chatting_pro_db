package com.mychattingpro.features.messages

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.mychattingpro.core.common.OfflineMediaCache
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.domain.models.Message
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.features.common.LinkAndPhoneSafetyHelper
import com.mychattingpro.features.common.LinkSafetyLevel
import com.mychattingpro.features.common.MessageToken
import com.mychattingpro.features.media.MediaUploadHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSearchTopBar(
    query: String,
    matchCount: Int,
    activeMatchIndex: Int,
    onQueryChange: (String) -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    TopAppBar(
        navigationIcon = {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("chat_search_close")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.chat_search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("chat_search_input")
                    )
                }
                if (query.isNotBlank()) {
                    val label = if (matchCount > 0) "${activeMatchIndex + 1}/$matchCount" else "0/0"
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("chat_search_clear")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                }
            }
            IconButton(
                onClick = onPrevMatch,
                enabled = matchCount > 0,
                modifier = Modifier.testTag("chat_search_prev")
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.chat_search_prev))
            }
            IconButton(
                onClick = onNextMatch,
                enabled = matchCount > 0,
                modifier = Modifier.testTag("chat_search_next")
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.chat_search_next))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMediaGalleryDialog(
    messages: List<Message>,
    networkModule: NetworkModule,
    language: AppLanguage,
    onOpenMedia: (Message) -> Unit,
    onOpenFile: (Message) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }

    val mediaMessages = remember(messages) {
        messages
            .filter {
                it.deletedForAllAtMs == null &&
                    (it.type == MessageType.IMAGE || it.type == MessageType.VIDEO) &&
                    (it.media != null || !it.localUri.isNullOrBlank())
            }
            .sortedByDescending { it.createdAtMs }
    }
    val fileMessages = remember(messages) {
        messages
            .filter {
                it.deletedForAllAtMs == null &&
                    it.type == MessageType.FILE &&
                    it.media != null
            }
            .sortedByDescending { it.createdAtMs }
    }
    val sharedLinks = remember(messages) {
        val seen = linkedSetOf<String>()
        val result = mutableListOf<Pair<String, Long>>()
        messages
            .filter { it.deletedForAllAtMs == null && !it.bodyText.isNullOrBlank() }
            .sortedByDescending { it.createdAtMs }
            .forEach { msg ->
                val tokens = LinkAndPhoneSafetyHelper.parseMessageInteractiveTokens(msg.bodyText.orEmpty())
                tokens.forEach { token ->
                    if (token is MessageToken.Url && seen.add(token.url)) {
                        result.add(token.url to msg.createdAtMs)
                    }
                }
            }
        result
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 340.dp, max = 640.dp)
                .testTag("shared_media_gallery_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chat_menu_shared_media),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("shared_media_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }

                val tabs = listOf(
                    "${stringResource(R.string.shared_tab_media)} (${mediaMessages.size})",
                    "${stringResource(R.string.shared_tab_files)} (${fileMessages.size})",
                    "${stringResource(R.string.shared_tab_links)} (${sharedLinks.size})"
                )
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("shared_media_tab_$idx")
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 240.dp, max = 500.dp)
                ) {
                    when (selectedTab) {
                        0 -> {
                            if (mediaMessages.isEmpty()) {
                                EmptyGalleryState(stringResource(R.string.shared_media_empty))
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    contentPadding = PaddingValues(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(mediaMessages, key = { it.id }) { msg ->
                                        val isVideo = msg.type == MessageType.VIDEO
                                        val localFile = remember(msg.media?.id, msg.localUri) {
                                            if (isVideo) null else OfflineMediaCache.findImageFile(
                                                context = context,
                                                mediaId = msg.media?.id,
                                                localUri = msg.localUri
                                            )
                                        }
                                        val model: Any? = localFile
                                            ?: msg.media?.id?.let { networkModule.mediaContentUrl(it) }
                                            ?: msg.localUri
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onDismiss()
                                                    onOpenMedia(msg)
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (!isVideo && model != null) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(model)
                                                            .crossfade(true)
                                                            .build(),
                                                        imageLoader = networkModule.imageLoader,
                                                        contentDescription = msg.media?.originalFilename,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(Color.Black.copy(alpha = 0.78f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Surface(
                                                            color = Color.White.copy(alpha = 0.22f),
                                                            shape = CircleShape,
                                                            modifier = Modifier.size(38.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.PlayArrow,
                                                                    contentDescription = stringResource(R.string.attach_video),
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(22.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (fileMessages.isEmpty()) {
                                EmptyGalleryState(stringResource(R.string.shared_files_empty))
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(fileMessages, key = { it.id }) { msg ->
                                        val media = msg.media ?: return@items
                                        val isApk = MediaUploadHelper.isApkFile(media.originalFilename, media.mimeType)
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    onDismiss()
                                                    onOpenFile(msg)
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isApk) Icons.Rounded.Android else Icons.Rounded.InsertDriveFile,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = media.originalFilename,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${MediaUploadHelper.formatFileSize(media.sizeBytes)} • ${
                                                            DateTimeFormatters.formatExactDateTime(msg.createdAtMs, language)
                                                        }",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.Download,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            if (sharedLinks.isEmpty()) {
                                EmptyGalleryState(stringResource(R.string.shared_links_empty))
                            } else {
                                val isBengali = language == AppLanguage.BENGALI
                                LazyColumn(
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(sharedLinks, key = { it.first }) { (url, ts) ->
                                        val check = remember(url, isBengali) {
                                            LinkAndPhoneSafetyHelper.analyzeUrl(url, isBengali)
                                        }
                                        val badgeIcon = when (check.level) {
                                            LinkSafetyLevel.SAFE -> Icons.Rounded.VerifiedUser
                                            LinkSafetyLevel.CAUTION -> Icons.Rounded.WarningAmber
                                            LinkSafetyLevel.DANGEROUS -> Icons.Rounded.GppBad
                                        }
                                        val badgeTint = when (check.level) {
                                            LinkSafetyLevel.SAFE -> MaterialTheme.colorScheme.primary
                                            LinkSafetyLevel.CAUTION -> MaterialTheme.colorScheme.tertiary
                                            LinkSafetyLevel.DANGEROUS -> MaterialTheme.colorScheme.error
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    onDismiss()
                                                    onOpenUrl(url)
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = badgeIcon,
                                                    contentDescription = null,
                                                    tint = badgeTint,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = check.host.ifBlank { url },
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = url,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = DateTimeFormatters.formatExactDateTime(ts, language),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyGalleryState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ChatWallpaperPickerDialog(
    selectedWallpaperId: String,
    isSaving: Boolean,
    onSelectWallpaper: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 420.dp, max = 680.dp)
                .testTag("chat_wallpaper_picker_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wallpaper,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.chat_menu_wallpaper),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_shared_notice),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("wallpaper_picker_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    // Default theme reset tile
                    item(key = ChatWallpaperCatalog.DEFAULT_ID) {
                        val isSelected = selectedWallpaperId == ChatWallpaperCatalog.DEFAULT_ID
                        WallpaperGridTile(
                            title = stringResource(R.string.wallpaper_default),
                            isSelected = isSelected,
                            enabled = !isSaving,
                            onClick = { onSelectWallpaper(ChatWallpaperCatalog.DEFAULT_ID) },
                            testTag = "wallpaper_tile_default"
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    // 25 handcrafted wallpapers
                    items(ChatWallpaperCatalog.ALL, key = { it.id }) { wp ->
                        val isSelected = selectedWallpaperId == wp.id
                        WallpaperGridTile(
                            title = stringResource(wp.nameRes),
                            isSelected = isSelected,
                            enabled = !isSaving,
                            onClick = { onSelectWallpaper(wp.id) },
                            testTag = "wallpaper_tile_${wp.id}"
                        ) {
                            ChatWallpaperBackground(
                                wallpaper = wp,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperGridTile(
    title: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    preview: @Composable () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(2.dp)
            .testTag(testTag)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            border = if (isSelected) {
                BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.76f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                preview()
                // Tiny sample bubbles for realistic feel
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.85f))
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .fillMaxWidth(0.55f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.90f))
                    )
                }
                if (isSelected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun DisappearingMessagesDialog(
    currentSeconds: Int,
    onSelectSeconds: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("disappearing_messages_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(stringResource(R.string.chat_menu_disappearing)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.disappearing_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ChatSharedSettings.ALLOWED_TIMERS.forEach { seconds ->
                    val label = ChatSharedSettings.timerLabel(context, seconds)
                    val selected = currentSeconds == seconds
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectSeconds(seconds)
                                onDismiss()
                            }
                            .testTag("disappearing_option_$seconds")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onSelectSeconds(seconds)
                                    onDismiss()
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

object ChatExportHelper {
    fun buildPlainTextExport(
        context: Context,
        peerName: String,
        myUserId: String?,
        messages: List<Message>,
        language: AppLanguage
    ): String {
        val sb = StringBuilder()
        sb.appendLine("MY CHATTING PRO — $peerName")
        sb.appendLine("======================================")
        messages.sortedBy { it.createdAtMs }.forEach { msg ->
            if (msg.deletedForAllAtMs != null) return@forEach
            val time = DateTimeFormatters.formatExactDateTime(msg.createdAtMs, language)
            val sender = if (msg.senderId == myUserId) {
                context.getString(R.string.export_sender_me)
            } else {
                peerName
            }
            val content = buildString {
                when (msg.type) {
                    MessageType.IMAGE -> append("[${context.getString(R.string.reply_quoted_photo)}]")
                    MessageType.VIDEO -> append("[${context.getString(R.string.reply_quoted_video)}]")
                    MessageType.VOICE -> append("[${context.getString(R.string.reply_quoted_voice)}]")
                    MessageType.AUDIO -> append("[${context.getString(R.string.reply_quoted_audio)}]")
                    MessageType.FILE -> append("[${msg.media?.originalFilename ?: context.getString(R.string.reply_quoted_file)}]")
                    else -> Unit
                }
                val body = msg.bodyText?.trim().orEmpty()
                if (body.isNotEmpty()) {
                    if (isNotEmpty()) append(" ")
                    append(body)
                }
            }.ifBlank { "[Media]" }
            sb.appendLine("[$time] $sender: $content")
        }
        return sb.toString()
    }
}
