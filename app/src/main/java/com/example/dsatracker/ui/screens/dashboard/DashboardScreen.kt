package com.example.dsatracker.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.domain.model.ActivityConsistencySummary
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.ProgressPercentageFormatter
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.ui.components.ActivityHeatmapCard
import com.example.dsatracker.ui.components.AppUpdateBanner
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.KeyValueRow
import com.example.dsatracker.ui.components.SectionHeader
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.SyncStatusBadge
import com.example.dsatracker.ui.components.SyncStatusCard
import com.example.dsatracker.ui.components.openTrustedReleaseUrl
import com.example.dsatracker.ui.screens.progress.PlatformProgressCard
import com.example.dsatracker.ui.theme.MetricNumberStyle

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (val state = uiState) {
            is DashboardUiState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    strokeWidth = 2.5.dp,
                )
            }

            is DashboardUiState.NoProfile -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_progress_empty_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is DashboardUiState.Content -> {
                val context = LocalContext.current
                DashboardContent(
                    user = state.user,
                    summary = state.summary,
                    platformProgress = state.platformProgress,
                    activityConsistency = state.activityConsistency,
                    syncStatus = state.syncStatus,
                    installedVersion = state.installedVersion,
                    availableUpdate = state.availableUpdate,
                    onDownloadUpdate = { release ->
                        openTrustedReleaseUrl(context, release.primaryOpenUrl)
                    },
                    onDismissUpdate = viewModel::dismissAvailableUpdate,
                    onSyncNow = viewModel::triggerManualSync,
                    onReapplySupersededEdits = viewModel::reapplySupersededOfflineEdits,
                    onDiscardSupersededEdits = viewModel::discardSupersededOfflineEdits,
                )
            }
        }
    }
}

