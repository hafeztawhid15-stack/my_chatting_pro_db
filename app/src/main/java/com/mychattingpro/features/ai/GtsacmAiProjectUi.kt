package com.mychattingpro.features.ai

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AiWorkspaceTab {
    CODE,
    PREVIEW,
    EXPORT
}

data class AiWorkspaceRequest(
    val bundle: AiProjectBundle,
    val initialTab: AiWorkspaceTab = AiWorkspaceTab.CODE,
    val initialFileIndex: Int = 0
)

/**
 * Clean, uncluttered Project Summary Card shown inside an AI chat reply.
 * Lists every created file with what code lives inside it. All heavy actions
 * (Live Preview, Code Editor, ZIP Download, Share) live cleanly in the dedicated
 * full-screen Workspace — opened by tapping any file or the top-right Preview button.
 */
@Composable
fun AiProjectCard(
    bundle: AiProjectBundle,
    isBengali: Boolean = true,
    onOpenWorkspace: (AiWorkspaceTab, Int) -> Unit,
    onEditProject: ((AiProjectBundle) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSavingZip by remember(bundle.name, bundle.files.size) { mutableStateOf(false) }
    val normalizedBundle = remember(bundle) { GtsacmAiProjectHelper.ensureMultiFileBundle(bundle) }
    val typeLabel = when (normalizedBundle.type) {
        "website" -> stringResource(R.string.gtsacm_ai_project_type_website)
        "android" -> stringResource(R.string.gtsacm_ai_project_type_android)
        else -> stringResource(R.string.gtsacm_ai_project_type_software)
    }
    val typeIcon = when (normalizedBundle.type) {
        "website" -> Icons.Rounded.Language
        "android" -> Icons.Rounded.Android
        else -> Icons.Rounded.FolderZip
    }
    val totalLines = remember(normalizedBundle.files) { GtsacmAiProjectHelper.totalLineCount(normalizedBundle) }
    val canPreview = remember(normalizedBundle) { GtsacmAiProjectHelper.hasWebPreview(normalizedBundle) }
    val zipSavedMsg = stringResource(R.string.gtsacm_ai_project_zip_saved)
    val zipFailedMsg = stringResource(R.string.gtsacm_ai_project_zip_failed)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("gtsacm_ai_project_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header with ready status pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = typeLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = normalizedBundle.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$typeLabel • ${stringResource(R.string.gtsacm_ai_project_files_count, normalizedBundle.files.size)} • ${stringResource(R.string.gtsacm_ai_project_total_lines, totalLines)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = stringResource(R.string.gtsacm_ai_project_zip_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // AI Studio-style quick file pin strip (exact filenames with pin icon)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.gtsacm_ai_project_file_map_title),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    normalizedBundle.files.forEachIndexed { idx, file ->
                        val shortName = file.path.substringAfterLast('/')
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onOpenWorkspace(AiWorkspaceTab.CODE, idx) }
                                .testTag("gtsacm_ai_project_pin_chip_$idx")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = shortName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Detailed file-by-file rows (every row clearly clickable to inspect its code)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                normalizedBundle.files.forEachIndexed { idx, file ->
                    val fileDesc = remember(file, isBengali) {
                        GtsacmAiProjectHelper.inferFileDescription(file, isBengali)
                    }
                    val fileLines = remember(file.content) { file.content.lines().size }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenWorkspace(AiWorkspaceTab.CODE, idx) }
                            .testTag("gtsacm_ai_project_file_pin_$idx")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = fileIconFor(file.path),
                                contentDescription = file.path,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = file.path,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_project_code_lines, fileLines),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = fileDesc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Clean primary actions: Live Preview (for website bundles) + Open Code Workspace
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canPreview) {
                    Button(
                        onClick = { onOpenWorkspace(AiWorkspaceTab.PREVIEW, 0) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("gtsacm_ai_project_card_preview_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.gtsacm_ai_project_top_preview_btn),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onOpenWorkspace(AiWorkspaceTab.CODE, 0) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("gtsacm_ai_project_open_workspace_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (canPreview) {
                            stringResource(R.string.gtsacm_ai_project_tab_code)
                        } else {
                            stringResource(R.string.gtsacm_ai_project_open_workspace)
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (!isSavingZip) {
                            isSavingZip = true
                            scope.launch {
                                val saved = GtsacmAiProjectHelper.saveZipToDownloads(context, normalizedBundle)
                                isSavingZip = false
                                Toast.makeText(
                                    context,
                                    if (saved != null) zipSavedMsg else zipFailedMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    enabled = !isSavingZip,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("gtsacm_ai_project_card_zip_btn")
                ) {
                    if (isSavingZip) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.gtsacm_ai_project_download_zip),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onEditProject != null) {
                    OutlinedButton(
                        onClick = { onEditProject(normalizedBundle) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gtsacm_ai_project_card_edit_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.gtsacm_ai_project_edit_btn),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Step-by-step live build progress card shown while GTSACM AI crafts a full project.
 */
@Composable
fun AiProjectBuildProgressCard(
    modifier: Modifier = Modifier
) {
    var elapsedSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            elapsedSec += 1
        }
    }

    val steps = listOf(
        R.string.gtsacm_ai_build_step_plan,
        R.string.gtsacm_ai_build_step_html,
        R.string.gtsacm_ai_build_step_css,
        R.string.gtsacm_ai_build_step_js,
        R.string.gtsacm_ai_build_step_verify
    )
    val activeStep = when {
        elapsedSec < 3 -> 0
        elapsedSec < 8 -> 1
        elapsedSec < 14 -> 2
        elapsedSec < 22 -> 3
        else -> 4
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .widthIn(max = 316.dp)
            .testTag("gtsacm_ai_project_build_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gtsacm_ai_building_project),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.gtsacm_ai_build_progress_subtitle, elapsedSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            LinearProgressIndicator(
                progress = { ((activeStep + 0.65f) / steps.size).coerceIn(0.12f, 0.96f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                steps.forEachIndexed { idx, labelRes ->
                    val isDone = idx < activeStep
                    val isActive = idx == activeStep
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isDone -> Icons.Rounded.CheckCircle
                                isActive -> Icons.Rounded.PlayArrow
                                else -> Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = when {
                                isDone -> MaterialTheme.colorScheme.primary
                                isActive -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.outline
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isDone || isActive -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun fileIconFor(path: String) = when (path.substringAfterLast('.', "").lowercase()) {
    "html", "htm", "css", "js", "ts", "tsx", "kt", "kts", "java", "py", "php", "xml", "json", "sql" ->
        Icons.Rounded.Code
    else -> Icons.Rounded.Description
}

/**
 * Full-screen Project Workspace separating Code inspection, Live WebView Preview,
 * and ZIP Download/Export cleanly — with safe-area padding & hardware back support.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AiProjectWorkspaceDialog(
    bundle: AiProjectBundle,
    initialTab: AiWorkspaceTab = AiWorkspaceTab.CODE,
    initialFileIndex: Int = 0,
    isBengali: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewHtml = remember(bundle) { GtsacmAiProjectHelper.resolvePreviewHtml(bundle) }
    val hasPreview = !previewHtml.isNullOrBlank()

    var activeTab by remember(bundle, initialTab) {
        mutableStateOf(
            if (initialTab == AiWorkspaceTab.PREVIEW && !hasPreview) AiWorkspaceTab.CODE
            else initialTab
        )
    }
    var selectedFileIndex by remember(bundle, initialFileIndex) {
        mutableIntStateOf(initialFileIndex.coerceIn(0, (bundle.files.size - 1).coerceAtLeast(0)))
    }
    var isWorkingZip by remember(bundle) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Workspace Header
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        FilledIconButton(
                            onClick = onDismiss,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier.testTag("gtsacm_ai_workspace_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bundle.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.gtsacm_ai_project_files_count, bundle.files.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Quick Export/Share Icon
                        FilledIconButton(
                            enabled = !isWorkingZip,
                            onClick = {
                                isWorkingZip = true
                                scope.launch {
                                    val zipFile = GtsacmAiProjectHelper.createShareableZipFile(context, bundle)
                                    isWorkingZip = false
                                    if (zipFile != null) {
                                        GtsacmAiProjectHelper.shareZipFile(context, zipFile)
                                    } else {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.gtsacm_ai_project_zip_failed),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer
                            ),
                            modifier = Modifier.testTag("gtsacm_ai_workspace_quick_share")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.gtsacm_ai_project_share_zip),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Clean 3-Tab Switcher
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        WorkspaceTabChip(
                            label = stringResource(R.string.gtsacm_ai_project_tab_code),
                            icon = Icons.Rounded.Code,
                            selected = activeTab == AiWorkspaceTab.CODE,
                            onClick = { activeTab = AiWorkspaceTab.CODE },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gtsacm_ai_workspace_tab_code")
                        )
                        WorkspaceTabChip(
                            label = stringResource(R.string.gtsacm_ai_project_tab_preview),
                            icon = Icons.Rounded.Visibility,
                            selected = activeTab == AiWorkspaceTab.PREVIEW,
                            onClick = { activeTab = AiWorkspaceTab.PREVIEW },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gtsacm_ai_workspace_tab_preview")
                        )
                        WorkspaceTabChip(
                            label = stringResource(R.string.gtsacm_ai_project_tab_export),
                            icon = Icons.Rounded.FolderZip,
                            selected = activeTab == AiWorkspaceTab.EXPORT,
                            onClick = { activeTab = AiWorkspaceTab.EXPORT },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gtsacm_ai_workspace_tab_export")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Active Tab Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (activeTab) {
                        AiWorkspaceTab.CODE -> {
                            WorkspaceCodeTab(
                                bundle = bundle,
                                currentIndex = selectedFileIndex,
                                isBengali = isBengali,
                                onSelectIndex = { selectedFileIndex = it }
                            )
                        }
                        AiWorkspaceTab.PREVIEW -> {
                            if (previewHtml != null) {
                                WorkspacePreviewTab(
                                    projectName = bundle.name,
                                    previewHtml = previewHtml
                                )
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Language,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_project_preview_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        AiWorkspaceTab.EXPORT -> {
                            WorkspaceExportTab(
                                bundle = bundle,
                                isBengali = isBengali,
                                isWorkingZip = isWorkingZip,
                                onOpenFile = { idx ->
                                    selectedFileIndex = idx
                                    activeTab = AiWorkspaceTab.CODE
                                },
                                onDownloadZip = {
                                    isWorkingZip = true
                                    scope.launch {
                                        val saved = GtsacmAiProjectHelper.saveZipToDownloads(context, bundle)
                                        isWorkingZip = false
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                if (saved != null) R.string.gtsacm_ai_project_zip_saved
                                                else R.string.gtsacm_ai_project_zip_failed
                                            ),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                onShareZip = {
                                    isWorkingZip = true
                                    scope.launch {
                                        val zipFile = GtsacmAiProjectHelper.createShareableZipFile(context, bundle)
                                        isWorkingZip = false
                                        if (zipFile != null) {
                                            GtsacmAiProjectHelper.shareZipFile(context, zipFile)
                                        } else {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.gtsacm_ai_project_zip_failed),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorkspaceCodeTab(
    bundle: AiProjectBundle,
    currentIndex: Int,
    isBengali: Boolean,
    onSelectIndex: (Int) -> Unit
) {
    val context = LocalContext.current
    val file = bundle.files.getOrNull(currentIndex) ?: return
    val lines = remember(file.content) { file.content.lines() }
    val description = remember(file, isBengali) {
        GtsacmAiProjectHelper.inferFileDescription(file, isBengali)
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val codeBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.inverseSurface
    val codeFg = if (isDark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.inverseOnSurface
    val lineNoColor = codeFg.copy(alpha = 0.42f)
    val copyLabel = stringResource(R.string.gtsacm_ai_copy_code)
    val copiedToast = stringResource(R.string.gtsacm_ai_code_copied)

    Column(modifier = Modifier.fillMaxSize()) {
        // Horizontal File Switcher Bar
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            bundle.files.forEachIndexed { idx, item ->
                val isSelected = idx == currentIndex
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(10.dp),
                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectIndex(idx) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = fileIconFor(item.path),
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = item.path.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // File Role Explanation + Copy Action
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.path,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$description • ${stringResource(R.string.gtsacm_ai_project_code_lines, lines.size)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText(file.path, file.content))
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    }
                    .testTag("gtsacm_ai_code_viewer_copy")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = copyLabel,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = copyLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Line-numbered Code Canvas
        val vScroll = rememberScrollState()
        val hScroll = rememberScrollState()
        val lineNumbersText = remember(lines.size) {
            (1..lines.size).joinToString("\n")
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(codeBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    text = lineNumbersText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = lineNoColor,
                    modifier = Modifier.padding(start = 10.dp, end = 8.dp)
                )
                SelectionContainer(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                        .padding(end = 14.dp)
                ) {
                    Text(
                        text = file.content,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = codeFg
                    )
                }
            }
        }

        // Bottom Prev / Next Switcher
        if (bundle.files.size > 1) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    OutlinedButton(
                        enabled = currentIndex > 0,
                        onClick = { onSelectIndex(currentIndex - 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.gtsacm_ai_project_prev_file_cd),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "${currentIndex + 1} / ${bundle.files.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(
                        enabled = currentIndex < bundle.files.lastIndex,
                        onClick = { onSelectIndex(currentIndex + 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.gtsacm_ai_project_next_file_cd),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WorkspacePreviewTab(
    projectName: String,
    previewHtml: String
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var isLaptopMode by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var jsErrorText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        // Phone / Laptop Mode Switcher & Reload
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Surface(
                color = if (!isLaptopMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { isLaptopMode = false }
                    .testTag("gtsacm_ai_preview_phone_tab")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = if (!isLaptopMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.gtsacm_ai_project_preview_phone),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (!isLaptopMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Surface(
                color = if (isLaptopMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { isLaptopMode = true }
                    .testTag("gtsacm_ai_preview_laptop_tab")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Laptop,
                        contentDescription = null,
                        tint = if (isLaptopMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.gtsacm_ai_project_preview_laptop),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isLaptopMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            FilledIconButton(
                onClick = {
                    jsErrorText = null
                    reloadNonce += 1
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                modifier = Modifier.testTag("gtsacm_ai_preview_reload")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.gtsacm_ai_project_preview_reload_cd)
                )
            }
        }

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        jsErrorText?.let { errMsg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errMsg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Live Device Frame (dynamically measured for crisp Mobile 1:1 & Desktop 1280px scaling)
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = if (isLaptopMode) 6.dp else 12.dp, vertical = 10.dp)
        ) {
            val availableWidthDp = maxWidth
            val availableHeightDp = maxHeight
            val phoneFrameWidthDp = if (availableWidthDp < 372.dp) availableWidthDp else 360.dp
            val laptopFrameWidthDp = availableWidthDp
            val laptopFrameHeightDp = (availableHeightDp - 18.dp).coerceAtLeast(240.dp).let { maxH ->
                val idealH = (laptopFrameWidthDp * 0.78f).coerceAtLeast(280.dp)
                if (idealH > maxH) maxH else idealH
            }
            val laptopInnerWidthDp = (laptopFrameWidthDp - 4.dp).value.coerceAtLeast(200f)
            val laptopInnerWidthPx = with(density) { (laptopFrameWidthDp - 4.dp).toPx().coerceAtLeast(240f) }
            val desktopViewportWidth = 1280f
            val desktopDpScaleFloat = (laptopInnerWidthDp / desktopViewportWidth).coerceIn(0.18f, 1.25f)
            val desktopScalePercent = ((laptopInnerWidthPx / desktopViewportWidth) * 100f).roundToInt().coerceIn(20, 150)

            val htmlForMode = remember(previewHtml, isLaptopMode, desktopDpScaleFloat) {
                preparePreviewHtmlForMode(
                    rawHtml = previewHtml,
                    isLaptopMode = isLaptopMode,
                    desktopScaleFloat = desktopDpScaleFloat
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = if (isLaptopMode) {
                    Modifier.width(laptopFrameWidthDp)
                } else {
                    Modifier
                        .width(phoneFrameWidthDp)
                        .fillMaxHeight()
                }
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(
                        topStart = if (isLaptopMode) 12.dp else 22.dp,
                        topEnd = if (isLaptopMode) 12.dp else 22.dp,
                        bottomStart = if (isLaptopMode) 3.dp else 20.dp,
                        bottomEnd = if (isLaptopMode) 3.dp else 20.dp
                    ),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = if (isLaptopMode) {
                        Modifier
                            .fillMaxWidth()
                            .height(laptopFrameHeightDp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    }
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.85f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isLaptopMode) {
                                    "$projectName • Desktop (1280px • ${(desktopDpScaleFloat * 100f).roundToInt()}%)"
                                } else {
                                    "$projectName • Mobile (${phoneFrameWidthDp.value.roundToInt()}px)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Keying by mode & reloadNonce forces a fresh WebView so Mobile <-> Laptop
                        // never carries over stale zoom scale, viewport width, or scroll offset.
                        key(isLaptopMode, reloadNonce) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.allowFileAccess = false
                                        settings.allowContentAccess = false
                                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                        settings.builtInZoomControls = true
                                        settings.displayZoomControls = false
                                        settings.textZoom = 100
                                        settings.defaultTextEncodingName = "UTF-8"
                                        if (isLaptopMode) {
                                            settings.useWideViewPort = true
                                            settings.loadWithOverviewMode = true
                                            setInitialScale(desktopScalePercent)
                                        } else {
                                            settings.useWideViewPort = false
                                            settings.loadWithOverviewMode = false
                                            setInitialScale(0)
                                        }
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                loadProgress = newProgress
                                            }

                                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                                if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                    jsErrorText = "JS: ${consoleMessage.message()}"
                                                }
                                                return super.onConsoleMessage(consoleMessage)
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                super.onPageFinished(view, url)
                                                view?.scrollTo(0, 0)
                                            }

                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val url = request?.url?.toString().orEmpty()
                                                if (url.startsWith("https://preview.local") || url.startsWith("about:") || url.startsWith("data:")) {
                                                    return false
                                                }
                                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            }
                                                        )
                                                    }
                                                }
                                                return true
                                            }
                                        }
                                    }
                                },
                                update = { webView ->
                                    val tagKey = "$isLaptopMode:$reloadNonce:$desktopScalePercent:${htmlForMode.hashCode()}"
                                    if (webView.tag != tagKey) {
                                        webView.tag = tagKey
                                        loadProgress = 15
                                        jsErrorText = null
                                        if (isLaptopMode) {
                                            webView.settings.useWideViewPort = true
                                            webView.settings.loadWithOverviewMode = true
                                            webView.setInitialScale(desktopScalePercent)
                                        } else {
                                            webView.settings.useWideViewPort = false
                                            webView.settings.loadWithOverviewMode = false
                                            webView.setInitialScale(0)
                                        }
                                        webView.loadDataWithBaseURL(
                                            "https://preview.local/",
                                            htmlForMode,
                                            "text/html",
                                            "UTF-8",
                                            null
                                        )
                                    }
                                },
                                onRelease = { webView ->
                                    runCatching {
                                        webView.stopLoading()
                                        webView.destroy()
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                if (isLaptopMode) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth(0.96f)
                            .height(10.dp)
                    ) {}
                }
            }
        }
    }
}

private fun preparePreviewHtmlForMode(
    rawHtml: String,
    isLaptopMode: Boolean,
    desktopScaleFloat: Float
): String {
    val viewportRegex = Regex("<meta[^>]*name=[\"']viewport[\"'][^>]*>", RegexOption.IGNORE_CASE)
    val scaleFormatted = String.format(java.util.Locale.US, "%.2f", desktopScaleFloat.coerceIn(0.18f, 1.25f))
    val metaTag = if (isLaptopMode) {
        "<meta name=\"viewport\" content=\"width=1280, initial-scale=$scaleFormatted, minimum-scale=0.15, maximum-scale=3.0, user-scalable=yes\">"
    } else {
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes\">"
    }
    val layoutGuardCss = if (isLaptopMode) {
        "<style id=\"gtsacm-viewport-guard\">html{width:1280px;min-width:1280px;overflow-x:auto;}body{width:1280px;min-width:1280px;margin:0 auto;overflow-x:auto;box-sizing:border-box;}*,*::before,*::after{box-sizing:border-box;}</style>"
    } else {
        "<style id=\"gtsacm-viewport-guard\">html,body{max-width:100% !important;overflow-x:hidden !important;box-sizing:border-box;}*,*::before,*::after{box-sizing:border-box;}img,video,svg,canvas,iframe{max-width:100%;height:auto;}</style>"
    }
    var updated = when {
        viewportRegex.containsMatchIn(rawHtml) -> viewportRegex.replace(rawHtml, metaTag)
        rawHtml.contains("<head", ignoreCase = true) -> {
            val m = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(rawHtml)
            if (m != null) rawHtml.replaceRange(m.range, "${m.value}\n$metaTag")
            else "$metaTag\n$rawHtml"
        }
        else -> "$metaTag\n$rawHtml"
    }
    val headClose = Regex("</head>", RegexOption.IGNORE_CASE).find(updated)
    updated = if (headClose != null) {
        updated.replaceRange(headClose.range, "$layoutGuardCss\n</head>")
    } else {
        "$layoutGuardCss\n$updated"
    }
    return updated
}

@Composable
private fun WorkspaceExportTab(
    bundle: AiProjectBundle,
    isBengali: Boolean,
    isWorkingZip: Boolean,
    onOpenFile: (Int) -> Unit,
    onDownloadZip: () -> Unit,
    onShareZip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ZIP Actions
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        enabled = !isWorkingZip,
                        onClick = onDownloadZip,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("gtsacm_ai_project_download_zip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.gtsacm_ai_project_download_zip),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        enabled = !isWorkingZip,
                        onClick = onShareZip,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gtsacm_ai_project_share_zip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.gtsacm_ai_project_share_zip),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Complete File Summary List
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.gtsacm_ai_project_file_map_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                bundle.files.forEachIndexed { idx, file ->
                    val desc = remember(file, isBengali) {
                        GtsacmAiProjectHelper.inferFileDescription(file, isBengali)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenFile(idx) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = fileIconFor(file.path),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.path,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Next Steps Guide
        if (bundle.nextSteps.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.gtsacm_ai_project_next_steps_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = bundle.nextSteps,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
