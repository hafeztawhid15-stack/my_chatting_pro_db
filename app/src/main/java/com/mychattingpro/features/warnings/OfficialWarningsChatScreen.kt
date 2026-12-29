package com.mychattingpro.features.warnings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.network.CloudflareApiService
import com.mychattingpro.core.network.OfficialWarningDto
import com.mychattingpro.core.network.RealtimeEvent
import com.mychattingpro.core.network.ReplyOfficialWarningRequestDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.ByteArrayOutputStream
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficialWarningsChatScreen(
    apiService: CloudflareApiService,
    incomingEvents: SharedFlow<RealtimeEvent.OfficialWarningReceived>,
    language: AppLanguage,
    onReadCleared: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var warnings by remember { mutableStateOf<List<OfficialWarningDto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var expandedWarningId by remember { mutableStateOf<String?>(null) }
    var replyTarget by remember { mutableStateOf<OfficialWarningDto?>(null) }
    var isSubmittingReply by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    suspend fun loadWarnings(markRead: Boolean = true) {
        isLoading = true
        errorMessage = null
        try {
            val resp = apiService.getOfficialWarnings()
            val nowMs = System.currentTimeMillis()
            val activeWarnings = resp.warnings
                .filter { isOfficialWarningActive(it, nowMs) }
                .sortedBy { it.createdAtMs }
            warnings = activeWarnings
            val activeUnreadCount = activeWarnings.count { it.readAtMs == null }
            if (markRead && activeUnreadCount > 0) {
                runCatching { apiService.markOfficialWarningsRead() }
                onReadCleared()
            }
        } catch (e: Exception) {
            errorMessage = context.getString(R.string.err_server)
        } finally {
            isLoading = false
        }
    }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        loadWarnings(markRead = true)
    }

    LaunchedEffect(incomingEvents) {
        incomingEvents.collect {
            loadWarnings(markRead = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("official_chat_back_button")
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_art_clean),
                            contentDescription = stringResource(R.string.official_chat_title),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                        )
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.official_chat_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = stringResource(R.string.official_chat_verified_cd),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.official_chat_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { loadWarnings(markRead = true) } },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("official_chat_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_retry)
                        )
                    }
                }
            )
        }
        // Intentionally NO bottom chat input bar and NO photo bar — user can only reply once per warning by tapping it.
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface)
        ) {
            when {
                isLoading && warnings.isEmpty() -> {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag("official_chat_loading")
                    )
                }
                errorMessage != null && warnings.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { scope.launch { loadWarnings(markRead = true) } },
                            modifier = Modifier.testTag("official_chat_retry_button")
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
                warnings.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp)
                            .widthIn(max = 420.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_art_clean),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape)
                        )
                        Text(
                            text = stringResource(R.string.official_chat_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.official_chat_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                            .align(Alignment.TopCenter),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(warnings, key = { it.id }) { warning ->
                            val hasReplied = warning.repliedAtMs != null
                            val isExpanded = !hasReplied && expandedWarningId == warning.id
                            WarningMessageItem(
                                warning = warning,
                                language = language,
                                isExpanded = isExpanded,
                                onToggleExpand = {
                                    if (!hasReplied) {
                                        expandedWarningId = if (isExpanded) null else warning.id
                                    }
                                },
                                onReplyClick = {
                                    if (!hasReplied) {
                                        replyTarget = warning
                                    }
                                },
                                onOpenPhoto = { bmp -> previewBitmap = bmp }
                            )
                        }
                    }
                }
            }
        }
    }

    val activeTarget = replyTarget
    if (activeTarget != null) {
        OneTimeReplyDialog(
            warning = activeTarget,
            isSubmitting = isSubmittingReply,
            onDismiss = {
                if (!isSubmittingReply) replyTarget = null
            },
            onSend = { text, imageBase64, imageMime ->
                scope.launch {
                    isSubmittingReply = true
                    try {
                        val resp = apiService.replyOfficialWarning(
                            warningId = activeTarget.id,
                            body = ReplyOfficialWarningRequestDto(
                                text = text.trim().takeIf { it.isNotEmpty() },
                                imageBase64 = imageBase64,
                                imageMime = imageMime
                            )
                        )
                        val updated = resp.warning
                        warnings = warnings.map { item ->
                            if (item.id == activeTarget.id && updated != null) updated else item
                        }
                        expandedWarningId = null
                        replyTarget = null
                        Toast.makeText(
                            context,
                            context.getString(R.string.official_chat_reply_sent),
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (e: HttpException) {
                        if (e.code() == 409) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.official_chat_already_replied),
                                Toast.LENGTH_LONG
                            ).show()
                            replyTarget = null
                            expandedWarningId = null
                            loadWarnings(markRead = true)
                        } else if (e.code() == 404) {
                            replyTarget = null
                            expandedWarningId = null
                            loadWarnings(markRead = true)
                        } else if (e.code() == 413) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.official_chat_image_too_large),
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.err_server),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.err_server),
                            Toast.LENGTH_LONG
                        ).show()
                    } finally {
                        isSubmittingReply = false
                    }
                }
            }
        )
    }

    previewBitmap?.let { bmp ->
        FullScreenBitmapPreviewDialog(
            bitmap = bmp,
            onDismiss = { previewBitmap = null }
        )
    }
}

