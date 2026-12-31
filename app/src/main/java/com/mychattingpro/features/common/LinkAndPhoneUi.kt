package com.mychattingpro.features.common

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R

private const val TAG_URL = "interactive_url"
private const val TAG_PHONE = "interactive_phone"

private fun findInteractiveTargetAt(
    layout: TextLayoutResult,
    annotated: AnnotatedString,
    position: Offset
): Pair<String, String>? {
    if (annotated.isEmpty() || layout.layoutInput.text != annotated) return null
    if (position.y < 0f || position.y > layout.size.height.toFloat()) return null
    val line = layout.getLineForVerticalPosition(position.y)
    if (position.y < layout.getLineTop(line) || position.y > layout.getLineBottom(line)) {
        return null
    }
    if (position.x < layout.getLineLeft(line) || position.x > layout.getLineRight(line)) {
        return null
    }
    val rawOffset = layout.getOffsetForPosition(position)
    val candidates = listOfNotNull(
        rawOffset.takeIf { it in 0 until annotated.length },
        (rawOffset - 1).takeIf { it in 0 until annotated.length }
    )
    for (offset in candidates) {
        val box = layout.getBoundingBox(offset)
        if (position.x >= box.left - 4f && position.x <= box.right + 4f &&
            position.y >= box.top - 4f && position.y <= box.bottom + 4f
        ) {
            annotated.getStringAnnotations(TAG_URL, offset, offset + 1).firstOrNull()?.let {
                return TAG_URL to it.item
            }
            annotated.getStringAnnotations(TAG_PHONE, offset, offset + 1).firstOrNull()?.let {
                return TAG_PHONE to it.item
            }
        }
    }
    return null
}

/**
 * Renders chat message text with clickable URLs (opens directly when safe, warns if suspicious/fake)
 * and clickable phone numbers (opens confirmation popup before launching dialpad).
 * Preserves long-press behavior on both links and phone numbers so the message action sheet opens reliably.
 */
@Composable
fun InteractiveMessageText(
    text: String,
    color: Color,
    linkColor: Color,
    style: TextStyle,
    onUrlClick: (String) -> Unit,
    onPhoneClick: (String) -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = remember(text) { LinkAndPhoneSafetyHelper.parseMessageInteractiveTokens(text) }
    val hasInteractive = remember(tokens) {
        tokens.any { it is MessageToken.Url || it is MessageToken.Phone }
    }

    if (!hasInteractive) {
        Text(
            text = text,
            color = color,
            style = style,
            modifier = modifier
        )
        return
    }

    val linkSpanStyle = remember(linkColor) {
        SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Medium
        )
    }

    val annotated = remember(tokens, linkSpanStyle) {
        buildAnnotatedString {
            tokens.forEach { token ->
                when (token) {
                    is MessageToken.Plain -> append(token.text)
                    is MessageToken.Url -> {
                        val start = length
                        pushStyle(linkSpanStyle)
                        append(token.display)
                        pop()
                        addStringAnnotation(
                            tag = TAG_URL,
                            annotation = token.url,
                            start = start,
                            end = length
                        )
                    }
                    is MessageToken.Phone -> {
                        val start = length
                        pushStyle(linkSpanStyle)
                        append(token.display)
                        pop()
                        addStringAnnotation(
                            tag = TAG_PHONE,
                            annotation = token.dialNumber,
                            start = start,
                            end = length
                        )
                    }
                }
            }
        }
    }

    val currentOnUrlClick by rememberUpdatedState(onUrlClick)
    val currentOnPhoneClick by rememberUpdatedState(onPhoneClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val hapticFeedback = LocalHapticFeedback.current
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = annotated,
        color = color,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier.pointerInput(annotated) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val layout = layoutResult ?: return@awaitEachGesture
                val target = findInteractiveTargetAt(layout, annotated, down.position)
                    ?: return@awaitEachGesture

                // Consume down only when hitting a link/phone so parent combinedClickable
                // does not double-fire long-press or open media on tap.
                down.consume()

                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                val isLongPress = try {
                    val up = withTimeout(longPressTimeout) {
                        waitForUpOrCancellation()
                    }
                    if (up != null) {
                        up.consume()
                        when (target.first) {
                            TAG_URL -> currentOnUrlClick(target.second)
                            TAG_PHONE -> currentOnPhoneClick(target.second)
                        }
                    }
                    false
                } catch (_: PointerEventTimeoutCancellationException) {
                    true
                }

                if (isLongPress) {
                    currentOnLongClick?.let { handler ->
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        handler()
                    }
                    // Consume remaining events until release so lifting the finger doesn't trigger a click.
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }
    )
}

/**
 * Dedicated Link Safety Verification dialog accessible to everyone from the Chat List.
 * Users can paste any copied link and instantly check whether it looks safe or fake/dangerous.
 */
