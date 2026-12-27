package com.mychattingpro.features.share

import android.media.MediaMetadataRetriever
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.domain.models.Conversation
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.features.common.UserAvatar
import com.mychattingpro.features.media.MediaUploadHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingShareOverlay(
    payload: IncomingSharePayload,
    viewModel: ShareTargetViewModel,
    networkModule: NetworkModule,
    onCancel: () -> Unit,
    onShareCompleted: (Conversation) -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()

    LaunchedEffect(payload.shareId) {
        viewModel.bindPayload(payload)
    }

    LaunchedEffect(state.error) {
        val err = state.error ?: return@LaunchedEffect
        Toast.makeText(context, err.toLocalizedMessage(context), Toast.LENGTH_LONG).show()
        viewModel.clearError()
    }

    BackHandler(enabled = !state.isSending) {
        onCancel()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    modifier = Modifier.statusBarsPadding(),
                    title = {
                        Text(
                            text = stringResource(R.string.share_to_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!state.isSending) onCancel() },
                            enabled = !state.isSending,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("share_cancel_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel)
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(visible = state.isSending) {
                            LinearProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                        val canSend = !state.isSending &&
                            state.selectedConversationIds.isNotEmpty() &&
                            (payload.hasMedia || state.messageText.isNotBlank())
                        Button(
                            onClick = {
                                viewModel.sendToSelectedChats(payload) { firstConv ->
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.share_success_notice),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onShareCompleted(firstConv)
                                }
                            },
                            enabled = canSend,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("share_send_button")
                        ) {
                            if (state.isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.share_sending))
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.selectedConversationIds.isEmpty()) {
                                        stringResource(R.string.share_send_button)
                                    } else {
                                        stringResource(R.string.share_send_count, state.selectedConversationIds.size)
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                SharedContentPreviewCard(
                    payload = payload,
                    messageText = state.messageText,
                    onMessageTextChanged = viewModel::onMessageTextChanged,
                    enabled = !state.isSending
                )

                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChanged,
                    singleLine = true,
                    enabled = !state.isSending,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null
                        )
                    },
                    placeholder = {
                        Text(stringResource(R.string.share_search_chats_hint))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("share_search_input")
                )

                Text(
                    text = stringResource(R.string.share_select_chat_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )

                if (conversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.share_no_chats_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(conversations, key = { it.id }) { conv ->
                            val isSelected = conv.id in state.selectedConversationIds
                            ShareConversationRow(
                                conversation = conv,
                                selected = isSelected,
                                networkModule = networkModule,
                                enabled = !state.isSending,
                                onClick = { viewModel.toggleConversationSelection(conv.id) }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedContentPreviewCard(
    payload: IncomingSharePayload,
    messageText: String,
    onMessageTextChanged: (String) -> Unit,
    enabled: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (payload.hasMedia) {
                val allImages = payload.items.all { it.messageType == MessageType.IMAGE }
                val allVideos = payload.items.all { it.messageType == MessageType.VIDEO }
                val summaryText = when {
                    payload.items.size == 1 -> {
                        val first = payload.items.first()
                        "${first.displayName} • ${MediaUploadHelper.formatFileSize(first.sizeBytes)}"
                    }
                    allImages -> stringResource(R.string.share_items_photo_count, payload.items.size)
                    allVideos -> stringResource(R.string.share_items_video_count, payload.items.size)
                    else -> stringResource(R.string.share_items_mixed_count, payload.items.size)
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(payload.items, key = { "${it.displayName}_${it.uri}" }) { item ->
                        SharedMediaThumbnailTile(item = item)
                    }
                }

                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                OutlinedTextField(
                    value = messageText,
                    onValueChange = onMessageTextChanged,
                    enabled = enabled,
                    maxLines = 3,
                    placeholder = {
                        Text(stringResource(R.string.share_caption_hint))
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_caption_input")
                )
            } else {
                Text(
                    text = stringResource(R.string.share_text_badge),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = messageText,
                    onValueChange = onMessageTextChanged,
                    enabled = enabled,
                    minLines = 2,
                    maxLines = 5,
                    placeholder = {
                        Text(stringResource(R.string.share_text_hint))
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_text_input")
                )
            }
        }
    }
}

@Composable
private fun SharedMediaThumbnailTile(item: SharedMediaDraft) {
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when (item.messageType) {
            MessageType.IMAGE -> {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            MessageType.VIDEO -> {
                val context = LocalContext.current
                val videoThumb by produceState<ImageBitmap?>(initialValue = null, item.stagedFile, item.uri) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val retriever = MediaMetadataRetriever()
                            try {
                                val stagedPath = item.stagedFile?.absolutePath
                                if (!stagedPath.isNullOrBlank()) {
                                    retriever.setDataSource(stagedPath)
                                } else {
                                    retriever.setDataSource(context, item.uri)
                                }
                                retriever.getFrameAtTime(0L)?.asImageBitmap()
                            } finally {
                                retriever.release()
                            }
                        }.getOrNull()
                    }
                }
                if (videoThumb != null) {
                    Image(
                        bitmap = videoThumb!!,
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = item.displayName,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            MessageType.AUDIO, MessageType.VOICE -> {
                Icon(
                    imageVector = Icons.Rounded.Audiotrack,
                    contentDescription = item.displayName,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = item.displayName,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun ShareConversationRow(
    conversation: Conversation,
    selected: Boolean,
    networkModule: NetworkModule,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("share_chat_row_${conversation.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UserAvatar(
            displayName = conversation.peerDisplayName,
            avatarMediaId = conversation.peerAvatarMediaId,
            networkModule = networkModule,
            size = 48.dp,
            isOnline = conversation.peerIsOnline,
            enablePreviewOnTap = false
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conversation.peerDisplayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val rawPreview = conversation.lastMessagePreview?.takeIf { it.isNotBlank() }
            val subtitle = when {
                rawPreview == "Message deleted" -> stringResource(R.string.msg_deleted_placeholder)
                rawPreview == "Photo" && conversation.lastMessageType == MessageType.IMAGE ->
                    stringResource(R.string.reply_quoted_photo)
                rawPreview == "Video" && conversation.lastMessageType == MessageType.VIDEO ->
                    stringResource(R.string.reply_quoted_video)
                rawPreview == "Voice message" && conversation.lastMessageType == MessageType.VOICE ->
                    stringResource(R.string.reply_quoted_voice)
                rawPreview == "Audio file" && conversation.lastMessageType == MessageType.AUDIO ->
                    stringResource(R.string.reply_quoted_audio)
                rawPreview == "Document / File" && conversation.lastMessageType == MessageType.FILE ->
                    stringResource(R.string.reply_quoted_file)
                rawPreview != null -> rawPreview
                else -> conversation.peerAbout.takeIf { it.isNotBlank() }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface
                )
                .border(
                    width = 2.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
