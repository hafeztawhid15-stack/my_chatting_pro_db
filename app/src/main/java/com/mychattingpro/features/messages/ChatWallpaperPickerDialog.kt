package com.mychattingpro.features.messages

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.mychattingpro.core.network.NetworkModule
import kotlinx.coroutines.launch
import java.io.File

private const val CATEGORY_ALL = "__all__"
private const val CATEGORY_BUILTIN = "__builtin__"
private const val CATEGORY_SAVED = "__saved__"

/**
 * Clean, chat-only wallpaper picker with Search icon, safe categories, offline-saved
 * photo wallpapers, 25 built-in Canvas styles, and Dim + Soft Blur controls.
 */
@Composable
fun ChatWallpaperPickerDialog(
    selectedWallpaperId: String,
    currentDim: Float,
    currentBlurDp: Float,
    isOnline: Boolean,
    isSaving: Boolean,
    savedOfflineWallpapers: List<NexWallWallpaperItem>,
    networkModule: NetworkModule,
    onFetchCategories: suspend () -> Result<NexWallCategoriesResponse>,
    onFetchWallpapers: suspend (categoryId: String, search: String, page: Int) -> Result<NexWallWallpapersResponse>,
    onDimChange: (Float) -> Unit,
    onBlurChange: (Float) -> Unit,
    onPickFromLocalStorage: () -> Unit,
    onApplySystemWallpaper: (WallpaperPreviewSelection, SystemWallpaperTarget, () -> Unit) -> Unit,
    onDownloadWallpaper: (WallpaperPreviewSelection, WallpaperExportTarget, () -> Unit) -> Unit,
    onSelectWallpaper: (wallpaperId: String, imageUrl: String, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var showSearch by remember { mutableStateOf(false) }
    var searchDraft by remember { mutableStateOf("") }
    var committedSearch by remember { mutableStateOf("") }

    var selectedCategoryKey by remember {
        mutableStateOf(if (isOnline) CATEGORY_ALL else CATEGORY_BUILTIN)
    }
    var remoteCategories by remember { mutableStateOf<List<NexWallCategory>>(emptyList()) }
    var apiConfigured by remember { mutableStateOf(true) }
    var rateLimited by remember { mutableStateOf(false) }
    var blockedSearch by remember { mutableStateOf(false) }
    var isLoadingCategories by remember { mutableStateOf(isOnline) }

    var remoteItems by remember { mutableStateOf<List<NexWallWallpaperItem>>(emptyList()) }
    var currentPage by remember { mutableIntStateOf(1) }
    var lastPage by remember { mutableIntStateOf(1) }
    var isLoadingItems by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var previewSelection by remember { mutableStateOf<WallpaperPreviewSelection?>(null) }

    val categoryNameById = remember(remoteCategories) {
        remoteCategories.associate { it.id to it.name }
    }

    fun loadFeed(catKey: String, query: String, page: Int, append: Boolean) {
        if (catKey == CATEGORY_BUILTIN || catKey == CATEGORY_SAVED || !isOnline) return
        if (query.isNotBlank() && ChatWallpaperSafetyFilter.isBlockedText(query)) {
            blockedSearch = true
            remoteItems = emptyList()
            currentPage = 1
            lastPage = 1
            return
        }
        scope.launch {
            if (append) isLoadingMore = true else isLoadingItems = true
            blockedSearch = false
            val apiCatId = if (catKey == CATEGORY_ALL) "" else catKey
            onFetchWallpapers(apiCatId, query, page).onSuccess { resp ->
                apiConfigured = resp.configured
                rateLimited = resp.rateLimited
                blockedSearch = resp.blocked
                currentPage = resp.currentPage
                lastPage = resp.lastPage
                val safeItems = resp.items.filter { item ->
                    val catName = categoryNameById[item.categoryId].orEmpty()
                    val urlPath = runCatching { android.net.Uri.parse(item.imageUrl).path.orEmpty() }.getOrDefault("")
                    val matchesCategory = apiCatId.isEmpty() || item.categoryId == apiCatId
                    matchesCategory &&
                        !ChatWallpaperSafetyFilter.isBlockedText(item.title) &&
                        !ChatWallpaperSafetyFilter.isBlockedText(catName) &&
                        !ChatWallpaperSafetyFilter.isBlockedText(urlPath)
                }
                remoteItems = if (append) {
                    (remoteItems + safeItems).distinctBy { it.id }
                } else {
                    safeItems
                }
            }.onFailure {
                if (!append) remoteItems = emptyList()
            }
            isLoadingItems = false
            isLoadingMore = false
        }
    }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            isLoadingCategories = false
            if (selectedCategoryKey != CATEGORY_SAVED) {
                selectedCategoryKey = CATEGORY_BUILTIN
            }
            return@LaunchedEffect
        }
        isLoadingCategories = true
        onFetchCategories().onSuccess { resp ->
            apiConfigured = resp.configured
            rateLimited = resp.rateLimited
            val safeCats = resp.categories.filter { cat ->
                !ChatWallpaperSafetyFilter.isBlockedText(cat.name) &&
                    !ChatWallpaperSafetyFilter.isBlockedText(cat.slug)
            }
            remoteCategories = safeCats
            if (resp.configured && !resp.rateLimited && safeCats.isNotEmpty()) {
                if (selectedCategoryKey == CATEGORY_ALL) {
                    loadFeed(CATEGORY_ALL, committedSearch, 1, append = false)
                }
            } else if (!resp.configured) {
                selectedCategoryKey = CATEGORY_BUILTIN
            }
        }.onFailure {
            apiConfigured = false
            selectedCategoryKey = CATEGORY_BUILTIN
        }
        isLoadingCategories = false
    }

    val filteredBuiltIn = remember(searchDraft) {
        val q = searchDraft.trim()
        if (q.isEmpty()) {
            ChatWallpaperCatalog.ALL
        } else {
            ChatWallpaperCatalog.ALL.filter { wp ->
                context.getString(wp.nameRes).contains(q, ignoreCase = true) ||
                    wp.id.contains(q, ignoreCase = true)
            }
        }
    }

    val filteredSaved = remember(savedOfflineWallpapers, searchDraft) {
        val q = searchDraft.trim()
        if (q.isEmpty()) {
            savedOfflineWallpapers
        } else {
            savedOfflineWallpapers.filter { it.title.contains(q, ignoreCase = true) }
        }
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
                .heightIn(min = 470.dp, max = 730.dp)
                .testTag("chat_wallpaper_picker_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header with Search Icon + Close Icon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)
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
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.wallpaper_shared_notice),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch && searchDraft.isNotEmpty()) {
                                searchDraft = ""
                                committedSearch = ""
                                if (isOnline && selectedCategoryKey != CATEGORY_BUILTIN && selectedCategoryKey != CATEGORY_SAVED && apiConfigured) {
                                    loadFeed(selectedCategoryKey, "", 1, append = false)
                                }
                            }
                        },
                        modifier = Modifier.testTag("wallpaper_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.wallpaper_search_hint)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("wallpaper_picker_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close)
                        )
                    }
                }

                // Inline Search Bar (revealed via Search Icon)
                AnimatedVisibility(visible = showSearch) {
                    OutlinedTextField(
                        value = searchDraft,
                        onValueChange = { searchDraft = it },
                        placeholder = { Text(stringResource(R.string.wallpaper_search_hint)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchDraft.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        searchDraft = ""
                                        committedSearch = ""
                                        blockedSearch = false
                                        if (isOnline && selectedCategoryKey != CATEGORY_BUILTIN && selectedCategoryKey != CATEGORY_SAVED && apiConfigured) {
                                            loadFeed(selectedCategoryKey, "", 1, append = false)
                                        }
                                    },
                                    modifier = Modifier.testTag("wallpaper_search_clear")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                val q = searchDraft.trim()
                                committedSearch = q
                                if (q.isNotBlank() && ChatWallpaperSafetyFilter.isBlockedText(q)) {
                                    blockedSearch = true
                                    remoteItems = emptyList()
                                    return@KeyboardActions
                                }
                                blockedSearch = false
                                if (isOnline && selectedCategoryKey != CATEGORY_BUILTIN && selectedCategoryKey != CATEGORY_SAVED && apiConfigured) {
                                    loadFeed(selectedCategoryKey, q, 1, append = false)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("wallpaper_search_input")
                    )
                }

                // Category Chips Row
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isOnline && apiConfigured && remoteCategories.isNotEmpty()) {
                        item(key = CATEGORY_ALL) {
                            FilterChip(
                                selected = selectedCategoryKey == CATEGORY_ALL,
                                onClick = {
                                    selectedCategoryKey = CATEGORY_ALL
                                    loadFeed(CATEGORY_ALL, committedSearch, 1, append = false)
                                },
                                label = { Text(stringResource(R.string.wallpaper_cat_all)) },
                                modifier = Modifier.testTag("wallpaper_cat_all")
                            )
                        }
                    }
                    item(key = CATEGORY_BUILTIN) {
                        FilterChip(
                            selected = selectedCategoryKey == CATEGORY_BUILTIN,
                            onClick = {
                                selectedCategoryKey = CATEGORY_BUILTIN
                                blockedSearch = false
                            },
                            label = { Text(stringResource(R.string.wallpaper_cat_builtin)) },
                            modifier = Modifier.testTag("wallpaper_cat_builtin")
                        )
                    }
                    if (savedOfflineWallpapers.isNotEmpty()) {
                        item(key = CATEGORY_SAVED) {
                            FilterChip(
                                selected = selectedCategoryKey == CATEGORY_SAVED,
                                onClick = {
                                    selectedCategoryKey = CATEGORY_SAVED
                                    blockedSearch = false
                                },
                                label = { Text(stringResource(R.string.wallpaper_cat_saved)) },
                                modifier = Modifier.testTag("wallpaper_cat_saved")
                            )
                        }
                    }
                    if (isOnline) {
                        items(remoteCategories, key = { it.id }) { cat ->
                            FilterChip(
                                selected = selectedCategoryKey == cat.id,
                                onClick = {
                                    selectedCategoryKey = cat.id
                                    loadFeed(cat.id, committedSearch, 1, append = false)
                                },
                                label = {
                                    val labelText = if (cat.wallpaperCount > 0) {
                                        "${cat.name} (${cat.wallpaperCount})"
                                    } else {
                                        cat.name
                                    }
                                    Text(
                                        text = labelText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("wallpaper_cat_${cat.id}")
                            )
                        }
                    }
                }

                // Optional calm notice banner
                val noticeText = when {
                    !isOnline -> stringResource(R.string.wallpaper_offline_hint)
                    blockedSearch -> stringResource(R.string.wallpaper_search_blocked_notice)
                    rateLimited -> stringResource(R.string.wallpaper_rate_limit_notice)
                    !isLoadingCategories && !apiConfigured -> stringResource(R.string.wallpaper_api_pending_notice)
                    else -> null
                }
                if (noticeText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = noticeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Wallpaper Grid
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val isRemoteMode = isOnline && apiConfigured &&
                        selectedCategoryKey != CATEGORY_BUILTIN && selectedCategoryKey != CATEGORY_SAVED

                    if (isLoadingCategories || (isRemoteMode && isLoadingItems && remoteItems.isEmpty())) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Pick from local phone storage / gallery (zero-permission Android Photo Picker)
                            if (selectedCategoryKey == CATEGORY_BUILTIN || selectedCategoryKey == CATEGORY_ALL || selectedCategoryKey == CATEGORY_SAVED || !isRemoteMode) {
                                item(key = "__pick_local__") {
                                    WallpaperGridTile(
                                        isSelected = false,
                                        enabled = !isSaving,
                                        onClick = onPickFromLocalStorage,
                                        testTag = "wallpaper_tile_pick_local",
                                        caption = stringResource(R.string.wallpaper_from_phone)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                                contentDescription = stringResource(R.string.wallpaper_from_phone),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Default theme reset tile
                            if (selectedCategoryKey == CATEGORY_BUILTIN || selectedCategoryKey == CATEGORY_ALL || !isRemoteMode) {
                                item(key = ChatWallpaperCatalog.DEFAULT_ID) {
                                    val isSelected = selectedWallpaperId == ChatWallpaperCatalog.DEFAULT_ID
                                    WallpaperGridTile(
                                        isSelected = isSelected,
                                        enabled = !isSaving,
                                        onClick = { onSelectWallpaper(ChatWallpaperCatalog.DEFAULT_ID, "", "") },
                                        testTag = "wallpaper_tile_default",
                                        caption = stringResource(R.string.wallpaper_default)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Security,
                                                contentDescription = stringResource(R.string.wallpaper_default),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            when {
                                selectedCategoryKey == CATEGORY_SAVED -> {
                                    if (filteredSaved.isEmpty()) {
                                        item(span = { GridItemSpan(3) }, key = "saved_empty") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 36.dp, horizontal = 16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.wallpaper_empty_notice),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    } else {
                                        items(filteredSaved, key = { it.id }) { wp ->
                                            val isSelected = selectedWallpaperId == wp.id
                                            val localModel: Any = File(wp.thumbnailUrl).takeIf { it.exists() }
                                                ?: wp.imageUrl
                                            WallpaperGridTile(
                                                isSelected = isSelected,
                                                enabled = !isSaving,
                                                onClick = {
                                                    val localPath = File(wp.thumbnailUrl).takeIf { it.exists() }?.absolutePath
                                                    previewSelection = WallpaperPreviewSelection(
                                                        wallpaperId = wp.id,
                                                        imageUrl = wp.imageUrl,
                                                        title = wp.title,
                                                        categoryLabel = context.getString(R.string.wallpaper_cat_saved),
                                                        resolution = wp.resolution,
                                                        localFilePath = localPath
                                                    )
                                                },
                                                testTag = "wallpaper_tile_${wp.id}",
                                                caption = null
                                            ) {
                                                AsyncImage(
                                                    model = ImageRequest.Builder(context)
                                                        .data(localModel)
                                                        .crossfade(true)
                                                        .build(),
                                                    imageLoader = networkModule.imageLoader,
                                                    contentDescription = wp.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                }

                                isRemoteMode -> {
                                    if (remoteItems.isEmpty()) {
                                        item(span = { GridItemSpan(3) }, key = "remote_empty") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 36.dp, horizontal = 16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.wallpaper_empty_notice),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    } else {
                                        items(remoteItems, key = { it.id }) { wp ->
                                            val isSelected = selectedWallpaperId == wp.id
                                            val localFile = remember(wp.id) {
                                                ChatWallpaperOfflineStore.findLocalFile(context, wp.id)
                                            }
                                            WallpaperGridTile(
                                                isSelected = isSelected,
                                                enabled = !isSaving,
                                                onClick = {
                                                    previewSelection = WallpaperPreviewSelection(
                                                        wallpaperId = wp.id,
                                                        imageUrl = wp.imageUrl,
                                                        title = wp.title,
                                                        categoryLabel = categoryNameById[wp.categoryId].orEmpty(),
                                                        resolution = wp.resolution,
                                                        localFilePath = localFile?.absolutePath
                                                    )
                                                },
                                                testTag = "wallpaper_tile_${wp.id}",
                                                caption = null
                                            ) {
                                                AsyncImage(
                                                    model = ImageRequest.Builder(context)
                                                        .data(localFile ?: wp.thumbnailUrl)
                                                        .crossfade(true)
                                                        .build(),
                                                    imageLoader = networkModule.imageLoader,
                                                    contentDescription = wp.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }

                                    if (currentPage < lastPage && !rateLimited) {
                                        item(span = { GridItemSpan(3) }, key = "load_more_btn") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                OutlinedButton(
                                                    enabled = !isLoadingMore,
                                                    onClick = {
                                                        loadFeed(
                                                            selectedCategoryKey,
                                                            committedSearch,
                                                            currentPage + 1,
                                                            append = true
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("wallpaper_load_more")
                                                ) {
                                                    if (isLoadingMore) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(18.dp),
                                                            strokeWidth = 2.dp
                                                        )
                                                    } else {
                                                        Text(stringResource(R.string.wallpaper_load_more))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                else -> {
                                    // 25 built-in Canvas wallpapers (always work offline!)
                                    items(filteredBuiltIn, key = { it.id }) { wp ->
                                        val isSelected = selectedWallpaperId == wp.id
                                        val wpTitle = stringResource(wp.nameRes)
                                        val builtInCatLabel = stringResource(R.string.wallpaper_cat_builtin)
                                        WallpaperGridTile(
                                            isSelected = isSelected,
                                            enabled = !isSaving,
                                            onClick = {
                                                previewSelection = WallpaperPreviewSelection(
                                                    wallpaperId = wp.id,
                                                    imageUrl = "",
                                                    title = wpTitle,
                                                    categoryLabel = builtInCatLabel,
                                                    builtInOption = wp
                                                )
                                            },
                                            testTag = "wallpaper_tile_${wp.id}",
                                            caption = wpTitle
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

                // Bottom local Blur + Dim sliders so wallpaper stays softly blurred & readable behind chat bubbles
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BlurOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.wallpaper_blur_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(82.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Slider(
                                value = currentBlurDp.coerceIn(0f, 18f),
                                onValueChange = onBlurChange,
                                valueRange = 0f..18f,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .testTag("wallpaper_blur_slider")
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Brightness6,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.wallpaper_dim_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.width(82.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Slider(
                                value = currentDim.coerceIn(0f, 0.55f),
                                onValueChange = onDimChange,
                                valueRange = 0f..0.55f,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .testTag("wallpaper_dim_slider")
                            )
                        }
                    }
                }
            }
        }
    }

    previewSelection?.let { selected ->
        WallpaperPreviewActionDialog(
            selection = selected,
            isBusy = isSaving,
            networkModule = networkModule,
            onConfirmChatScreen = {
                previewSelection = null
                onSelectWallpaper(selected.wallpaperId, selected.imageUrl, selected.title)
            },
            onConfirmSystemWallpaper = { target ->
                onApplySystemWallpaper(selected, target) {
                    previewSelection = null
                }
            },
            onConfirmDownload = { target ->
                onDownloadWallpaper(selected, target) {
                    previewSelection = null
                }
            },
            onDismiss = { previewSelection = null }
        )
    }
}

@Composable
private fun WallpaperGridTile(
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    caption: String?,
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
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                preview()
                if (isSelected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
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
        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
