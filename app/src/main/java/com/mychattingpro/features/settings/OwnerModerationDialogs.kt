package com.mychattingpro.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

internal data class WarnTarget(
    val userId: String,
    val displayName: String,
    val reportId: String? = null
)

internal data class SuspendTarget(
    val userId: String,
    val displayName: String,
    val maskedPhone: String,
    val reportId: String? = null
)

internal data class UnsuspendTarget(
    val userId: String,
    val displayName: String,
    val maskedPhone: String
)

internal data class UnbanPhoneTarget(
    val banId: String,
    val userId: String?,
    val label: String,
    val maskedPhone: String
)

@Composable
internal fun OwnerModerationDialogs(
    warnTarget: WarnTarget?,
    suspendTarget: SuspendTarget?,
    unsuspendTarget: UnsuspendTarget?,
    unbanPhoneTarget: UnbanPhoneTarget? = null,
    isBusy: Boolean,
    onDismissAll: () -> Unit,
    onConfirmWarn: (WarnTarget, String) -> Unit,
    onConfirmSuspend: (SuspendTarget, String) -> Unit,
    onConfirmUnsuspend: (UnsuspendTarget) -> Unit,
    onConfirmUnbanPhone: (UnbanPhoneTarget) -> Unit = {}
) {
    if (warnTarget != null) {
        val defaultWarning = stringResource(R.string.owner_warn_default_message)
        var warningMessage by remember(warnTarget) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!isBusy) onDismissAll() },
            title = { Text(stringResource(R.string.owner_warn_dialog_title, warnTarget.displayName)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.owner_warn_dialog_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = warningMessage,
                        onValueChange = { if (it.length <= 240) warningMessage = it },
                        label = { Text(stringResource(R.string.owner_warn_input_hint)) },
                        placeholder = {
                            Text(
                                text = defaultWarning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingIcon = if (warningMessage.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { warningMessage = "" },
                                    modifier = Modifier.testTag("owner_warn_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        supportingText = { Text("${warningMessage.length}/240") },
                        minLines = 3,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_warn_message_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmWarn(warnTarget, warningMessage) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("owner_warn_confirm_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.owner_warn_send_btn))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAll, enabled = !isBusy) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (suspendTarget != null) {
        val defaultReason = stringResource(R.string.owner_suspend_default_reason)
        var suspendReason by remember(suspendTarget) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!isBusy) onDismissAll() },
            title = { Text(stringResource(R.string.owner_suspend_dialog_title, suspendTarget.displayName)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(
                            R.string.owner_suspend_dialog_desc,
                            suspendTarget.displayName,
                            suspendTarget.maskedPhone
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = suspendReason,
                        onValueChange = { if (it.length <= 240) suspendReason = it },
                        label = { Text(stringResource(R.string.owner_suspend_reason_hint)) },
                        placeholder = {
                            Text(
                                text = defaultReason,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingIcon = if (suspendReason.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { suspendReason = "" },
                                    modifier = Modifier.testTag("owner_suspend_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        supportingText = { Text("${suspendReason.length}/240") },
                        minLines = 3,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_suspend_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmSuspend(suspendTarget, suspendReason) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("owner_suspend_confirm_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        Text(stringResource(R.string.owner_suspend_confirm_btn))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAll, enabled = !isBusy) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (unsuspendTarget != null) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) onDismissAll() },
            title = { Text(stringResource(R.string.owner_unsuspend_dialog_title, unsuspendTarget.displayName)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.owner_unsuspend_dialog_desc,
                        unsuspendTarget.displayName,
                        unsuspendTarget.maskedPhone
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmUnsuspend(unsuspendTarget) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("owner_unsuspend_confirm_button")
                ) {
                    Text(stringResource(R.string.owner_unsuspend_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAll, enabled = !isBusy) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (unbanPhoneTarget != null) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) onDismissAll() },
            title = { Text(stringResource(R.string.owner_unban_phone_dialog_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.owner_unban_phone_dialog_desc,
                        unbanPhoneTarget.maskedPhone
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmUnbanPhone(unbanPhoneTarget) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("owner_unban_phone_confirm_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.owner_unban_phone_btn))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAll, enabled = !isBusy) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