@Composable
private fun DashboardContent(
    user: UserProfile,
    summary: DashboardSummary,
    platformProgress: List<PlatformProgressItem>,
    activityConsistency: ActivityConsistencySummary,
    syncStatus: SyncStatusSnapshot,
    installedVersion: String,
    availableUpdate: AppReleaseInfo?,
    onDownloadUpdate: (AppReleaseInfo) -> Unit,
    onDismissUpdate: (String) -> Unit,
    onSyncNow: () -> Unit,
    onReapplySupersededEdits: () -> Unit,
    onDiscardSupersededEdits: () -> Unit,
) {
    val isInitialized = summary.isRoadmapInitialized
    val showCloudSync = user.isCloudLinked && syncStatus.status != SyncStatus.LOCAL_ONLY

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dashboard_greeting_prefix),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = user.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("dashboard_user_name"),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                if (showCloudSync) {
                    SyncStatusBadge(
                        snapshot = syncStatus,
                        modifier = Modifier.testTag("dashboard_sync_badge"),
                    )
                } else {
                    StatusPill(
                        text = stringResource(R.string.dashboard_workspace_badge),
                        isAccent = true,
                    )
                }
            }
        }

        if (availableUpdate != null) {
            item(key = "app_update_banner") {
                AppUpdateBanner(
                    installedVersion = installedVersion,
                    release = availableUpdate,
                    onDownloadClick = { onDownloadUpdate(availableUpdate) },
                    onDismiss = { onDismissUpdate(availableUpdate.versionTag) },
                )
            }
        }

        if (showCloudSync) {
            item(key = "cloud_sync_status") {
                SyncStatusCard(
                    snapshot = syncStatus,
                    onSyncNow = onSyncNow,
                    buttonTestTag = "dashboard_sync_now_button",
                    modifier = Modifier.testTag("dashboard_sync_card"),
                    onReapplySupersededEdits = onReapplySupersededEdits,
                    onDiscardSupersededEdits = onDiscardSupersededEdits,
                )
            }
        }

        item(key = "overall_progress") {
            DsaCard(
                modifier = Modifier.testTag("overall_progress_card"),
                contentPadding = 20.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_overall_progress),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusPill(
                        text = if (isInitialized) {
                            ProgressPercentageFormatter.format(summary.completionFraction * 100.0)
                        } else {
                            stringResource(R.string.dashboard_status_not_initialized)
                        },
                        isAccent = summary.solvedProblems > 0,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                LinearProgressIndicator(
                    progress = { if (isInitialized) summary.completionFraction else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (isInitialized) {
                        stringResource(R.string.dashboard_progress_ready_message)
                    } else {
                        stringResource(R.string.dashboard_progress_empty_message)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "metrics_row_primary") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricStatCard(
                    title = stringResource(R.string.metric_total_problems),
                    value = if (isInitialized) summary.totalProblems.toString() else stringResource(R.string.metric_placeholder_value),
                    caption = if (isInitialized) {
                        stringResource(R.string.metric_caption_loaded)
                    } else {
                        stringResource(R.string.metric_caption_awaiting)
                    },
                    icon = Icons.Outlined.FolderCopy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("metric_total_problems_card"),
                )
                MetricStatCard(
                    title = stringResource(R.string.metric_solved_problems),
                    value = if (isInitialized) summary.solvedProblems.toString() else stringResource(R.string.metric_placeholder_value),
                    caption = if (isInitialized && summary.solvedProblems > 0) {
                        stringResource(R.string.metric_caption_marked_done)
                    } else {
                        stringResource(R.string.metric_caption_no_entries)
                    },
                    icon = Icons.Outlined.CheckCircle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("metric_solved_problems_card"),
                )
            }
        }

        item(key = "metrics_row_remaining") {
            DsaCard(
                modifier = Modifier.testTag("metric_remaining_problems_card"),
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HourglassEmpty,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.metric_remaining_problems),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (isInitialized) {
                                    stringResource(R.string.metric_caption_remaining)
                                } else {
                                    stringResource(R.string.metric_caption_pending)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = if (isInitialized) summary.remainingProblems.toString() else stringResource(R.string.metric_placeholder_value),
                        style = MetricNumberStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (isInitialized) {
            item(key = "dashboard_activity_heatmap") {
                ActivityHeatmapCard(summary = activityConsistency)
            }
        }

        if (isInitialized && platformProgress.isNotEmpty()) {
            item(key = "dashboard_platform_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(
                    title = stringResource(R.string.progress_section_platform_progress),
                    trailing = {
                        StatusPill(
                            text = stringResource(
                                R.string.progress_platform_count_pill,
                                platformProgress.size,
                            ),
                        )
                    },
                )
            }

            item(key = "dashboard_platform_card") {
                PlatformProgressCard(platforms = platformProgress)
            }
        }

        item(key = "continue_learning_header") {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(title = stringResource(R.string.section_continue_learning))
        }

        item(key = "continue_learning_card") {
            DsaCard(
                modifier = Modifier.testTag("continue_learning_card"),
                contentPadding = 20.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isInitialized) {
                                stringResource(R.string.continue_ready_title)
                            } else {
                                stringResource(R.string.continue_empty_title)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (isInitialized) {
                        stringResource(R.string.continue_ready_description)
                    } else {
                        stringResource(R.string.continue_empty_description)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                KeyValueRow(
                    label = stringResource(R.string.status_collection_label),
                    value = if (isInitialized) {
                        stringResource(R.string.status_collection_loaded_value, summary.totalProblems)
                    } else {
                        stringResource(R.string.status_collection_value)
                    },
                    showDivider = true,
                )
                KeyValueRow(
                    label = stringResource(R.string.status_storage_label),
                    value = stringResource(R.string.status_storage_value),
                    showDivider = false,
                )
            }
        }
    }
}

@Composable
private fun MetricStatCard(
    title: String,
    value: String,
    caption: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    DsaCard(
        modifier = modifier,
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = value,
            style = MetricNumberStyle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