@Composable
fun LinkSafetyCheckerDialog(
    isBengali: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var inputUrl by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<LinkSafetyResult?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("link_checker_dialog"),
        icon = {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.link_checker_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.link_checker_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = {
                        inputUrl = it
                        result = null
                    },
                    placeholder = {
                        Text(stringResource(R.string.link_checker_input_hint))
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Link, contentDescription = null)
                    },
                    trailingIcon = {
                        if (inputUrl.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    inputUrl = ""
                                    result = null
                                },
                                modifier = Modifier.testTag("link_checker_clear_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_cancel)
                                )
                            }
                        }
                    },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_checker_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val pasted = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                                .orEmpty()
                            if (pasted.isNotEmpty()) {
                                inputUrl = pasted
                                result = LinkAndPhoneSafetyHelper.analyzeUrl(pasted, isBengali)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("link_checker_paste_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.link_checker_paste_btn),
                            maxLines = 1
                        )
                    }
                    Button(
                        onClick = {
                            result = LinkAndPhoneSafetyHelper.analyzeUrl(inputUrl, isBengali)
                        },
                        enabled = inputUrl.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("link_checker_verify_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.link_checker_verify_btn),
                            maxLines = 1
                        )
                    }
                }

                result?.let { checked ->
                    LinkSafetyResultCard(
                        result = checked,
                        onOpenUrl = {
                            LinkAndPhoneSafetyHelper.openSafeBrowser(context, checked.normalizedUrl)
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("link_checker_close_btn")
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun LinkSafetyResultCard(
    result: LinkSafetyResult,
    onOpenUrl: () -> Unit
) {
    val containerColor = when (result.level) {
        LinkSafetyLevel.SAFE -> MaterialTheme.colorScheme.primaryContainer
        LinkSafetyLevel.CAUTION -> MaterialTheme.colorScheme.tertiaryContainer
        LinkSafetyLevel.DANGEROUS -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when (result.level) {
        LinkSafetyLevel.SAFE -> MaterialTheme.colorScheme.onPrimaryContainer
        LinkSafetyLevel.CAUTION -> MaterialTheme.colorScheme.onTertiaryContainer
        LinkSafetyLevel.DANGEROUS -> MaterialTheme.colorScheme.onErrorContainer
    }
    val borderColor = when (result.level) {
        LinkSafetyLevel.SAFE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        LinkSafetyLevel.CAUTION -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
        LinkSafetyLevel.DANGEROUS -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    }
    val statusIcon = when (result.level) {
        LinkSafetyLevel.SAFE -> Icons.Rounded.VerifiedUser
        LinkSafetyLevel.CAUTION -> Icons.Rounded.WarningAmber
        LinkSafetyLevel.DANGEROUS -> Icons.Rounded.GppBad
    }
    val statusTitleRes = when (result.level) {
        LinkSafetyLevel.SAFE -> R.string.link_checker_safe_title
        LinkSafetyLevel.CAUTION -> R.string.link_checker_caution_title
        LinkSafetyLevel.DANGEROUS -> R.string.link_checker_danger_title
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("link_checker_result_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(statusTitleRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    if (result.host.isNotBlank()) {
                        Text(
                            text = result.host,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = contentColor.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                result.reasons.forEach { reason ->
                    Text(
                        text = "• $reason",
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor
                    )
                }
            }

            if (result.isValidWebUrl) {
                Spacer(modifier = Modifier.height(2.dp))
                if (result.level == LinkSafetyLevel.SAFE) {
                    Button(
                        onClick = onOpenUrl,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("link_checker_open_safe_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.link_checker_open_btn))
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenUrl,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("link_checker_open_risky_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.link_checker_open_anyway_btn))
                    }
                }
            }
        }
    }
}

/**
 * Warning dialog shown automatically when a user taps a suspicious or fake link inside a chat message.
 */
@Composable
fun LinkOpenWarningDialog(
    result: LinkSafetyResult,
    onConfirmOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDanger = result.level == LinkSafetyLevel.DANGEROUS
    val accentColor = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("link_open_warning_dialog"),
        icon = {
            Icon(
                imageVector = if (isDanger) Icons.Rounded.GppBad else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(
                    if (isDanger) R.string.link_checker_danger_title
                    else R.string.link_checker_caution_title
                ),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (result.host.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = result.normalizedUrl,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                result.reasons.forEach { reason ->
                    Text(
                        text = "• $reason",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            if (result.isValidWebUrl) {
                TextButton(
                    onClick = onConfirmOpen,
                    colors = ButtonDefaults.textButtonColors(contentColor = accentColor),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("link_warning_open_anyway_btn")
                ) {
                    Text(stringResource(R.string.link_checker_open_anyway_btn))
                }
            }
        },
        dismissButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("link_warning_cancel_btn")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Confirmation popup shown when tapping a phone number inside a chat message.
 * Tapping OK opens the phone's Dial Pad with the number pre-filled.
 */
@Composable
fun DialPhoneConfirmDialog(
    phoneNumber: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dial_phone_confirm_dialog"),
        icon = {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.dialpad_confirm_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.dialpad_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = phoneNumber,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dial_phone_ok_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.dialpad_ok_btn))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("dial_phone_cancel_btn")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