@Composable
private fun WarningMessageItem(
    warning: OfficialWarningDto,
    language: AppLanguage,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onReplyClick: () -> Unit,
    onOpenPhoto: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    val hasReplied = warning.repliedAtMs != null
    val sentTime = remember(warning.createdAtMs, language) {
        if (warning.createdAtMs > 0L) {
            DateTimeFormatters.formatChatListTime(context, warning.createdAtMs, language)
        } else {
            ""
        }
    }
    val replyBitmap = remember(warning.replyImageBase64) {
        decodeBase64Bitmap(warning.replyImageBase64)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Incoming official warning bubble from Tawhid Sheikh
        Column(
            modifier = Modifier.fillMaxWidth(0.88f),
            horizontalAlignment = Alignment.Start
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 6.dp,
                    topEnd = 18.dp,
                    bottomEnd = 18.dp,
                    bottomStart = 18.dp
                ),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = 6.dp,
                            topEnd = 18.dp,
                            bottomEnd = 18.dp,
                            bottomStart = 18.dp
                        )
                    )
                    .then(
                        if (!hasReplied) {
                            Modifier.clickable(onClick = onToggleExpand)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("official_warning_bubble_${warning.id}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.official_chat_warning_label),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (sentTime.isNotBlank()) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = sentTime,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.72f)
                            )
                        }
                    }
                    Text(
                        text = warning.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    if (!hasReplied) {
                        Text(
                            text = stringResource(R.string.official_chat_tap_to_reply_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.72f)
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.official_chat_replied_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Reveal Reply button ONLY after tapping an unreplied warning bubble
            AnimatedVisibility(visible = isExpanded && !hasReplied) {
                Button(
                    onClick = onReplyClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .heightIn(min = 48.dp)
                        .testTag("official_warning_reply_button_${warning.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.official_chat_reply_button),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // User's one-time reply bubble (right-aligned)
        if (hasReplied) {
            val replyTime = remember(warning.repliedAtMs, language) {
                warning.repliedAtMs?.takeIf { it > 0L }?.let {
                    DateTimeFormatters.formatChatListTime(context, it, language)
                }.orEmpty()
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 6.dp,
                        bottomEnd = 18.dp,
                        bottomStart = 18.dp
                    ),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .testTag("official_warning_user_reply_${warning.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.official_chat_your_reply_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (replyTime.isNotBlank()) {
                                Text(
                                    text = replyTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                )
                            }
                        }
                        if (replyBitmap != null) {
                            Image(
                                bitmap = replyBitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.official_chat_photo_preview_cd),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenPhoto(replyBitmap) }
                            )
                        }
                        if (!warning.replyText.isNullOrBlank()) {
                            Text(
                                text = warning.replyText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OneTimeReplyDialog(
    warning: OfficialWarningDto,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSend: (text: String, imageBase64: String?, imageMime: String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var replyText by remember { mutableStateOf("") }
    var selectedImageBase64 by remember { mutableStateOf<String?>(null) }
    var selectedPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isCompressing by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isCompressing = true
            val encoded = withContext(Dispatchers.IO) {
                compressImageToBase64Jpeg(context, uri)
            }
            isCompressing = false
            if (encoded == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.official_chat_image_too_large),
                    Toast.LENGTH_LONG
                ).show()
            } else {
                selectedImageBase64 = encoded.first
                selectedPreviewBitmap = encoded.second
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.official_chat_reply_dialog_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = stringResource(R.string.official_chat_reply_dialog_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = replyText,
                    onValueChange = { if (it.length <= 1000) replyText = it },
                    placeholder = { Text(stringResource(R.string.official_chat_reply_hint)) },
                    minLines = 3,
                    maxLines = 5,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("official_reply_text_input")
                )

                if (isCompressing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.official_chat_attach_photo),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else if (selectedPreviewBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        Image(
                            bitmap = selectedPreviewBitmap!!.asImageBitmap(),
                            contentDescription = stringResource(R.string.official_chat_photo_preview_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    selectedImageBase64 = null
                                    selectedPreviewBitmap = null
                                },
                                enabled = !isSubmitting,
                                modifier = Modifier.testTag("official_reply_remove_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.official_chat_remove_photo_cd),
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isSubmitting && !isCompressing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("official_reply_attach_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (selectedImageBase64 == null) R.string.official_chat_attach_photo
                            else R.string.official_chat_change_photo
                        )
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = replyText.trim()
                    if (trimmed.isEmpty() && selectedImageBase64 == null) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.official_chat_reply_empty_error),
                            Toast.LENGTH_SHORT
                        ).show()
                        return@Button
                    }
                    onSend(
                        trimmed,
                        selectedImageBase64,
                        if (selectedImageBase64 != null) "image/jpeg" else null
                    )
                },
                enabled = !isSubmitting && !isCompressing,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("official_reply_send_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(stringResource(R.string.official_chat_send_reply))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun FullScreenBitmapPreviewDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.official_chat_photo_preview_cd),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
            Surface(
                shape = CircleShape,
                color = Color(0xCC1E293B),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 40.dp, end = 16.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("official_photo_preview_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.official_chat_close_preview_cd),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

internal fun decodeBase64Bitmap(rawBase64: String?): Bitmap? {
    if (rawBase64.isNullOrBlank()) return null
    return runCatching {
        val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

private fun compressImageToBase64Jpeg(context: Context, uri: Uri): Pair<String, Bitmap>? {
    return runCatching {
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxEdge = max(info.size.width, info.size.height)
                if (maxEdge > 1080) {
                    val scale = 1080f / maxEdge.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } ?: return null

        val maxDim = 960
        val ratio = max(decoded.width, decoded.height).toFloat() / maxDim.toFloat()
        val resized = if (ratio > 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width / ratio).toInt().coerceAtLeast(1),
                (decoded.height / ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        val stream = ByteArrayOutputStream()
        var quality = 80
        var bytes: ByteArray
        do {
            stream.reset()
            resized.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            bytes = stream.toByteArray()
            quality -= 12
        } while (bytes.size > 580_000 && quality >= 28)

        if (bytes.size > 650_000) return null
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: resized
        base64 to preview
    }.getOrNull()
}

private fun isOfficialWarningActive(warning: OfficialWarningDto, nowMs: Long): Boolean {
    val effectiveTimestampMs = warning.repliedAtMs ?: warning.createdAtMs
    return effectiveTimestampMs > nowMs - com.mychattingpro.OFFICIAL_WARNING_RETENTION_MS
}

