package com.mychattingpro.features.messages

import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.mychattingpro.core.common.findActivity
import com.mychattingpro.core.network.NetworkModule
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File


private enum class WallpaperWorldTab {
    HOME,
    CATEGORIES,
    DOWNLOADS
}

/**
 * Full-screen Wallpaper World accessed exclusively from a chat's 3-dot menu.
 * Features a top search bar and 3 bottom tabs:
 * Home (infinite-scroll wallpaper feed), Categories (accurate counts per category),
 * and Downloads (permanently saved local wallpapers).
 */
@Composable
fun ChatWallpaperPickerDialog(
    selectedWallpaperId: String,
    isOnline: Boolean,
    isSaving: Boolean,
    savedOfflineWallpapers: List<NexWallWallpaperItem>,
    networkModule: NetworkModule,
    onFetchCategories: suspend () -> Result<NexWallCategoriesResponse>,
    onFetchWallpapers: suspend (categoryId: String, search: String, page: Int) -> Result<NexWallWallpapersResponse>,
    onPickFromLocalStorage: () -> Unit,
    onApplySystemWallpaper: (WallpaperPreviewSelection, SystemWallpaperTarget, () -> Unit) -> Unit,
    onSaveToGallery: (WallpaperPreviewSelection, () -> Unit) -> Unit,
    onSaveToAppStorage: (WallpaperPreviewSelection, () -> Unit) -> Unit,
    onShareWallpaper: (WallpaperPreviewSelection, () -> Unit) -> Unit,
    onRefreshSavedList: () -> List<NexWallWallpaperItem>,
    onSelectWallpaper: (wallpaperId: String, imageUrl: String, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var currentTab by remember { mutableStateOf(WallpaperWorldTab.HOME) }
    var activeCategory by remember { mutableStateOf<NexWallCategory?>(null) }

    var searchDraft by remember { mutableStateOf("") }
    var committedSearch by remember { mutableStateOf("") }

    val cachedCatsInit = remember(context) {
        NexWallWallpaperClient.peekCachedCategories(context)
    }
    val cachedHomeInit = remember(context) {
        NexWallWallpaperClient.peekCachedFeed(context)
    }
    val initialSafeCats = remember(cachedCatsInit) {
        cachedCatsInit?.categories.orEmpty().filter { cat ->
            !ChatWallpaperSafetyFilter.isBlockedText(cat.name) &&
                !ChatWallpaperSafetyFilter.isBlockedText(cat.slug)
        }.distinctBy { it.id }
    }
    val initialSafeHome = remember(cachedHomeInit, initialSafeCats) {
        val catNames = initialSafeCats.associate { it.id to it.name }
        cachedHomeInit?.items.orEmpty().filter { item ->
            val catName = catNames[item.categoryId].orEmpty()
            val urlPath = runCatching { Uri.parse(item.imageUrl).path.orEmpty() }.getOrDefault("")
            !ChatWallpaperSafetyFilter.isBlockedText(item.title) &&
                !ChatWallpaperSafetyFilter.isBlockedText(catName) &&
                !ChatWallpaperSafetyFilter.isBlockedText(urlPath)
        }.distinctBy { it.id }
    }

    var remoteCategories by remember { mutableStateOf(initialSafeCats) }
    var apiConfigured by remember { mutableStateOf(cachedCatsInit?.configured ?: cachedHomeInit?.configured ?: true) }
    var rateLimited by remember { mutableStateOf(false) }
    var blockedSearch by remember { mutableStateOf(false) }
    var isLoadingCategories by remember { mutableStateOf(isOnline && initialSafeCats.isEmpty()) }

    // Separate paginated feeds for Home vs selected Category
    var homeItems by remember { mutableStateOf(initialSafeHome) }
    var homePage by remember { mutableIntStateOf(cachedHomeInit?.currentPage ?: 1) }
    var homeLastPage by remember { mutableIntStateOf(cachedHomeInit?.lastPage ?: 1) }
    var homeReachedEnd by remember { mutableStateOf(false) }
    var homePaginationError by remember { mutableStateOf(false) }
    var isLoadingHome by remember { mutableStateOf(false) }
    var isLoadingMoreHome by remember { mutableStateOf(false) }
    var homeLoadFailed by remember { mutableStateOf(false) }
    var homeLoadJob by remember { mutableStateOf<Job?>(null) }
    var homeRequestSeq by remember { mutableIntStateOf(0) }
    var homeActiveCatFallbackId by remember { mutableStateOf("") }

    var catItems by remember { mutableStateOf<List<NexWallWallpaperItem>>(emptyList()) }
    var catPage by remember { mutableIntStateOf(1) }
    var catLastPage by remember { mutableIntStateOf(1) }
    var catReachedEnd by remember { mutableStateOf(false) }
    var catPaginationError by remember { mutableStateOf(false) }
    var isLoadingCat by remember { mutableStateOf(false) }
    var isLoadingMoreCat by remember { mutableStateOf(false) }
    var catLoadFailed by remember { mutableStateOf(false) }
    var catLoadJob by remember { mutableStateOf<Job?>(null) }
    var catRequestSeq by remember { mutableIntStateOf(0) }

    var localDownloads by remember(savedOfflineWallpapers) { mutableStateOf(savedOfflineWallpapers) }
    val savedLocalFileMap = remember(localDownloads) {
        buildMap<String, File> {
            localDownloads.forEach { item ->
                val f = File(item.thumbnailUrl)
                if (f.exists() && f.length() > 1024L) {
                    put(item.id, f)
                }
            }
        }
    }
    var previewSelection by remember { mutableStateOf<WallpaperPreviewSelection?>(null) }

    val homeGridState = rememberLazyGridState()
    val catGridState = rememberLazyGridState()

    val categoryNameById = remember(remoteCategories) {
        remoteCategories.associate { it.id to it.name }
    }

    fun filterSafeItems(items: List<NexWallWallpaperItem>, requiredCatId: String): List<NexWallWallpaperItem> {
        return items.filter { item ->
            val catName = categoryNameById[item.categoryId].orEmpty()
            val urlPath = runCatching { Uri.parse(item.imageUrl).path.orEmpty() }.getOrDefault("")
            val matchesCat = requiredCatId.isEmpty() || item.categoryId == requiredCatId
            matchesCat &&
                !ChatWallpaperSafetyFilter.isBlockedText(item.title) &&
                !ChatWallpaperSafetyFilter.isBlockedText(catName) &&
                !ChatWallpaperSafetyFilter.isBlockedText(urlPath)
        }
    }

    fun findMatchingCategory(rawQuery: String): NexWallCategory? {
        val q = rawQuery.lowercase().trim().replace(Regex("[-_]+"), " ")
        if (q.length < 2) return null
        fun stem(w: String): String = if (w.length > 3 && w.endsWith("s")) w.dropLast(1) else w
        val qStem = stem(q)
        val words = q.split(Regex("\\s+")).filter { it.length >= 2 }
        remoteCategories.firstOrNull { cat ->
            val n = cat.name.lowercase().trim()
            val s = cat.slug.lowercase().trim().replace(Regex("[-_]+"), " ")
            (n.isNotEmpty() && (n == q || stem(n) == qStem)) ||
                (s.isNotEmpty() && (s == q || stem(s) == qStem))
        }?.let { return it }
        remoteCategories.firstOrNull { cat ->
            val n = cat.name.lowercase().trim()
            val s = cat.slug.lowercase().trim().replace(Regex("[-_]+"), " ")
            (n.isNotEmpty() && (n.contains(q) || q.contains(n))) ||
                (s.isNotEmpty() && (s.contains(q) || q.contains(s)))
        }?.let { return it }
        for (word in words) {
            val wStem = stem(word)
            remoteCategories.firstOrNull { cat ->
                val nw = cat.name.lowercase().split(Regex("[\\s\\-_]+")).filter { it.isNotEmpty() }
                val sw = cat.slug.lowercase().split(Regex("[\\s\\-_]+")).filter { it.isNotEmpty() }
                nw.any { it == word || stem(it) == wStem } || sw.any { it == word || stem(it) == wStem }
            }?.let { return it }
        }
        return null
    }

    fun loadHomeFeed(rawQuery: String, page: Int, append: Boolean, categoryOverrideId: String? = null) {
        if (!isOnline) return
        val trimmed = rawQuery.trim()
        if (trimmed.isNotBlank() && ChatWallpaperSafetyFilter.isBlockedText(trimmed)) {
            homeLoadJob?.cancel()
            homeRequestSeq += 1
            blockedSearch = true
            homeLoadFailed = false
            homePaginationError = false
            homeReachedEnd = true
            homeActiveCatFallbackId = ""
            isLoadingHome = false
            isLoadingMoreHome = false
            homeItems = emptyList()
            homePage = 1
            homeLastPage = 1
            return
        }
        val apiQuery = ChatWallpaperSafetyFilter.normalizeSearchQuery(trimmed)
        val effectiveCatId = categoryOverrideId ?: if (append) homeActiveCatFallbackId else ""
        val effectiveSearch = if (effectiveCatId.isNotEmpty()) "" else apiQuery

        if (!append) {
            homeLoadJob?.cancel()
            homeActiveCatFallbackId = effectiveCatId
            homeReachedEnd = false
            homePaginationError = false
            homeLoadFailed = false
            isLoadingMoreHome = false
        } else {
            if (isLoadingMoreHome || isLoadingHome || homeReachedEnd) return
            homePaginationError = false
        }

        val mySeq = ++homeRequestSeq
        homeLoadJob = scope.launch {
            if (append) {
                isLoadingMoreHome = true
            } else {
                isLoadingHome = true
                blockedSearch = false
                runCatching { homeGridState.scrollToItem(0) }
            }

            onFetchWallpapers(effectiveCatId, effectiveSearch, page).onSuccess { resp ->
                if (mySeq != homeRequestSeq) return@onSuccess
                apiConfigured = resp.configured
                rateLimited = resp.rateLimited
                blockedSearch = resp.blocked

                var safe = filterSafeItems(resp.items, effectiveCatId)
                var resolvedPage = resp.currentPage
                var resolvedLastPage = resp.lastPage
                var resolvedCatId = effectiveCatId

                // Client-side smart fallback: if NexWall tag search returns 0 items, try matching safe category
                if (!append &&
                    safe.isEmpty() &&
                    effectiveCatId.isEmpty() &&
                    effectiveSearch.length >= 2 &&
                    resp.configured &&
                    !resp.rateLimited &&
                    !resp.blocked
                ) {
                    val matchedCat = findMatchingCategory(effectiveSearch)
                    if (matchedCat != null) {
                        onFetchWallpapers(matchedCat.id, "", 1).onSuccess { catResp ->
                            if (mySeq != homeRequestSeq) return@onSuccess
                            if (catResp.configured && !catResp.rateLimited && catResp.items.isNotEmpty()) {
                                val catSafe = filterSafeItems(catResp.items, matchedCat.id)
                                if (catSafe.isNotEmpty()) {
                                    safe = catSafe
                                    resolvedPage = catResp.currentPage
                                    resolvedLastPage = catResp.lastPage
                                    resolvedCatId = matchedCat.id
                                    homeActiveCatFallbackId = matchedCat.id
                                }
                            }
                        }
                    }
                }

                if (mySeq != homeRequestSeq) return@onSuccess
                homePage = resolvedPage
                homeLastPage = resolvedLastPage
                if (append) {
                    val prevCount = homeItems.size
                    val merged = (homeItems + safe).distinctBy { it.id }
                    homeItems = merged
                    val noNewItems = merged.size == prevCount
                    if (resp.items.isEmpty() || resolvedPage >= resolvedLastPage || noNewItems) {
                        homeReachedEnd = true
                    }
                } else {
                    homeItems = safe.distinctBy { it.id }
                    homeActiveCatFallbackId = resolvedCatId
                    if (safe.isEmpty() || resolvedPage >= resolvedLastPage) {
                        homeReachedEnd = true
                    }
                }
            }.onFailure {
                if (mySeq != homeRequestSeq) return@onFailure
                if (append) {
                    homePaginationError = true
                } else {
                    homeItems = emptyList()
                    homeLoadFailed = true
                    homeReachedEnd = true
                }
            }
            if (mySeq == homeRequestSeq) {
                isLoadingHome = false
                isLoadingMoreHome = false
            }
        }
    }

    fun loadCategoryFeed(catId: String, rawQuery: String, page: Int, append: Boolean) {
        if (!isOnline) return
        val trimmed = rawQuery.trim()
        if (trimmed.isNotBlank() && ChatWallpaperSafetyFilter.isBlockedText(trimmed)) {
            catLoadJob?.cancel()
            catRequestSeq += 1
            blockedSearch = true
            catLoadFailed = false
            catPaginationError = false
            catReachedEnd = true
            isLoadingCat = false
            isLoadingMoreCat = false
            catItems = emptyList()
            catPage = 1
            catLastPage = 1
            return
        }
        val apiQuery = ChatWallpaperSafetyFilter.normalizeSearchQuery(trimmed)

        if (!append) {
            catLoadJob?.cancel()
            catReachedEnd = false
            catPaginationError = false
            catLoadFailed = false
            isLoadingMoreCat = false
        } else {
            if (isLoadingMoreCat || isLoadingCat || catReachedEnd) return
            catPaginationError = false
        }

        val mySeq = ++catRequestSeq
        catLoadJob = scope.launch {
            if (append) {
                isLoadingMoreCat = true
            } else {
                isLoadingCat = true
                blockedSearch = false
                runCatching { catGridState.scrollToItem(0) }
            }

            onFetchWallpapers(catId, apiQuery, page).onSuccess { resp ->
                if (mySeq != catRequestSeq) return@onSuccess
                apiConfigured = resp.configured
                rateLimited = resp.rateLimited
                blockedSearch = resp.blocked
                catPage = resp.currentPage
                catLastPage = resp.lastPage
                val safe = filterSafeItems(resp.items, catId)
                if (append) {
                    val prevCount = catItems.size
                    val merged = (catItems + safe).distinctBy { it.id }
                    catItems = merged
                    val noNewItems = merged.size == prevCount
                    if (resp.items.isEmpty() || resp.currentPage >= resp.lastPage || noNewItems) {
                        catReachedEnd = true
                    }
                } else {
                    catItems = safe.distinctBy { it.id }
                    if (safe.isEmpty() || resp.currentPage >= resp.lastPage) {
                        catReachedEnd = true
                    }
                }
            }.onFailure {
                if (mySeq != catRequestSeq) return@onFailure
                if (append) {
                    catPaginationError = true
                } else {
                    catItems = emptyList()
                    catLoadFailed = true
                    catReachedEnd = true
                }
            }
            if (mySeq == catRequestSeq) {
                isLoadingCat = false
                isLoadingMoreCat = false
            }
        }
    }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            isLoadingCategories = false
            return@LaunchedEffect
        }
        val hasCachedCats = remoteCategories.isNotEmpty()
        val hasCachedHome = homeItems.isNotEmpty()
        if (!hasCachedCats) isLoadingCategories = true
        if (!hasCachedHome && committedSearch.isBlank()) {
            loadHomeFeed("", 1, append = false)
        } else if (
            hasCachedHome &&
            committedSearch.isBlank() &&
            homePage <= 1 &&
            homeGridState.firstVisibleItemIndex == 0 &&
            homeLoadJob?.isActive != true
        ) {
            // Silently refresh page 1 ONLY while user is still at the very top of the default feed
            val bgSeq = ++homeRequestSeq
            scope.launch {
                onFetchWallpapers("", "", 1).onSuccess { resp ->
                    if (bgSeq != homeRequestSeq) return@onSuccess
                    if (committedSearch.isNotBlank() || homePage > 1 || homeGridState.firstVisibleItemIndex > 0) {
                        return@onSuccess
                    }
                    apiConfigured = resp.configured
                    rateLimited = resp.rateLimited
                    if (resp.configured && !resp.rateLimited && resp.items.isNotEmpty()) {
                        homePage = resp.currentPage
                        homeLastPage = resp.lastPage
                        homeReachedEnd = resp.currentPage >= resp.lastPage
                        homeItems = filterSafeItems(resp.items, "").distinctBy { it.id }
                    }
                }
            }
        }
        onFetchCategories().onSuccess { resp ->
            apiConfigured = resp.configured
            rateLimited = resp.rateLimited
            val safeCats = resp.categories.filter { cat ->
                !ChatWallpaperSafetyFilter.isBlockedText(cat.name) &&
                    !ChatWallpaperSafetyFilter.isBlockedText(cat.slug)
            }.distinctBy { it.id }
            if (safeCats.isNotEmpty() || !hasCachedCats) {
                remoteCategories = safeCats
            }
        }
        // Note: on transient failure, do NOT flip apiConfigured = false — keep Search working!
        isLoadingCategories = false
    }

    // Smooth, loop-free infinite scroll for Home tab using snapshotFlow
    LaunchedEffect(
        currentTab,
        committedSearch,
        homePage,
        homeLastPage,
        homeReachedEnd,
        homePaginationError,
        isOnline,
        apiConfigured,
        rateLimited
    ) {
        if (currentTab != WallpaperWorldTab.HOME || !isOnline || !apiConfigured || rateLimited || homeReachedEnd || homePaginationError) {
            return@LaunchedEffect
        }
        if (homePage >= homeLastPage) return@LaunchedEffect
        snapshotFlow {
            val info = homeGridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 4
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && !isLoadingHome && !isLoadingMoreHome && !homeReachedEnd && !homePaginationError && homePage < homeLastPage) {
                    loadHomeFeed(committedSearch, homePage + 1, append = true)
                }
            }
    }

    // Smooth, loop-free infinite scroll for Category detail view using snapshotFlow
    LaunchedEffect(
        currentTab,
        activeCategory,
        committedSearch,
        catPage,
        catLastPage,
        catReachedEnd,
        catPaginationError,
        isOnline,
        apiConfigured,
        rateLimited
    ) {
        val cat = activeCategory ?: return@LaunchedEffect
        if (currentTab != WallpaperWorldTab.CATEGORIES || !isOnline || !apiConfigured || rateLimited || catReachedEnd || catPaginationError) {
            return@LaunchedEffect
        }
        if (catPage >= catLastPage) return@LaunchedEffect
        snapshotFlow {
            val info = catGridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 4
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && !isLoadingCat && !isLoadingMoreCat && !catReachedEnd && !catPaginationError && catPage < catLastPage) {
                    loadCategoryFeed(cat.id, committedSearch, catPage + 1, append = true)
                }
            }
    }

    val filteredDownloads = remember(localDownloads, searchDraft) {
        val q = searchDraft.trim()
        val list = if (q.isEmpty()) localDownloads
        else localDownloads.filter { it.title.contains(q, ignoreCase = true) }
        list.distinctBy { it.id }
    }

    val filteredCategories = remember(remoteCategories, searchDraft) {
        val q = searchDraft.trim()
        val mapped = ChatWallpaperSafetyFilter.normalizeSearchQuery(q)
        val safeRemote = if (q.isEmpty()) remoteCategories else remoteCategories.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.slug.contains(q, ignoreCase = true) ||
                (mapped.isNotEmpty() && (it.name.contains(mapped, ignoreCase = true) || it.slug.contains(mapped, ignoreCase = true)))
        }
        safeRemote.distinctBy { it.id }
    }

    fun executeSearch(query: String, fromExplicitSubmit: Boolean = true) {
        if (fromExplicitSubmit) {
            keyboard?.hide()
        }
        val q = query.trim()
        committedSearch = q
        if (q.isNotBlank() && ChatWallpaperSafetyFilter.isBlockedText(q)) {
            homeLoadJob?.cancel()
            catLoadJob?.cancel()
            blockedSearch = true
            homeItems = emptyList()
            catItems = emptyList()
            homeReachedEnd = true
            catReachedEnd = true
            return
        }
        blockedSearch = false
        val cat = activeCategory
        when {
            currentTab == WallpaperWorldTab.CATEGORIES && cat != null -> {
                loadCategoryFeed(cat.id, q, 1, append = false)
            }
            currentTab == WallpaperWorldTab.CATEGORIES && fromExplicitSubmit -> {
                currentTab = WallpaperWorldTab.HOME
                if (isOnline && apiConfigured) {
                    loadHomeFeed(q, 1, append = false)
                }
            }
            currentTab == WallpaperWorldTab.HOME && isOnline && apiConfigured -> {
                loadHomeFeed(q, 1, append = false)
            }
            currentTab == WallpaperWorldTab.DOWNLOADS && fromExplicitSubmit && q.isNotBlank() && filteredDownloads.isEmpty() -> {
                // If nothing matches in local downloads and user hits Search, seamlessly search online Home feed
                currentTab = WallpaperWorldTab.HOME
                if (isOnline && apiConfigured) {
                    loadHomeFeed(q, 1, append = false)
                }
            }
        }
    }

    // Fast, responsive debounced search on Home & opened Category
    LaunchedEffect(searchDraft, currentTab, activeCategory, isOnline, apiConfigured) {
        val trimmed = searchDraft.trim()
        if (trimmed == committedSearch) return@LaunchedEffect
        if (currentTab == WallpaperWorldTab.DOWNLOADS) return@LaunchedEffect
        if (currentTab == WallpaperWorldTab.CATEGORIES && activeCategory == null) return@LaunchedEffect
        if (!isOnline || !apiConfigured) return@LaunchedEffect
        if (trimmed.isNotEmpty() && trimmed.length < 2 && trimmed.all { it.code < 128 }) return@LaunchedEffect
        delay(400L)
        if (searchDraft.trim() != committedSearch) {
            executeSearch(searchDraft, fromExplicitSubmit = false)
        }
    }

    Dialog(
        onDismissRequest = {
            if (currentTab == WallpaperWorldTab.CATEGORIES && activeCategory != null) {
                activeCategory = null
                catItems = emptyList()
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ConfigureFullScreenDialogWindow()
        val (safeTopInset, safeBottomInset) = rememberSafeSystemBarInsets()
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .testTag("chat_wallpaper_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = safeTopInset)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (currentTab == WallpaperWorldTab.CATEGORIES && activeCategory != null) {
                                activeCategory = null
                                catItems = emptyList()
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("wallpaper_picker_close")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        val headerTitle = when {
                            currentTab == WallpaperWorldTab.CATEGORIES && activeCategory != null ->
                                activeCategory!!.name
                            currentTab == WallpaperWorldTab.CATEGORIES ->
                                stringResource(R.string.wallpaper_tab_categories)
                            currentTab == WallpaperWorldTab.DOWNLOADS ->
                                stringResource(R.string.wallpaper_tab_downloads)
                            else -> stringResource(R.string.wallpaper_world_title)
                        }
                        val headerSubtitle = when {
                            currentTab == WallpaperWorldTab.CATEGORIES && activeCategory != null ->
                                stringResource(R.string.wallpaper_category_count, activeCategory!!.wallpaperCount)
                            currentTab == WallpaperWorldTab.DOWNLOADS ->
                                stringResource(R.string.wallpaper_category_count, localDownloads.size)
                            else -> stringResource(R.string.wallpaper_shared_notice)
                        }
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = headerSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onPickFromLocalStorage,
                        modifier = Modifier.testTag("wallpaper_pick_local_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = stringResource(R.string.wallpaper_from_phone),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Always-visible sleek Search Bar at the top
                OutlinedTextField(
                    value = searchDraft,
                    onValueChange = { searchDraft = it },
                    placeholder = { Text(stringResource(R.string.wallpaper_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchDraft.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { executeSearch(searchDraft, fromExplicitSubmit = true) },
                                    modifier = Modifier.testTag("wallpaper_search_submit")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.wallpaper_search_hint),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        searchDraft = ""
                                        committedSearch = ""
                                        blockedSearch = false
                                        val cat = activeCategory
                                        if (currentTab == WallpaperWorldTab.CATEGORIES && cat != null) {
                                            loadCategoryFeed(cat.id, "", 1, append = false)
                                        } else if (isOnline && apiConfigured) {
                                            loadHomeFeed("", 1, append = false)
                                        }
                                    },
                                    modifier = Modifier.testTag("wallpaper_search_clear")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { executeSearch(searchDraft, fromExplicitSubmit = true) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("wallpaper_search_input")
                )

                // Subtle Notice Banner (when offline, blocked, or API key missing)
                val noticeText = when {
                    !isOnline && currentTab != WallpaperWorldTab.DOWNLOADS -> stringResource(R.string.wallpaper_offline_hint)
                    blockedSearch && !rateLimited -> stringResource(R.string.wallpaper_search_blocked_notice)
                    isOnline && !isLoadingCategories && !apiConfigured && currentTab != WallpaperWorldTab.DOWNLOADS ->
                        stringResource(R.string.wallpaper_api_pending_notice)
                    else -> null
                }
                if (noticeText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = noticeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                // Subtle loading bar when searching or refreshing over visible wallpapers
                if ((currentTab == WallpaperWorldTab.HOME && isLoadingHome && homeItems.isNotEmpty()) ||
                    (currentTab == WallpaperWorldTab.CATEGORIES && activeCategory != null && isLoadingCat && catItems.isNotEmpty())
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .padding(horizontal = 14.dp)
                    )
                }

                // Main Content Area for Selected Tab
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (rateLimited && currentTab != WallpaperWorldTab.DOWNLOADS) {
                        QuotaLimitWarningCard(
                            onPickFromPhone = onPickFromLocalStorage,
                            onOpenDownloads = {
                                localDownloads = onRefreshSavedList()
                                currentTab = WallpaperWorldTab.DOWNLOADS
                            }
                        )
                    } else when (currentTab) {
                        WallpaperWorldTab.HOME -> {
                            val showRemoteHome = isOnline && apiConfigured && !rateLimited && (
                                homeItems.isNotEmpty() ||
                                    isLoadingHome ||
                                    committedSearch.isNotBlank() ||
                                    blockedSearch ||
                                    homeLoadFailed
                                )
                            if (showRemoteHome && homeItems.isEmpty() && (isLoadingHome || isLoadingCategories)) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(strokeWidth = 3.dp)
                                }
                            } else {
                                LazyVerticalGrid(
                                    state = homeGridState,
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("wallpaper_home_grid")
                                ) {
                                    if (showRemoteHome) {
                                        if (homeItems.isEmpty()) {
                                            item(span = { GridItemSpan(2) }, key = "home_empty") {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 40.dp, horizontal = 20.dp)
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            if (blockedSearch) R.string.wallpaper_search_blocked_notice
                                                            else R.string.wallpaper_empty_notice
                                                        ),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = TextAlign.Center
                                                    )
                                                    Spacer(modifier = Modifier.height(12.dp))
                                                    if (committedSearch.isNotBlank() || blockedSearch) {
                                                        Button(
                                                            onClick = {
                                                                searchDraft = ""
                                                                committedSearch = ""
                                                                blockedSearch = false
                                                                loadHomeFeed("", 1, append = false)
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.wallpaper_cat_all))
                                                        }
                                                    } else if (homeLoadFailed) {
                                                        Button(onClick = { loadHomeFeed(committedSearch, 1, append = false) }) {
                                                            Text(stringResource(R.string.media_retry))
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            items(homeItems, key = { it.id }) { wp ->
                                                val localFile = savedLocalFileMap[wp.id]
                                                val thumbKey = "wp_thumb:${wp.id}"
                                                PortraitWallpaperCard(
                                                    isSelected = selectedWallpaperId == wp.id,
                                                    onClick = {
                                                        previewSelection = WallpaperPreviewSelection(
                                                            wallpaperId = wp.id,
                                                            imageUrl = wp.imageUrl,
                                                            title = wp.title,
                                                            categoryLabel = categoryNameById[wp.categoryId].orEmpty(),
                                                            resolution = wp.resolution,
                                                            localFilePath = localFile?.absolutePath,
                                                            thumbnailUrl = wp.thumbnailUrl,
                                                            thumbCacheKey = thumbKey
                                                        )
                                                    },
                                                    testTag = "wallpaper_tile_${wp.id}"
                                                ) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(localFile ?: wp.thumbnailUrl)
                                                            .size(420, 700)
                                                            .precision(Precision.INEXACT)
                                                            .allowRgb565(true)
                                                            .memoryCacheKey(thumbKey)
                                                            .crossfade(120)
                                                            .build(),
                                                        imageLoader = networkModule.imageLoader,
                                                        contentDescription = wp.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            if (isLoadingMoreHome) {
                                                item(span = { GridItemSpan(2) }, key = "home_loading_more") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                                                    }
                                                }
                                            } else if (homePaginationError) {
                                                item(span = { GridItemSpan(2) }, key = "home_pagination_retry") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 12.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        TextButton(
                                                            onClick = {
                                                                homePaginationError = false
                                                                loadHomeFeed(committedSearch, homePage + 1, append = true)
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.media_retry))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        // Offline / API fallback: offer Phone Gallery + any locally saved wallpapers
                                        item(span = { GridItemSpan(2) }, key = "home_gallery_cta") {
                                            Surface(
                                                onClick = onPickFromLocalStorage,
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(16.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 56.dp)
                                                    .testTag("wallpaper_home_gallery_cta")
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center,
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.AddPhotoAlternate,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text(
                                                        text = stringResource(R.string.wallpaper_from_phone),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        }
                                        if (filteredDownloads.isEmpty()) {
                                            item(span = { GridItemSpan(2) }, key = "home_offline_empty") {
                                                EmptyWallpaperState(stringResource(R.string.wallpaper_empty_notice))
                                            }
                                        } else {
                                            items(filteredDownloads, key = { it.id }) { wp ->
                                                val localFile = savedLocalFileMap[wp.id]
                                                val localModel: Any = localFile ?: wp.imageUrl
                                                val thumbKey = "wp_thumb:${wp.id}"
                                                PortraitWallpaperCard(
                                                    isSelected = selectedWallpaperId == wp.id,
                                                    onClick = {
                                                        previewSelection = WallpaperPreviewSelection(
                                                            wallpaperId = wp.id,
                                                            imageUrl = wp.imageUrl,
                                                            title = wp.title,
                                                            categoryLabel = context.getString(R.string.wallpaper_tab_downloads),
                                                            resolution = wp.resolution,
                                                            localFilePath = localFile?.absolutePath,
                                                            thumbnailUrl = wp.thumbnailUrl,
                                                            thumbCacheKey = thumbKey
                                                        )
                                                    },
                                                    testTag = "wallpaper_tile_${wp.id}"
                                                ) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(localModel)
                                                            .size(420, 700)
                                                            .precision(Precision.INEXACT)
                                                            .allowRgb565(true)
                                                            .memoryCacheKey(thumbKey)
                                                            .crossfade(120)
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
                                }
                            }
                        }

                        WallpaperWorldTab.CATEGORIES -> {
                            val openedCategory = activeCategory
                            if (openedCategory == null) {
                                // Visual Category Cards showing exact counts
                                val defaultLabel = stringResource(R.string.wallpaper_default)
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("wallpaper_categories_grid")
                                ) {
                                    // Reset Chat to Default Theme Card
                                    item(span = { GridItemSpan(2) }, key = "cat_reset_default") {
                                        Surface(
                                            onClick = {
                                                onSelectWallpaper(ChatWallpaperCatalog.DEFAULT_ID, "", "")
                                                onDismiss()
                                            },
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("wallpaper_tile_default")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Wallpaper,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(
                                                    text = stringResource(R.string.wallpaper_reset_default_label),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (selectedWallpaperId == ChatWallpaperCatalog.DEFAULT_ID) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = defaultLabel,
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Pick from Phone Gallery Card
                                    item(span = { GridItemSpan(2) }, key = "cat_pick_gallery") {
                                        Surface(
                                            onClick = onPickFromLocalStorage,
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("wallpaper_cat_gallery_cta")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(
                                                    text = stringResource(R.string.wallpaper_from_phone),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }

                                    // Safe NexWall Categories with exact wallpaperCount
                                    items(filteredCategories, key = { it.id }) { cat ->
                                        CategoryPosterCard(
                                            title = cat.name,
                                            count = cat.wallpaperCount,
                                            coverUrl = cat.coverImageUrl,
                                            networkModule = networkModule,
                                            onClick = {
                                                activeCategory = cat
                                                catItems = emptyList()
                                                catPage = 1
                                                catLastPage = 1
                                                catReachedEnd = false
                                                catPaginationError = false
                                                loadCategoryFeed(cat.id, committedSearch, 1, append = false)
                                            },
                                            testTag = "wallpaper_cat_card_${cat.id}"
                                        )
                                    }
                                    if (filteredCategories.isEmpty() && searchDraft.trim().isNotEmpty()) {
                                        item(span = { GridItemSpan(2) }, key = "cat_search_all_cta") {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 28.dp, horizontal = 20.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.wallpaper_empty_notice),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                                Spacer(modifier = Modifier.height(12.dp))
                                                Button(
                                                    onClick = { executeSearch(searchDraft, fromExplicitSubmit = true) },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Search,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(stringResource(R.string.wallpaper_tab_home))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (isLoadingCat && catItems.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(strokeWidth = 3.dp)
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        state = catGridState,
                                        columns = GridCells.Fixed(2),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        if (catItems.isEmpty()) {
                                            item(span = { GridItemSpan(2) }, key = "cat_empty") {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 40.dp, horizontal = 20.dp)
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            if (blockedSearch) R.string.wallpaper_search_blocked_notice
                                                            else R.string.wallpaper_empty_notice
                                                        ),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = TextAlign.Center
                                                    )
                                                    Spacer(modifier = Modifier.height(12.dp))
                                                    if (committedSearch.isNotBlank() || blockedSearch) {
                                                        Button(
                                                            onClick = {
                                                                searchDraft = ""
                                                                committedSearch = ""
                                                                blockedSearch = false
                                                                loadCategoryFeed(openedCategory.id, "", 1, append = false)
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.wallpaper_cat_all))
                                                        }
                                                    } else if (catLoadFailed) {
                                                        Button(
                                                            onClick = {
                                                                loadCategoryFeed(openedCategory.id, committedSearch, 1, append = false)
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.media_retry))
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            items(catItems, key = { it.id }) { wp ->
                                                val localFile = savedLocalFileMap[wp.id]
                                                val thumbKey = "wp_thumb:${wp.id}"
                                                PortraitWallpaperCard(
                                                    isSelected = selectedWallpaperId == wp.id,
                                                    onClick = {
                                                        previewSelection = WallpaperPreviewSelection(
                                                            wallpaperId = wp.id,
                                                            imageUrl = wp.imageUrl,
                                                            title = wp.title,
                                                            categoryLabel = openedCategory.name,
                                                            resolution = wp.resolution,
                                                            localFilePath = localFile?.absolutePath,
                                                            thumbnailUrl = wp.thumbnailUrl,
                                                            thumbCacheKey = thumbKey
                                                        )
                                                    },
                                                    testTag = "wallpaper_tile_${wp.id}"
                                                ) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(localFile ?: wp.thumbnailUrl)
                                                            .size(420, 700)
                                                            .precision(Precision.INEXACT)
                                                            .allowRgb565(true)
                                                            .memoryCacheKey(thumbKey)
                                                            .crossfade(120)
                                                            .build(),
                                                        imageLoader = networkModule.imageLoader,
                                                        contentDescription = wp.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            if (isLoadingMoreCat) {
                                                item(span = { GridItemSpan(2) }, key = "cat_loading_more") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                                                    }
                                                }
                                            } else if (catPaginationError) {
                                                item(span = { GridItemSpan(2) }, key = "cat_pagination_retry") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 12.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        TextButton(
                                                            onClick = {
                                                                catPaginationError = false
                                                                loadCategoryFeed(openedCategory.id, committedSearch, catPage + 1, append = true)
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.media_retry))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        WallpaperWorldTab.DOWNLOADS -> {
                            if (filteredDownloads.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = stringResource(R.string.wallpaper_downloads_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(onClick = { currentTab = WallpaperWorldTab.HOME }) {
                                                Text(stringResource(R.string.wallpaper_tab_home))
                                            }
                                            TextButton(onClick = onPickFromLocalStorage) {
                                                Text(stringResource(R.string.wallpaper_from_phone))
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("wallpaper_downloads_grid")
                                ) {
                                    items(filteredDownloads, key = { it.id }) { wp ->
                                        val localFile = savedLocalFileMap[wp.id]
                                        val localModel: Any = localFile ?: wp.imageUrl
                                        val thumbKey = "wp_thumb:${wp.id}"
                                        PortraitWallpaperCard(
                                            isSelected = selectedWallpaperId == wp.id,
                                            onClick = {
                                                previewSelection = WallpaperPreviewSelection(
                                                    wallpaperId = wp.id,
                                                    imageUrl = wp.imageUrl,
                                                    title = wp.title,
                                                    categoryLabel = context.getString(R.string.wallpaper_tab_downloads),
                                                    resolution = wp.resolution,
                                                    localFilePath = localFile?.absolutePath,
                                                    thumbnailUrl = wp.thumbnailUrl,
                                                    thumbCacheKey = thumbKey
                                                )
                                            },
                                            testTag = "wallpaper_tile_${wp.id}"
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(localModel)
                                                    .size(420, 700)
                                                    .precision(Precision.INEXACT)
                                                    .allowRgb565(true)
                                                    .memoryCacheKey(thumbKey)
                                                    .crossfade(120)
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
                        }
                    }
                }

                // Bottom Navigation Bar: Home | Categories | Downloads (edge-to-edge safe, zero clipping)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = maxOf(safeBottomInset, 28.dp) + 14.dp)
                    ) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 68.dp)
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WallpaperBottomTabItem(
                                icon = Icons.Rounded.Home,
                                label = stringResource(R.string.wallpaper_tab_home),
                                selected = currentTab == WallpaperWorldTab.HOME,
                                testTag = "wallpaper_tab_home",
                                onClick = {
                                    if (currentTab == WallpaperWorldTab.HOME) {
                                        scope.launch { runCatching { homeGridState.animateScrollToItem(0) } }
                                    } else {
                                        currentTab = WallpaperWorldTab.HOME
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            WallpaperBottomTabItem(
                                icon = Icons.Rounded.Category,
                                label = stringResource(R.string.wallpaper_tab_categories),
                                selected = currentTab == WallpaperWorldTab.CATEGORIES,
                                testTag = "wallpaper_tab_categories",
                                onClick = {
                                    currentTab = WallpaperWorldTab.CATEGORIES
                                    activeCategory = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                            WallpaperBottomTabItem(
                                icon = Icons.Rounded.Download,
                                label = stringResource(R.string.wallpaper_tab_downloads),
                                selected = currentTab == WallpaperWorldTab.DOWNLOADS,
                                testTag = "wallpaper_tab_downloads",
                                onClick = {
                                    localDownloads = onRefreshSavedList()
                                    currentTab = WallpaperWorldTab.DOWNLOADS
                                },
                                modifier = Modifier.weight(1f)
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
            onSaveToGallery = {
                onSaveToGallery(selected) {}
            },
            onSaveToAppStorage = {
                onSaveToAppStorage(selected) {
                    localDownloads = onRefreshSavedList()
                }
            },
            onShareWallpaper = {
                onShareWallpaper(selected) {}
            },
            onDismiss = { previewSelection = null }
        )
    }
}

@Composable
private fun PortraitWallpaperCard(
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    caption: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (isSelected) {
            BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.60f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            if (isSelected) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            if (!caption.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPosterCard(
    title: String,
    count: Int,
    coverUrl: String?,
    networkModule: NetworkModule,
    onClick: () -> Unit,
    testTag: String,
    customBackground: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.15f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                customBackground != null -> customBackground()
                !coverUrl.isNullOrBlank() -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(coverUrl)
                            .size(480, 420)
                            .precision(Precision.INEXACT)
                            .allowRgb565(true)
                            .crossfade(120)
                            .build(),
                        imageLoader = networkModule.imageLoader,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.wallpaper_category_count, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EmptyWallpaperState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 20.dp),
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
private fun WallpaperBottomTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(56.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(
                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                    else Color.Transparent
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Forces Compose Dialog windows to span edge-to-edge cleanly from (0, 0) at MATCH_PARENT
 * so full-screen wallpaper dialogs never shift down or clip their bottom controls.
 */
@Composable
internal fun ConfigureFullScreenDialogWindow() {
    val view = LocalView.current
    SideEffect {
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        dialogWindow.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialogWindow.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        dialogWindow.attributes = dialogWindow.attributes.apply {
            gravity = Gravity.TOP or Gravity.START
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
    }
}

/**
 * Returns guaranteed top & bottom system bar insets inside a Dialog by taking the max
 * of Compose's Dialog WindowInsets and the host Activity's root WindowInsets.
 */
@Composable
internal fun rememberSafeSystemBarInsets(): Pair<Dp, Dp> {
    val context = LocalContext.current
    val density = LocalDensity.current
    val composeTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val composeBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val activityInsets = remember(context) {
        val decorView = context.findActivity()?.window?.decorView
        val rootInsets = decorView?.let { ViewCompat.getRootWindowInsets(it) }
        val bars = rootInsets?.getInsets(WindowInsetsCompat.Type.systemBars())
        val cutout = rootInsets?.getInsets(WindowInsetsCompat.Type.displayCutout())
        val topPx = maxOf(bars?.top ?: 0, cutout?.top ?: 0)
        val bottomPx = maxOf(bars?.bottom ?: 0, cutout?.bottom ?: 0)
        topPx to bottomPx
    }
    val activityTopDp = with(density) { activityInsets.first.toDp() }
    val activityBottomDp = with(density) { activityInsets.second.toDp() }
    return maxOf(composeTop, activityTopDp) to maxOf(composeBottom, activityBottomDp)
}

@Composable
private fun QuotaLimitWarningCard(
    onPickFromPhone: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("wallpaper_quota_warning"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    shape = CircleShape,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = stringResource(R.string.wallpaper_quota_title),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.wallpaper_quota_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.wallpaper_rate_limit_notice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onPickFromPhone,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_quota_gallery_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.wallpaper_from_phone),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("wallpaper_quota_downloads_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.wallpaper_tab_downloads),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
