package com.mychattingpro.features.messages

import android.Manifest
import android.net.Uri
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.common.OfflineMediaCache
import com.mychattingpro.core.common.findActivity
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.repository.MessageRepository
import com.mychattingpro.domain.repository.PrivateChatRepository
import com.mychattingpro.features.media.MediaUploadHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private enum class ViewerDeleteStep {
    NONE,
    CHOOSE_SCOPE,
    CONFIRM_FOR_ME,
    CONFIRM_FOR_EVERYONE
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    mediaId: String,
    filename: String,
    isVideo: Boolean,
    messageId: String? = null,
    isMine: Boolean = false,
    isPrivate: Boolean = false,
    networkModule: NetworkModule,
    messageRepository: MessageRepository,
    privateChatRepository: PrivateChatRepository? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var videoPlaybackUri by remember(mediaId) { mutableStateOf<Uri?>(null) }
    var isResolvingVideo by remember(mediaId) { mutableStateOf(isVideo) }
    var errorMessage by remember(mediaId) { mutableStateOf<String?>(null) }
    var retryTrigger by remember(mediaId) { mutableIntStateOf(0) }
    var isSavingMedia by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var deleteStep by remember { mutableStateOf(ViewerDeleteStep.NONE) }

    fun streamDownloadToFile(url: String, target: File, expectVideo: Boolean = isVideo): Boolean {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.dl.tmp")
        return runCatching {
            var writtenBytes = 0L
            var expectedBytes = -1L
            networkModule.okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                // Never commit non-200 responses (e.g. partial 206 chunks or error pages) as a complete cached file
                if (response.code != 200) return false
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (expectVideo && (contentType.contains("text/html") || contentType.contains("application/json"))) {
                    return false
                }
                val body = response.body ?: return false
                expectedBytes = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            writtenBytes += read
                        }
                        output.flush()
                    }
                }
            }
            val minBytes = if (expectVideo) 256L else 1L
            val lengthComplete = expectedBytes <= 0L || writtenBytes >= expectedBytes
            if (temp.exists() && writtenBytes >= minBytes && lengthComplete) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                true
            } else {
                temp.delete()
                false
            }
        }.getOrElse {
            temp.delete()
            false
        }
    }

    fun startSaveToGallery() {
        if (isSavingMedia || isDeleting) return
        isSavingMedia = true
        scope.launch {
            val savedResult = runCatching {
                val (sourceFile, deleteAfter) = withContext(Dispatchers.IO) {
                    val tempDir = File(context.cacheDir, "temp_media").apply { mkdirs() }
                    val targetFile: File
                    val shouldDelete: Boolean
                    if (isVideo) {
                        OfflineMediaCache.findVideoFile(context, mediaId)?.let { existing ->
                            return@withContext (existing to false)
                        }
                        targetFile = OfflineMediaCache.videoFile(context, mediaId)
                        shouldDelete = false
                    } else {
                        OfflineMediaCache.findImageFile(context, mediaId)?.let { existing ->
                            return@withContext (existing to false)
                        }
                        targetFile = File(tempDir, "viewer_img_${UUID.randomUUID()}.tmp")
                        shouldDelete = true
                    }

                    val directUrl = networkModule.mediaContentUrl(mediaId)
                    if (streamDownloadToFile(directUrl, targetFile)) {
                        return@withContext (targetFile to shouldDelete)
                    }
                    val signedUrl = messageRepository.getSignedMediaUrl(mediaId).getOrThrow()
                    if (streamDownloadToFile(signedUrl, targetFile)) {
                        return@withContext (targetFile to shouldDelete)
                    }
                    targetFile.delete()
                    error("Failed to download media")
                }

                try {
                    val defaultExt = if (isVideo) "mp4" else "jpg"
                    val resolvedName = filename.ifBlank { "MCP_${System.currentTimeMillis()}.$defaultExt" }
                    MediaUploadHelper.saveMediaFileToGallery(
                        context = context,
                        sourceFile = sourceFile,
                        isVideo = isVideo,
                        preferredFilename = resolvedName
                    )
                } finally {
                    if (deleteAfter) {
                        sourceFile.delete()
                    }
                }
            }
            isSavingMedia = false
            savedResult.onSuccess {
                Toast.makeText(
                    context,
                    context.getString(
                        if (isVideo) R.string.media_video_saved_to_gallery
                        else R.string.media_saved_to_gallery
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.media_save_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val galleryPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSaveToGallery()
        } else {
            Toast.makeText(context, context.getString(R.string.perm_denied), Toast.LENGTH_LONG).show()
        }
    }

    fun executeDelete(forEveryone: Boolean) {
        val targetMsgId = messageId?.takeIf { it.isNotBlank() } ?: return
        isDeleting = true
        scope.launch {
            val result = when {
                forEveryone && isPrivate && privateChatRepository != null ->
                    privateChatRepository.deleteOwnPrivateMessage(targetMsgId)
                forEveryone ->
                    messageRepository.deleteOwnMessage(targetMsgId)
                isPrivate && privateChatRepository != null ->
                    privateChatRepository.deletePrivateMessageForMe(targetMsgId)
                else ->
                    messageRepository.deleteMessageForMe(targetMsgId)
            }
            isDeleting = false
            result.onSuccess {
                Toast.makeText(
                    context,
                    context.getString(
                        if (forEveryone) R.string.msg_deleted_for_everyone_notice
                        else R.string.msg_deleted_for_me_notice
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                onBack()
            }.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                Toast.makeText(context, appErr.toLocalizedMessage(context), Toast.LENGTH_LONG).show()
            }
        }
    }

    when (deleteStep) {
        ViewerDeleteStep.CHOOSE_SCOPE -> {
            AlertDialog(
                onDismissRequest = { if (!isDeleting) deleteStep = ViewerDeleteStep.NONE },
                title = { Text(stringResource(R.string.delete_msg_confirm_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { deleteStep = ViewerDeleteStep.CONFIRM_FOR_ME },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("viewer_delete_for_me")
                        ) {
                            Text(stringResource(R.string.action_delete_for_me))
                        }
                        if (isMine && messageId?.startsWith("pending_") != true) {
                            TextButton(
                                onClick = { deleteStep = ViewerDeleteStep.CONFIRM_FOR_EVERYONE },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.testTag("viewer_delete_for_everyone")
                            ) {
                                Text(stringResource(R.string.action_delete_message))
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { deleteStep = ViewerDeleteStep.NONE }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
        ViewerDeleteStep.CONFIRM_FOR_ME,
        ViewerDeleteStep.CONFIRM_FOR_EVERYONE -> {
            val isEveryone = deleteStep == ViewerDeleteStep.CONFIRM_FOR_EVERYONE
            AlertDialog(
                onDismissRequest = { if (!isDeleting) deleteStep = ViewerDeleteStep.NONE },
                title = { Text(stringResource(R.string.delete_msg_confirm_title)) },
                text = {
                    Text(
                        if (isEveryone) {
                            stringResource(R.string.delete_for_everyone_confirm_body)
                        } else {
                            stringResource(R.string.delete_for_me_confirm_body)
                        }
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = !isDeleting,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            deleteStep = ViewerDeleteStep.NONE
                            executeDelete(forEveryone = isEveryone)
                        },
                        modifier = Modifier.testTag("viewer_confirm_delete_button")
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isDeleting,
                        onClick = { deleteStep = ViewerDeleteStep.NONE }
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
        ViewerDeleteStep.NONE -> Unit
    }

    LaunchedEffect(mediaId, retryTrigger) {
        if (!isVideo) return@LaunchedEffect
        isResolvingVideo = true
        errorMessage = null

        val targetCacheFile = OfflineMediaCache.videoFile(context, mediaId)
        val cachedVideoFile = withContext(Dispatchers.IO) {
            OfflineMediaCache.findVideoFile(context, mediaId)?.takeIf { it.length() > 256L }
        }
        if (cachedVideoFile != null && retryTrigger == 0) {
            videoPlaybackUri = Uri.fromFile(cachedVideoFile)
            isResolvingVideo = false
            return@LaunchedEffect
        }

        if (retryTrigger == 0) {
            val signed = messageRepository.getSignedMediaUrl(mediaId).getOrNull()
            if (!signed.isNullOrBlank()) {
                videoPlaybackUri = Uri.parse(signed)
                isResolvingVideo = false
                // Cache the video in the background using a unique temp file so future offline opens play immediately
                launch(Dispatchers.IO) {
                    if (!targetCacheFile.exists() || targetCacheFile.length() <= 256L) {
                        val saved = streamDownloadToFile(signed, targetCacheFile, expectVideo = true) ||
                            streamDownloadToFile(networkModule.mediaContentUrl(mediaId), targetCacheFile, expectVideo = true)
                        if (saved) {
                            runCatching {
                                MediaUploadHelper.getOrExtractVideoThumbnailForMessage(
                                    context = context,
                                    mediaId = mediaId,
                                    localUri = Uri.fromFile(targetCacheFile).toString(),
                                    okHttpClient = null,
                                    authenticatedMediaUrl = null
                                )
                            }
                        }
                    }
                }
                return@LaunchedEffect
            }
        } else {
            // Retry path: purge any potentially corrupt/partial local copy before re-downloading
            withContext(Dispatchers.IO) {
                if (targetCacheFile.exists()) targetCacheFile.delete()
            }
        }

        // Reliable fallback: prefer authenticated direct API stream first (carries JWT & Private unlock token),
        // then fall back to a freshly issued signed storage URL.
        val downloadedUri = withContext(Dispatchers.IO) {
            val directUrl = networkModule.mediaContentUrl(mediaId)
            if (streamDownloadToFile(directUrl, targetCacheFile, expectVideo = true)) {
                return@withContext Uri.fromFile(targetCacheFile)
            }
            val freshSigned = messageRepository.getSignedMediaUrl(mediaId).getOrNull()
            if (!freshSigned.isNullOrBlank() && streamDownloadToFile(freshSigned, targetCacheFile, expectVideo = true)) {
                return@withContext Uri.fromFile(targetCacheFile)
            }
            null
        }

        isResolvingVideo = false
        if (downloadedUri != null) {
            videoPlaybackUri = downloadedUri
        } else {
            errorMessage = context.getString(R.string.video_playback_error)
        }
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.7f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = {
                    Text(
                        text = filename,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("media_viewer_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (!messageId.isNullOrBlank()) {
                        IconButton(
                            enabled = !isDeleting,
                            onClick = {
                                deleteStep = if (isMine && !messageId.startsWith("pending_")) {
                                    ViewerDeleteStep.CHOOSE_SCOPE
                                } else {
                                    ViewerDeleteStep.CONFIRM_FOR_ME
                                }
                            },
                            modifier = Modifier.testTag("media_viewer_delete_button")
                        ) {
                            if (isDeleting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete)
                                )
                            }
                        }
                    }
                    IconButton(
                        enabled = !isSavingMedia && !isDeleting,
                        onClick = {
                            if (MediaUploadHelper.hasGalleryWritePermission(context)) {
                                startSaveToGallery()
                            } else {
                                galleryPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            }
                        },
                        modifier = Modifier.testTag("media_viewer_save_button")
                    ) {
                        if (isSavingMedia) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = stringResource(
                                    if (isVideo) R.string.action_save_video
                                    else R.string.action_save_image
                                )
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
                .background(Color.Black)
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            if (isVideo) {
                when {
                    errorMessage != null -> {
                        MediaErrorRetryView(
                            message = errorMessage!!,
                            onRetry = { retryTrigger++ }
                        )
                    }
                    isResolvingVideo || videoPlaybackUri == null -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                    else -> {
                        ExoVideoPlayer(
                            uri = videoPlaybackUri!!,
                            onFallbackRequired = {
                                // Automatically recover from either a failed signed stream or a corrupted local cache file once
                                if (retryTrigger < 2) {
                                    if (videoPlaybackUri?.scheme == "file") {
                                        runCatching {
                                            videoPlaybackUri?.path?.let { File(it).delete() }
                                        }
                                    }
                                    retryTrigger++
                                } else {
                                    errorMessage = context.getString(R.string.video_playback_error)
                                }
                            }
                        )
                    }
                }
            } else {
                ZoomablePrivateImage(
                    mediaId = mediaId,
                    mediaUrl = networkModule.mediaContentUrl(mediaId),
                    networkModule = networkModule,
                    contentDescription = filename
                )
            }
        }
    }
}

@Composable
private fun MediaErrorRetryView(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.testTag("media_viewer_retry_button")
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text(stringResource(R.string.media_retry))
        }
    }
}

@Composable
private fun ZoomablePrivateImage(
    mediaId: String,
    mediaUrl: String,
    networkModule: NetworkModule,
    contentDescription: String
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var retryCount by remember(mediaUrl) { mutableIntStateOf(0) }
    val localImageFile = remember(mediaId) {
        OfflineMediaCache.findImageFile(context, mediaId)
    }
    val stableKey = "media_$mediaId"

    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context)
            .data(localImageFile ?: mediaUrl)
            .apply {
                if (localImageFile == null) {
                    diskCacheKey(stableKey)
                    memoryCacheKey(stableKey)
                }
                if (retryCount > 0) {
                    setParameter("retry", retryCount, memoryCacheKey = null)
                    diskCachePolicy(coil.request.CachePolicy.WRITE_ONLY)
                } else {
                    diskCachePolicy(coil.request.CachePolicy.ENABLED)
                }
            }
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .crossfade(true)
            .build(),
        imageLoader = networkModule.imageLoader,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        loading = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        },
        error = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(42.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.media_load_error),
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = { retryCount++ },
                    modifier = Modifier.testTag("media_image_retry_button")
                ) {
                    Text(stringResource(R.string.media_retry), color = Color.White)
                }
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = nextScale
                    offset = if (nextScale > 1f) offset + pan else Offset.Zero
                }
            }
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y
            )
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoVideoPlayer(
    uri: Uri,
    onFallbackRequired: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    var isBuffering by remember(uri) { mutableStateOf(true) }
    var isActivelyPlaying by remember(uri) { mutableStateOf(true) }

    val player = remember(uri) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(isActivelyPlaying, activity) {
        val window = activity?.window
        if (isActivelyPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(player, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                isActivelyPlaying = player.isPlaying ||
                    (playbackState == Player.STATE_BUFFERING && player.playWhenReady)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isActivelyPlaying = isPlaying ||
                    (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady)
            }

            override fun onRenderedFirstFrame() {
                isBuffering = false
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isActivelyPlaying = false
                onFallbackRequired()
            }
        }
        player.addListener(listener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
                isActivelyPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(listener)
            player.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_exo_player_texture, null, false) as PlayerView).apply {
                    this.player = player
                    this.keepScreenOn = isActivelyPlaying
                }
            },
            update = { view ->
                view.player = player
                view.keepScreenOn = isActivelyPlaying
            },
            modifier = Modifier.fillMaxSize()
        )
        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
