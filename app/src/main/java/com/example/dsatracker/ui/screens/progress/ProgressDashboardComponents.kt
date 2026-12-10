package com.example.dsatracker.ui.screens.progress

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PhaseProgressItem
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.ProgressPercentageFormatter
import com.example.dsatracker.domain.model.RevisitCountItem
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.StatusCountItem
import com.example.dsatracker.domain.model.TopicProgressItem
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.SmoothAnimatedProgressBar
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.components.rememberAnimatedInt
import com.example.dsatracker.ui.components.rememberAnimatedProgress
import com.example.dsatracker.ui.screens.roadmap.PlatformBadge
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import com.example.dsatracker.ui.theme.MetricNumberStyle
import com.example.dsatracker.ui.theme.MonoFontFamily

@Composable
fun OverallProgressCard(
    analytics: ProgressDashboardAnalytics,
    modifier: Modifier = Modifier,
) {
    val targetFraction = analytics.completionFraction.coerceIn(0f, 1f)
    val animatedFraction = rememberAnimatedProgress(
        targetFraction = targetFraction,
        durationMillis = 720,
    )
    val percentageLabel = if (animatedFraction == targetFraction) {
        ProgressPercentageFormatter.format(analytics.completionPercentage)
    } else {
        ProgressPercentageFormatter.format((animatedFraction * 100f).toDouble())
    }
    val animatedTotal = rememberAnimatedInt(analytics.totalProblems)
    val animatedCompleted = rememberAnimatedInt(analytics.completedProblems)
    val animatedRemaining = rememberAnimatedInt(analytics.remainingProblems)
    val statusColors = LocalDsaStatusColors.current

    DsaCard(
        modifier = modifier.testTag("progress_overall_card"),
        contentPadding = 20.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.progress_section_overall),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StatusPill(
                text = stringResource(
                    R.string.progress_overall_fraction_label,
                    animatedCompleted,
                    animatedTotal,
                ),
                isAccent = analytics.completedProblems > 0,
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompletionRingIndicator(
                fraction = animatedFraction,
                percentageText = percentageLabel,
            )

            Spacer(modifier = Modifier.width(20.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = percentageLabel,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = MonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("progress_overall_percentage"),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.progress_overall_completion_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OverallMetricColumn(
                label = stringResource(R.string.progress_metric_total),
                value = animatedTotal.toString(),
                valueColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .testTag("progress_metric_total"),
            )
            OverallMetricColumn(
                label = stringResource(R.string.progress_metric_completed),
                value = animatedCompleted.toString(),
                valueColor = if (analytics.completedProblems > 0) {
                    statusColors.onDoneContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("progress_metric_completed"),
            )
            OverallMetricColumn(
                label = stringResource(R.string.progress_metric_remaining),
                value = animatedRemaining.toString(),
                valueColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .testTag("progress_metric_remaining"),
            )
        }

        if (analytics.completedProblems == 0) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.progress_zero_state_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("progress_zero_state_note"),
            )
        }
    }
}

@Composable
private fun CompletionRingIndicator(
    fraction: Float,
    percentageText: String,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary
    val ringDescription = stringResource(R.string.cd_overall_completion_ring, percentageText)

    Box(
        modifier = modifier
            .size(72.dp)
            .semantics { contentDescription = ringDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            val clamped = fraction.coerceIn(0f, 1f)
            if (clamped > 0f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * clamped,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
    }
}

@Composable
private fun OverallMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MetricNumberStyle,
            color = valueColor,
            maxLines = 1,
        )
    }
}

