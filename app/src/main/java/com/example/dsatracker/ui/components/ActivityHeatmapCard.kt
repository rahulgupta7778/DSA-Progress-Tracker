package com.example.dsatracker.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.ActivityConsistencySummary
import com.example.dsatracker.domain.model.ActivityHeatmapCell
import kotlinx.coroutines.delay

@Composable
fun ActivityHeatmapCard(
    summary: ActivityConsistencySummary,
    modifier: Modifier = Modifier,
) {
    var selectedCell by remember(summary) { mutableStateOf<ActivityHeatmapCell?>(null) }
    val scrollState = rememberScrollState()

    LaunchedEffect(summary.weeks.size) {
        if (scrollState.maxValue > 0) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    DsaCard(
        modifier = modifier.testTag("activity_heatmap_card"),
        contentPadding = 20.dp,
    ) {
        // Header + Intensity Legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.activity_heatmap_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (summary.hasActivity) {
                        stringResource(
                            R.string.activity_heatmap_subtitle_active,
                            summary.solvedInWindow,
                            summary.activeDaysInWindow,
                            summary.windowWeeks,
                        )
                    } else {
                        stringResource(R.string.activity_heatmap_subtitle_empty)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            HeatmapLegend()
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4 Compact Consistency KPIs (2x2 grid for clean readability on all phone widths)
        val animatedCurrentStreak = rememberAnimatedInt(summary.currentStreakDays)
        val animatedLongestStreak = rememberAnimatedInt(summary.longestStreakDays)
        val animatedLast7 = rememberAnimatedInt(summary.solvedLast7Days)
        val animatedActiveDays = rememberAnimatedInt(summary.totalActiveDays)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ConsistencyMetricTile(
                icon = Icons.Outlined.LocalFireDepartment,
                label = stringResource(R.string.activity_metric_current_streak),
                value = formatDayCount(animatedCurrentStreak),
                caption = if (summary.solvedToday > 0) {
                    stringResource(R.string.activity_metric_solved_today, summary.solvedToday)
                } else {
                    stringResource(R.string.activity_metric_none_today)
                },
                accent = summary.currentStreakDays > 0,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_metric_current_streak"),
            )
            ConsistencyMetricTile(
                icon = Icons.Outlined.WorkspacePremium,
                label = stringResource(R.string.activity_metric_longest_streak),
                value = formatDayCount(animatedLongestStreak),
                caption = summary.bestDay?.let { best ->
                    stringResource(R.string.activity_metric_best_day, best.count)
                } ?: stringResource(R.string.activity_metric_no_peak),
                accent = false,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_metric_longest_streak"),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ConsistencyMetricTile(
                icon = Icons.Outlined.TrendingUp,
                label = stringResource(R.string.activity_metric_last_7_days),
                value = animatedLast7.toString(),
                caption = stringResource(R.string.activity_metric_done_problems),
                accent = false,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_metric_last_7_days"),
            )
            ConsistencyMetricTile(
                icon = Icons.Outlined.CalendarMonth,
                label = stringResource(R.string.activity_metric_active_days),
                value = animatedActiveDays.toString(),
                caption = stringResource(R.string.activity_metric_all_time),
                accent = false,
                modifier = Modifier
                    .weight(1f)
                    .testTag("activity_metric_active_days"),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (!summary.hasActivity || summary.weeks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = MaterialTheme.shapes.small,
                    )
                    .padding(16.dp)
                    .testTag("activity_heatmap_empty_state"),
            ) {
                Text(
                    text = stringResource(R.string.activity_heatmap_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            // Horizontally scrollable 16-week grid
            val cellSize = 14.dp
            val cellGap = 4.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                // Static weekday labels on left
                Column(
                    modifier = Modifier.padding(end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(cellGap),
                ) {
                    // Spacer aligned with month label header row
                    Spacer(modifier = Modifier.height(14.dp))
                    listOf("", "Mon", "", "Wed", "", "Fri", "").forEach { dayLabel ->
                        Box(
                            modifier = Modifier.height(cellSize),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (dayLabel.isNotEmpty()) {
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Scrollable weeks
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(scrollState)
                        .testTag("activity_heatmap_grid"),
                    horizontalArrangement = Arrangement.spacedBy(cellGap),
                ) {
                    summary.weeks.forEachIndexed { weekIdx, week ->
                        val weekReveal = remember(summary.weeks.size, weekIdx) { Animatable(0f) }
                        LaunchedEffect(summary.weeks.size, weekIdx) {
                            delay((weekIdx * 16L).coerceAtMost(240L))
                            weekReveal.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(240, easing = FastOutSlowInEasing),
                            )
                        }
                        Column(
                            modifier = Modifier.graphicsLayer {
                                alpha = weekReveal.value
                                val s = 0.86f + (0.14f * weekReveal.value)
                                scaleX = s
                                scaleY = s
                            },
                            verticalArrangement = Arrangement.spacedBy(cellGap),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(14.dp)
                                    .width(cellSize),
                                contentAlignment = Alignment.BottomStart,
                            ) {
                                if (!week.monthLabel.isNullOrBlank()) {
                                    Text(
                                        text = week.monthLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Visible,
                                    )
                                }
                            }

                            week.days.forEach { cell ->
                                val isSelected = selectedCell?.dateKey == cell.dateKey
                                val cellScale by animateFloatAsState(
                                    targetValue = if (isSelected) 1.24f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium,
                                    ),
                                    label = "heatmap_cell_scale_${cell.dateKey}",
                                )
                                val fillColor = heatmapCellColor(
                                    intensityLevel = cell.intensityLevel,
                                    isFuture = cell.isFuture,
                                )
                                val borderColor = when {
                                    isSelected -> MaterialTheme.colorScheme.onSurface
                                    cell.isToday -> MaterialTheme.colorScheme.primary
                                    else -> Color.Transparent
                                }
                                val cellDescription = if (cell.count == 1) {
                                    "${cell.displayDate}: 1 problem marked Done"
                                } else {
                                    "${cell.displayDate}: ${cell.count} problems marked Done"
                                }

                                Box(
                                    modifier = Modifier
                                        .size(cellSize)
                                        .graphicsLayer {
                                            scaleX = cellScale
                                            scaleY = cellScale
                                        }
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(fillColor)
                                        .then(
                                            if (borderColor != Color.Transparent) {
                                                Modifier.border(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = borderColor,
                                                    shape = RoundedCornerShape(3.dp),
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .semantics { contentDescription = cellDescription }
                                        .clickable(enabled = !cell.isFuture) {
                                            selectedCell = if (isSelected) null else cell
                                        },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = selectedCell,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                        .togetherWith(fadeOut(tween(120)))
                },
                label = "activity_heatmap_footer_transition",
            ) { activeCell ->
                val footerText = activeCell?.let { cell ->
                    if (cell.count == 1) {
                        stringResource(R.string.activity_heatmap_selected_single, cell.displayDate)
                    } else {
                        stringResource(R.string.activity_heatmap_selected_plural, cell.displayDate, cell.count)
                    }
                } ?: stringResource(R.string.activity_heatmap_tap_hint)

                Text(
                    text = footerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (activeCell != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("activity_heatmap_footer"),
                )
            }
        }
    }
}

@Composable
private fun HeatmapLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = stringResource(R.string.activity_legend_less),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        (0..4).forEach { level ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(heatmapCellColor(intensityLevel = level, isFuture = false)),
            )
        }
        Text(
            text = stringResource(R.string.activity_legend_more),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ConsistencyMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    caption: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(
                if (accent) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (accent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun heatmapCellColor(intensityLevel: Int, isFuture: Boolean): Color {
    if (isFuture) return MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
    val primary = MaterialTheme.colorScheme.primary
    return when (intensityLevel) {
        1 -> primary.copy(alpha = 0.28f)
        2 -> primary.copy(alpha = 0.52f)
        3 -> primary.copy(alpha = 0.76f)
        4 -> primary
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
}

private fun formatDayCount(days: Int): String = if (days == 1) "1 day" else "$days days"
