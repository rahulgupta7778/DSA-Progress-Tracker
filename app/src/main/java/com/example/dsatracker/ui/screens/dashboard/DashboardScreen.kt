package com.example.dsatracker.ui.screens.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.domain.model.ActivityConsistencySummary
import com.example.dsatracker.domain.model.CompletionMilestone
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.MilestoneKind
import com.example.dsatracker.domain.model.PlatformIdentifier
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.ProgressPercentageFormatter
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.UpNextProblem
import com.example.dsatracker.domain.model.UpNextReason
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.ui.components.ActivityHeatmapCard
import com.example.dsatracker.ui.components.AppUpdateBanner
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.SectionHeader
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.SyncStatusBadge
import com.example.dsatracker.ui.components.SyncStatusCard
import com.example.dsatracker.ui.components.openTrustedReleaseUrl
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.components.rememberAnimatedInt
import com.example.dsatracker.ui.components.rememberAnimatedProgress
import com.example.dsatracker.ui.components.staggeredEntrance
import com.example.dsatracker.ui.screens.progress.PlatformProgressCard
import com.example.dsatracker.ui.screens.roadmap.DifficultyBadge
import com.example.dsatracker.ui.screens.roadmap.ExternalLinkLauncher
import com.example.dsatracker.ui.screens.roadmap.PlatformBadge
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import com.example.dsatracker.ui.theme.MetricNumberStyle
import com.example.dsatracker.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    onOpenProblemDetail: ((Long) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var activeMilestone by remember { mutableStateOf<CompletionMilestone?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.celebrations.collect { milestone ->
            activeMilestone = milestone
        }
    }

    LaunchedEffect(activeMilestone) {
        val current = activeMilestone ?: return@LaunchedEffect
        val displayDuration = if (current.kind == MilestoneKind.PROBLEM) 3_000L else 4_800L
        delay(displayDuration)
        if (activeMilestone == current) {
            activeMilestone = null
        }
    }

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
                val haptics = LocalHapticFeedback.current
                DashboardContent(
                    user = state.user,
                    summary = state.summary,
                    platformProgress = state.platformProgress,
                    activityConsistency = state.activityConsistency,
                    syncStatus = state.syncStatus,
                    installedVersion = state.installedVersion,
                    availableUpdate = state.availableUpdate,
                    upNextProblem = state.upNextProblem,
                    onDownloadUpdate = { release ->
                        openTrustedReleaseUrl(context, release.primaryOpenUrl)
                    },
                    onDismissUpdate = viewModel::dismissAvailableUpdate,
                    onSyncNow = viewModel::triggerManualSync,
                    onReapplySupersededEdits = viewModel::reapplySupersededOfflineEdits,
                    onDiscardSupersededEdits = viewModel::discardSupersededOfflineEdits,
                    onOpenProblemUrl = { url ->
                        ExternalLinkLauncher.openProblemUrl(context, url)
                    },
                    onMarkUpNextDone = { problem ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.markUpNextDone(problem)
                    },
                    onOpenProblemDetail = onOpenProblemDetail,
                )
            }
        }

        AnimatedVisibility(
            visible = activeMilestone != null,
            enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 520.dp),
        ) {
            activeMilestone?.let { milestone ->
                MilestoneCelebrationBanner(
                    milestone = milestone,
                    onDismiss = { activeMilestone = null },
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
    upNextProblem: UpNextProblem?,
    onDownloadUpdate: (AppReleaseInfo) -> Unit,
    onDismissUpdate: (String) -> Unit,
    onSyncNow: () -> Unit,
    onReapplySupersededEdits: () -> Unit,
    onDiscardSupersededEdits: () -> Unit,
    onOpenProblemUrl: (String) -> Unit,
    onMarkUpNextDone: (MasterProblem) -> Unit,
    onOpenProblemDetail: ((Long) -> Unit)?,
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
            HeroProgressCard(
                summary = summary,
                currentStreakDays = activityConsistency.currentStreakDays,
                modifier = Modifier.staggeredEntrance(index = 0, key = "dash_hero"),
            )
        }

        if (isInitialized && upNextProblem != null) {
            item(key = "up_next_focus") {
                AnimatedContent(
                    targetState = upNextProblem,
                    contentKey = { it.problem.problemId },
                    transitionSpec = {
                        (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 6 })
                            .togetherWith(
                                fadeOut(tween(160)) +
                                    slideOutHorizontally(tween(200)) { -it / 8 },
                            )
                    },
                    modifier = Modifier.staggeredEntrance(index = 1, key = "dash_up_next"),
                    label = "up_next_problem_transition",
                ) { targetUpNext ->
                    UpNextFocusCard(
                        upNext = targetUpNext,
                        onOpenUrl = onOpenProblemUrl,
                        onMarkDone = { onMarkUpNextDone(targetUpNext.problem) },
                        onCardClick = onOpenProblemDetail?.let { openDetail ->
                            { openDetail(targetUpNext.problem.problemId) }
                        },
                    )
                }
            }
        } else if (isInitialized && summary.totalProblems > 0 && summary.remainingProblems == 0) {
            item(key = "up_next_all_done") {
                AllCaughtUpCard()
            }
        }

        item(key = "metrics_row_primary") {
            val animatedTotal = rememberAnimatedInt(if (isInitialized) summary.totalProblems else 0)
            val animatedSolved = rememberAnimatedInt(if (isInitialized) summary.solvedProblems else 0)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggeredEntrance(index = 2, key = "dash_metrics_primary"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricStatCard(
                    title = stringResource(R.string.metric_total_problems),
                    value = if (isInitialized) animatedTotal.toString() else stringResource(R.string.metric_placeholder_value),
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
                    value = if (isInitialized) animatedSolved.toString() else stringResource(R.string.metric_placeholder_value),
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
            val animatedRemaining = rememberAnimatedInt(if (isInitialized) summary.remainingProblems else 0)
            DsaCard(
                modifier = Modifier
                    .staggeredEntrance(index = 3, key = "dash_metrics_remaining")
                    .testTag("metric_remaining_problems_card"),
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
                        text = if (isInitialized) animatedRemaining.toString() else stringResource(R.string.metric_placeholder_value),
                        style = MetricNumberStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (isInitialized) {
            item(key = "dashboard_activity_heatmap") {
                ActivityHeatmapCard(
                    summary = activityConsistency,
                    modifier = Modifier.staggeredEntrance(index = 4, key = "dash_heatmap"),
                )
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
    }
}

@Composable
private fun HeroProgressCard(
    summary: DashboardSummary,
    currentStreakDays: Int,
    modifier: Modifier = Modifier,
) {
    val isInitialized = summary.isRoadmapInitialized
    val statusColors = LocalDsaStatusColors.current
    val targetFraction = if (isInitialized) summary.completionFraction else 0f
    val animatedFraction = rememberAnimatedProgress(
        targetFraction = targetFraction,
        durationMillis = 750,
    )
    val animatedSolved = rememberAnimatedInt(if (isInitialized) summary.solvedProblems else 0)
    val animatedRemaining = rememberAnimatedInt(if (isInitialized) summary.remainingProblems else 0)
    val animatedStreak = rememberAnimatedInt(currentStreakDays)
    val percentLabel = if (isInitialized) {
        ProgressPercentageFormatter.format(animatedFraction * 100.0)
    } else {
        stringResource(R.string.metric_placeholder_value)
    }
    val ringDescription = stringResource(
        R.string.cd_overall_completion_ring,
        if (isInitialized) {
            ProgressPercentageFormatter.format(summary.completionFraction * 100.0)
        } else {
            stringResource(R.string.metric_placeholder_value)
        },
    )

    val heroGradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            MaterialTheme.colorScheme.surface,
        ),
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("overall_progress_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroGradient)
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .semantics { contentDescription = ringDescription },
                contentAlignment = Alignment.Center,
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                val primaryColor = MaterialTheme.colorScheme.primary
                val accentCyan = statusColors.accentCyan
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 10.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset(
                        x = (size.width - diameter) / 2f,
                        y = (size.height - diameter) / 2f,
                    )
                    val arcSize = Size(diameter, diameter)

                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )

                    if (animatedFraction > 0.001f) {
                        val sweep = (animatedFraction * 360f).coerceIn(2f, 360f)
                        drawArc(
                            brush = Brush.linearGradient(
                                colors = listOf(primaryColor, accentCyan),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height),
                            ),
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = percentLabel,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.dashboard_hero_done_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.dashboard_overall_progress),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                Text(
                    text = if (isInitialized) {
                        stringResource(
                            R.string.dashboard_hero_solved_ratio,
                            animatedSolved,
                            summary.totalProblems,
                        )
                    } else {
                        stringResource(R.string.dashboard_status_not_initialized)
                    },
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (isInitialized) {
                    Text(
                        text = stringResource(
                            R.string.dashboard_hero_remaining_count,
                            animatedRemaining,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                val hasActiveStreak = currentStreakDays > 0
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (hasActiveStreak) {
                        statusColors.triedContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.testTag("hero_streak_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocalFireDepartment,
                            contentDescription = null,
                            tint = if (hasActiveStreak) {
                                statusColors.onTriedContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (hasActiveStreak) {
                                stringResource(R.string.dashboard_streak_days, animatedStreak)
                            } else {
                                stringResource(R.string.dashboard_streak_ready)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (hasActiveStreak) {
                                statusColors.onTriedContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpNextFocusCard(
    upNext: UpNextProblem,
    onOpenUrl: (String) -> Unit,
    onMarkDone: () -> Unit,
    onCardClick: (() -> Unit)?,
) {
    val problem = upNext.problem
    val statusColors = LocalDsaStatusColors.current
    val validUrl = problem.problemUrl?.takeIf { PlatformIdentifier.isValidHttpUrl(it) }
    val isRevisitReason = upNext.reason == UpNextReason.REVISIT
    val serialLabel = if (problem.subSerialNo.isNotBlank()) {
        stringResource(R.string.roadmap_serial_with_sub, problem.serialNo, problem.subSerialNo)
    } else {
        stringResource(R.string.roadmap_serial_only, problem.serialNo)
    }
    val topicSubtitle = if (problem.subtopic.isNotBlank()) {
        "${problem.topic} · ${problem.subtopic}"
    } else {
        problem.topic
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onCardClick != null) {
                    Modifier.clickable(onClick = onCardClick)
                } else {
                    Modifier
                },
            )
            .testTag("up_next_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = stringResource(R.string.up_next_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isRevisitReason) {
                        statusColors.triedContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isRevisitReason) {
                                R.string.up_next_reason_revisit
                            } else {
                                R.string.up_next_reason_roadmap
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRevisitReason) {
                            statusColors.onTriedContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "$serialLabel · ${problem.phase}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = problem.problemName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("up_next_problem_name"),
                )
                Text(
                    text = topicSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlatformBadge(platform = problem.platform)
                DifficultyBadge(difficulty = problem.difficulty)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (validUrl != null) {
                    OutlinedButton(
                        onClick = { onOpenUrl(validUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("up_next_open_button"),
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.roadmap_action_open_problem),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                val markDoneInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onMarkDone,
                    interactionSource = markDoneInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .pressSpringScale(markDoneInteraction, pressedScale = 0.96f)
                        .testTag("up_next_mark_done_button"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.up_next_action_mark_done),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AllCaughtUpCard() {
    val statusColors = LocalDsaStatusColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("up_next_all_done_card"),
        shape = MaterialTheme.shapes.medium,
        color = statusColors.doneContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, statusColors.onDoneContainer.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.EmojiEvents,
                contentDescription = null,
                tint = statusColors.onDoneContainer,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.up_next_all_done_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = statusColors.onDoneContainer,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.up_next_all_done_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColors.onDoneContainer.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
private fun MilestoneCelebrationBanner(
    milestone: CompletionMilestone,
    onDismiss: () -> Unit,
) {
    val statusColors = LocalDsaStatusColors.current
    val isMajor = milestone.kind != MilestoneKind.PROBLEM
    val containerColor = if (isMajor) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isMajor) {
        MaterialTheme.colorScheme.primary
    } else {
        statusColors.onDoneContainer
    }
    val iconContainer = if (isMajor) {
        MaterialTheme.colorScheme.primary
    } else {
        statusColors.doneContainer
    }
    val iconTint = if (isMajor) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        statusColors.onDoneContainer
    }
    val iconVector = when (milestone.kind) {
        MilestoneKind.ROADMAP, MilestoneKind.PHASE -> Icons.Outlined.EmojiEvents
        MilestoneKind.TOPIC -> Icons.Outlined.AutoAwesome
        MilestoneKind.PROBLEM -> Icons.Outlined.CheckCircle
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("celebration_banner"),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.2.dp, borderColor),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = milestone.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isMajor) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    text = milestone.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isMajor) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_dismiss_celebration),
                    tint = if (isMajor) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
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