@Composable
fun StatusDistributionCard(
    distribution: List<StatusCountItem>,
    totalProblems: Int,
    modifier: Modifier = Modifier,
) {
    DsaCard(
        modifier = modifier.testTag("progress_status_distribution_card"),
        contentPadding = 18.dp,
    ) {
        val segmentColors = distribution.map { item ->
            item to statusIndicatorColor(item.status)
        }
        val trackColor = MaterialTheme.colorScheme.surfaceVariant
        val barReveal = rememberAnimatedProgress(
            targetFraction = 1f,
            durationMillis = 660,
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
        ) {
            drawRoundRect(
                color = trackColor,
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            )
            if (totalProblems > 0) {
                var currentX = 0f
                val revealedWidth = size.width * barReveal
                for ((item, color) in segmentColors) {
                    if (item.count <= 0) continue
                    val segmentWidth = (item.count.toFloat() / totalProblems.toFloat()) * revealedWidth
                    drawRect(
                        color = color,
                        topLeft = Offset(currentX, 0f),
                        size = Size(segmentWidth, size.height),
                    )
                    currentX += segmentWidth
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            distribution.forEachIndexed { index, item ->
                val dotColor = statusIndicatorColor(item.status)
                val animatedCount = rememberAnimatedInt(item.count)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress_status_row_${item.status.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = item.status.displayLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = animatedCount.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SmoothAnimatedProgressBar(
                        targetFraction = item.fraction,
                        height = 4.dp,
                        color = dotColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        delayMillis = index * 45,
                    )
                }
            }
        }
    }
}

@Composable
fun PlatformProgressCard(
    platforms: List<PlatformProgressItem>,
    modifier: Modifier = Modifier,
) {
    DsaCard(
        modifier = modifier.testTag("progress_platform_card"),
        contentPadding = 18.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            platforms.forEachIndexed { index, item ->
                val percentageLabel = ProgressPercentageFormatter.format(item.completionPercentage)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("progress_platform_row_${item.platformName.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlatformBadge(platform = item.platformName)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(
                                R.string.progress_platform_solved_fraction,
                                item.completedProblems,
                                item.totalProblems,
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = percentageLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.completedProblems > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SmoothAnimatedProgressBar(
                        targetFraction = item.completionFraction,
                        height = 5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        delayMillis = index * 40,
                    )
                }
                if (index < platforms.lastIndex) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun PhaseProgressCard(
    phase: PhaseProgressItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val percentageLabel = ProgressPercentageFormatter.format(phase.completionPercentage)
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .pressSpringScale(interactionSource, pressedScale = 0.985f)
            .testTag("progress_phase_card_${phase.phaseIndex}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            if (phase.completedProblems > 0) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = phase.phaseIndex.toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                        ),
                        color = if (phase.completedProblems > 0) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = phase.phaseName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Spacer(modifier = Modifier.width(10.dp))

                StatusPill(
                    text = percentageLabel,
                    isAccent = phase.completedProblems > 0,
                )

                Spacer(modifier = Modifier.width(4.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_open_phase, phase.phaseName),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            SmoothAnimatedProgressBar(
                targetFraction = phase.completionFraction,
                height = 6.dp,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(
                    R.string.progress_phase_stats_row,
                    phase.completedProblems,
                    phase.remainingProblems,
                    phase.totalProblems,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TopicProgressExpandableCard(
    topics: List<TopicProgressItem>,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenTopic: (phaseName: String, topicName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val topicsWithCompletions = topics.count { it.completedProblems > 0 }
    val summaryText = if (topicsWithCompletions > 0) {
        stringResource(R.string.progress_topic_count_summary, topics.size, topicsWithCompletions)
    } else {
        stringResource(R.string.progress_topic_all_zero_summary, topics.size)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("progress_topics_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("progress_topics_toggle"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.progress_section_topic_progress),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = if (isExpanded) {
                        stringResource(R.string.progress_topic_action_collapse)
                    } else {
                        stringResource(R.string.progress_topic_action_expand)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                Spacer(modifier = Modifier.width(4.dp))

                val chevronRotation by animateFloatAsState(
                    targetValue = if (isExpanded) 180f else 0f,
                    animationSpec = tween(durationMillis = 220),
                    label = "topic_accordion_chevron",
                )

                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = stringResource(R.string.cd_toggle_topic_progress),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ) + fadeOut(animationSpec = tween(140)),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    topics.forEachIndexed { index, topic ->
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        TopicProgressRow(
                            topic = topic,
                            onClick = { onOpenTopic(topic.phaseName, topic.topicName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicProgressRow(
    topic: TopicProgressItem,
    onClick: () -> Unit,
) {
    val percentageLabel = ProgressPercentageFormatter.format(topic.completionPercentage)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("progress_topic_row_${topic.topicName}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = topic.topicName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = topic.phaseName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stringResource(
                        R.string.progress_topic_fraction,
                        topic.completedProblems,
                        topic.totalProblems,
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = percentageLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (topic.completedProblems > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_open_topic, topic.topicName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        SmoothAnimatedProgressBar(
            targetFraction = topic.completionFraction,
            height = 4.dp,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
fun RevisitOverviewCard(
    analytics: ProgressDashboardAnalytics,
    expandedRevisitFilter: RevisitStatus?,
    onToggleRevisitFilter: (RevisitStatus) -> Unit,
    onOpenProblem: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalDsaStatusColors.current
    val hasRevisitProblems = analytics.revisitCount > 0
    val isRevisitExpanded = expandedRevisitFilter == RevisitStatus.REVISIT

    DsaCard(
        modifier = modifier.testTag("progress_revisit_card"),
        contentPadding = 18.dp,
    ) {
        // Highlighted Revisit summary surface so "Revisit" count is immediately scannable
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(
                    if (hasRevisitProblems) {
                        Modifier.clickable { onToggleRevisitFilter(RevisitStatus.REVISIT) }
                    } else {
                        Modifier
                    },
                )
                .testTag("progress_revisit_highlight"),
            shape = MaterialTheme.shapes.small,
            color = if (hasRevisitProblems) {
                statusColors.triedContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = if (hasRevisitProblems) {
                null
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Replay,
                    contentDescription = null,
                    tint = if (hasRevisitProblems) {
                        statusColors.onTriedContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.progress_revisit_highlight_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasRevisitProblems) {
                            statusColors.onTriedContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            !hasRevisitProblems -> stringResource(R.string.progress_revisit_highlight_zero)
                            isRevisitExpanded -> stringResource(R.string.progress_revisit_highlight_action_hide)
                            else -> stringResource(R.string.progress_revisit_highlight_action_show)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasRevisitProblems) {
                            statusColors.onTriedContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                val animatedRevisitCount = rememberAnimatedInt(analytics.revisitCount)
                Text(
                    text = animatedRevisitCount.toString(),
                    style = MetricNumberStyle,
                    color = if (hasRevisitProblems) {
                        statusColors.onTriedContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.testTag("progress_revisit_highlight_count"),
                )
                if (hasRevisitProblems) {
                    val highlightChevronRotation by animateFloatAsState(
                        targetValue = if (isRevisitExpanded) 180f else 0f,
                        animationSpec = tween(durationMillis = 220),
                        label = "revisit_highlight_chevron",
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = stringResource(
                            R.string.cd_toggle_revisit_problems,
                            RevisitStatus.REVISIT.displayLabel,
                        ),
                        tint = statusColors.onTriedContainer,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = highlightChevronRotation },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Exact 4 workbook revisit categories
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            analytics.revisitDistribution.forEachIndexed { index, item ->
                val isNavigable = (item.revisit == RevisitStatus.REVISIT || item.revisit == RevisitStatus.CAN_REVISIT) &&
                    item.count > 0
                val isRowExpanded = expandedRevisitFilter == item.revisit

                RevisitDistributionRow(
                    item = item,
                    isNavigable = isNavigable,
                    isExpanded = isRowExpanded,
                    onClick = if (isNavigable) {
                        { onToggleRevisitFilter(item.revisit) }
                    } else {
                        null
                    },
                )
                if (index < analytics.revisitDistribution.lastIndex) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }

        // Expandable direct navigation list for Revisit / Can Revisit problems
        val activeFilter = expandedRevisitFilter
        val filteredProblems = if (activeFilter != null) {
            analytics.problemsForRevisit(activeFilter)
        } else {
            emptyList()
        }

        AnimatedVisibility(
            visible = activeFilter != null && filteredProblems.isNotEmpty(),
            enter = expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(animationSpec = tween(180)),
            exit = shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeOut(animationSpec = tween(140)),
        ) {
            if (activeFilter != null && filteredProblems.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(
                            R.string.progress_revisit_list_header,
                            activeFilter.displayLabel,
                            filteredProblems.size,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredProblems.forEach { problem ->
                            RevisitProblemRow(
                                problem = problem,
                                onClick = { onOpenProblem(problem.problemId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevisitDistributionRow(
    item: RevisitCountItem,
    isNavigable: Boolean,
    isExpanded: Boolean,
    onClick: (() -> Unit)?,
) {
    val dotColor = revisitIndicatorColor(item.revisit)
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .then(
            if (onClick != null) {
                Modifier.clickable(onClick = onClick)
            } else {
                Modifier
            },
        )
        .padding(vertical = 10.dp)
        .testTag("progress_revisit_row_${item.revisit.name.lowercase()}")

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = item.revisit.displayLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = item.count.toString(),
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = MonoFontFamily,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (isNavigable) {
            val rowChevronRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = tween(durationMillis = 220),
                label = "revisit_row_chevron",
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = stringResource(
                    R.string.cd_toggle_revisit_problems,
                    item.revisit.displayLabel,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = rowChevronRotation },
            )
        }
    }
}

@Composable
private fun RevisitProblemRow(
    problem: MasterProblem,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressSpringScale(interactionSource, pressedScale = 0.985f)
            .testTag("progress_revisit_problem_${problem.serialNo}"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "#${problem.serialNo}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = problem.problemName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = problem.topic,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_open_problem_detail, problem.problemName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun statusIndicatorColor(status: ProblemStatus): Color {
    val statusColors = LocalDsaStatusColors.current
    return when (status) {
        ProblemStatus.NOT_ATTEMPTED -> MaterialTheme.colorScheme.outline
        ProblemStatus.TRIED -> statusColors.onTriedContainer
        ProblemStatus.LOGIC_DONE -> MaterialTheme.colorScheme.primary
        ProblemStatus.CODE_DONE -> MaterialTheme.colorScheme.error
        ProblemStatus.DONE -> statusColors.onDoneContainer
    }
}

@Composable
private fun revisitIndicatorColor(revisit: RevisitStatus): Color {
    val statusColors = LocalDsaStatusColors.current
    return when (revisit) {
        RevisitStatus.NOT_ATTEMPTED -> MaterialTheme.colorScheme.outline
        RevisitStatus.REVISIT -> statusColors.onTriedContainer
        RevisitStatus.CAN_REVISIT -> MaterialTheme.colorScheme.primary
        RevisitStatus.NO_REVISIT_REQUIRED -> statusColors.onDoneContainer
    }
}
