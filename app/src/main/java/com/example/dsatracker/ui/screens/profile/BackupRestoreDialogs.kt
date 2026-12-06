package com.example.dsatracker.ui.screens.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.AccountIdentityMatch
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.RestoreMode
import com.example.dsatracker.ui.components.KeyValueRow
import com.example.dsatracker.ui.components.StatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun CreateBackupConfirmDialog(
    includeDateOfBirth: Boolean,
    hasDateOfBirth: Boolean,
    isPreparing: Boolean,
    onToggleIncludeDob: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onProceed: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isPreparing) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.backup_dialog_create_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_dialog_create_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.backup_unencrypted_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                if (hasDateOfBirth) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !isPreparing) {
                                onToggleIncludeDob(!includeDateOfBirth)
                            }
                            .testTag("backup_include_dob_row"),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = includeDateOfBirth,
                            onCheckedChange = if (isPreparing) null else onToggleIncludeDob,
                            modifier = Modifier.testTag("backup_include_dob_checkbox"),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.backup_dialog_include_dob_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.backup_dialog_include_dob_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onProceed,
                enabled = !isPreparing,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("backup_confirm_export_button"),
            ) {
                if (isPreparing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.backup_dialog_preparing))
                } else {
                    Text(stringResource(R.string.backup_dialog_choose_location))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isPreparing,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun RestorePreviewDialog(
    preview: BackupRestorePreview,
    onDismiss: () -> Unit,
    onSelectMode: (RestoreMode) -> Unit,
) {
    val createdDateFormatted = remember(preview.backupCreatedAtMillis) {
        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
            .format(Date(preview.backupCreatedAtMillis))
    }

    val matchLabel = when (preview.accountIdentityMatch) {
        AccountIdentityMatch.EXACT_CLOUD_MATCH -> stringResource(R.string.restore_match_verified)
        AccountIdentityMatch.LOCAL_USERNAME_MATCH -> stringResource(R.string.restore_match_local_verified)
        AccountIdentityMatch.CLOUD_SESSION_EXPIRED -> stringResource(R.string.restore_match_expired)
        AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH -> stringResource(R.string.restore_match_mismatch)
    }

    val currentAccountLabel = if (!preview.currentAccountEmail.isNullOrBlank()) {
        "@${preview.currentAccountUsername} (${preview.currentAccountEmail})"
    } else {
        "@${preview.currentAccountUsername}"
    }

    val skippedTotal = preview.unmatchedProblemCount + preview.invalidRecordCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.restore_preview_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                StatusPill(
                    text = matchLabel,
                    isAccent = preview.canProceedWithRestore,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("restore_preview_content"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_created),
                    value = createdDateFormatted,
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_backup_user),
                    value = "@${preview.backupUsername}",
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_current_user),
                    value = currentAccountLabel,
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_identity_match),
                    value = matchLabel,
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_total_records),
                    value = preview.totalProgressRecords.toString(),
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_matched),
                    value = preview.matchedProblemCount.toString(),
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_unmatched),
                    value = preview.unmatchedProblemCount.toString(),
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.restore_preview_invalid),
                    value = preview.invalidRecordCount.toString(),
                    showDivider = false,
                )

                Spacer(modifier = Modifier.height(4.dp))

                val isErrorWarning = !preview.canProceedWithRestore
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isErrorWarning) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isErrorWarning) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val primaryWarning = when (preview.accountIdentityMatch) {
                            AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH ->
                                stringResource(R.string.restore_warning_mismatch)
                            AccountIdentityMatch.CLOUD_SESSION_EXPIRED ->
                                stringResource(R.string.restore_warning_session_expired)
                            else -> stringResource(R.string.restore_warning_general)
                        }
                        Text(
                            text = primaryWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorWarning) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                        if (preview.canProceedWithRestore && skippedTotal > 0) {
                            Text(
                                text = stringResource(R.string.restore_warning_skipped_records, skippedTotal),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                if (preview.canProceedWithRestore) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = { onSelectMode(RestoreMode.MERGE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("restore_choose_merge_button"),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(stringResource(R.string.restore_action_merge))
                    }

                    OutlinedButton(
                        onClick = { onSelectMode(RestoreMode.REPLACE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("restore_choose_replace_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.restore_action_replace))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun ConfirmRestoreModeDialog(
    preview: BackupRestorePreview,
    mode: RestoreMode,
    isRestoring: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val isReplace = mode == RestoreMode.REPLACE

    AlertDialog(
        onDismissRequest = { if (!isRestoring) onDismiss() },
        title = {
            Text(
                text = stringResource(
                    if (isReplace) R.string.restore_confirm_replace_title
                    else R.string.restore_confirm_merge_title,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isReplace) {
                        stringResource(
                            R.string.restore_confirm_replace_body,
                            preview.currentAccountUsername,
                            preview.matchedProblemCount,
                        )
                    } else {
                        stringResource(R.string.restore_confirm_merge_body)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (isReplace && preview.matchedProblemCount == 0) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.restore_confirm_replace_empty_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isRestoring,
                colors = if (isReplace) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(
                        if (isReplace) "restore_confirm_replace_button"
                        else "restore_confirm_merge_button",
                    ),
            ) {
                if (isRestoring) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = if (isReplace) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.restore_in_progress))
                } else {
                    Text(
                        stringResource(
                            if (isReplace) R.string.restore_action_confirm_replace
                            else R.string.restore_action_confirm_merge,
                        ),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRestoring,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
