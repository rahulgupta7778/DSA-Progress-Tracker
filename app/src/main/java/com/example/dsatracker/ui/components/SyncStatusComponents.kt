package com.example.dsatracker.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class SyncVisualSpec(
    val labelResId: Int,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)

@Composable
private fun syncVisualSpecFor(status: SyncStatus): SyncVisualSpec {
    val scheme = MaterialTheme.colorScheme
    return when (status) {
        SyncStatus.SYNCED -> SyncVisualSpec(
            labelResId = R.string.sync_status_synced,
            icon = Icons.Outlined.CloudDone,
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
        )

        SyncStatus.SYNCING -> SyncVisualSpec(
            labelResId = R.string.sync_status_syncing,
            icon = Icons.Outlined.Sync,
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
        )

        SyncStatus.PENDING_CHANGES -> SyncVisualSpec(
            labelResId = R.string.sync_status_pending,
            icon = Icons.Outlined.CloudQueue,
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
        )

        SyncStatus.OFFLINE -> SyncVisualSpec(
            labelResId = R.string.sync_status_offline,
            icon = Icons.Outlined.CloudOff,
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurfaceVariant,
        )

        SyncStatus.SYNC_FAILED -> SyncVisualSpec(
            labelResId = R.string.sync_status_failed,
            icon = Icons.Outlined.ErrorOutline,
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
        )

        SyncStatus.LOCAL_ONLY -> SyncVisualSpec(
            labelResId = R.string.dashboard_workspace_badge,
            icon = Icons.Outlined.CloudOff,
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurfaceVariant,
        )
    }
}

/**
 * Compact header pill showing the active cloud synchronization state.
 */
@Composable
fun SyncStatusBadge(
    snapshot: SyncStatusSnapshot,
    modifier: Modifier = Modifier,
) {
    val spec = syncVisualSpecFor(snapshot.status)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(spec.containerColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (snapshot.status == SyncStatus.SYNCING) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.75.dp,
                color = spec.contentColor,
            )
        } else {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.contentColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = stringResource(spec.labelResId),
            style = MaterialTheme.typography.labelSmall,
            color = spec.contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Minimal bordered synchronization status card with live state, pending change count,
 * last server-confirmed sync timestamp, and manual "Sync Now" trigger.
 */
@Composable
fun SyncStatusCard(
    snapshot: SyncStatusSnapshot,
    onSyncNow: () -> Unit,
    buttonTestTag: String,
    modifier: Modifier = Modifier,
    onReapplySupersededEdits: (() -> Unit)? = null,
    onDiscardSupersededEdits: (() -> Unit)? = null,
) {
    val spec = syncVisualSpecFor(snapshot.status)
    val isSyncing = snapshot.status == SyncStatus.SYNCING
    val formattedLastSync = remember(snapshot.lastSyncedAtMillis) {
        snapshot.lastSyncedAtMillis?.let { formatSyncTimestamp(it) }
    }

    DsaCard(
        modifier = modifier,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(spec.containerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = spec.contentColor,
                        )
                    } else {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = null,
                            tint = spec.contentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(spec.labelResId),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (snapshot.pendingCount > 0) {
                            StatusPill(
                                text = stringResource(R.string.sync_pending_count, snapshot.pendingCount),
                                isAccent = snapshot.status != SyncStatus.OFFLINE,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    val subtitleText = when {
                        snapshot.status == SyncStatus.SYNC_FAILED && !snapshot.errorMessage.isNullOrBlank() ->
                            snapshot.errorMessage
                        snapshot.status == SyncStatus.OFFLINE ->
                            stringResource(R.string.sync_offline_helper)
                        formattedLastSync != null ->
                            stringResource(R.string.sync_last_synced_at, formattedLastSync)
                        else ->
                            stringResource(R.string.sync_not_synced_yet)
                    }

                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (snapshot.status == SyncStatus.SYNC_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            OutlinedButton(
                onClick = onSyncNow,
                enabled = !isSyncing,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(buttonTestTag),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Sync,
                    contentDescription = stringResource(R.string.cd_sync_now),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.sync_action_now),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }

        if (snapshot.supersededOfflineEditCount > 0 &&
            (onReapplySupersededEdits != null || onDiscardSupersededEdits != null)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("superseded_edits_recovery_banner"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.sync_superseded_title,
                        snapshot.supersededOfflineEditCount,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.sync_superseded_body,
                        snapshot.supersededOfflineEditCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onReapplySupersededEdits != null) {
                        Button(
                            onClick = onReapplySupersededEdits,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reapply_superseded_edits_button"),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(text = stringResource(R.string.sync_superseded_action_reapply))
                        }
                    }
                    if (onDiscardSupersededEdits != null) {
                        TextButton(
                            onClick = onDiscardSupersededEdits,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("discard_superseded_edits_button"),
                        ) {
                            Text(text = stringResource(R.string.sync_superseded_action_discard))
                        }
                    }
                }
            }
        }
    }
}

private fun formatSyncTimestamp(epochMillis: Long): String {
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
