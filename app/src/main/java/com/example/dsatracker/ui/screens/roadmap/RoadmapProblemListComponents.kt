package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import com.example.dsatracker.ui.theme.MonoFontFamily
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Segmented view switcher toggling between the structured 9-phase Roadmap view
 * and the LeetCode-style All Problems tabular list.
 */
@Composable
fun RoadmapViewModeToggle(
    selectedMode: RoadmapViewMode,
    onSelectMode: (RoadmapViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("roadmap_view_mode_toggle"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeSegmentItem(
                label = stringResource(R.string.roadmap_mode_phases),
                icon = Icons.Outlined.Layers,
                selected = selectedMode == RoadmapViewMode.PHASES,
                onClick = { onSelectMode(RoadmapViewMode.PHASES) },
                testTag = "roadmap_mode_phases",
                modifier = Modifier.weight(1f),
            )
            ModeSegmentItem(
                label = stringResource(R.string.roadmap_mode_all_problems),
                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                selected = selectedMode == RoadmapViewMode.ALL_PROBLEMS,
                onClick = { onSelectMode(RoadmapViewMode.ALL_PROBLEMS) },
                testTag = "roadmap_mode_all_problems",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeSegmentItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.surface
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 200),
        label = "mode_segment_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 200),
        label = "mode_segment_fg",
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Clean LeetCode-style table column header for the All Problems list.
 */
@Composable
fun LeetCodeListHeaderRow(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("leetcode_list_header"),
        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(36.dp))
            Text(
                text = stringResource(R.string.roadmap_list_header_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.roadmap_list_header_meta),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Compact, scannable LeetCode-style problem row showing:
 * - Tappable status indicator icon (opens QuickStatusPickerBottomSheet)
 * - Problem number + title + topic (and Revisit pill when flagged)
 * - Platform badge + authentic numeric difficulty value (1–5)
 */
@Composable
fun LeetCodeProblemListRow(
    problem: MasterProblem,
    rowIndex: Int,
    isLastRow: Boolean,
    status: ProblemStatus,
    revisit: RevisitStatus,
    onStatusClick: (() -> Unit)?,
    onRowClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalDsaStatusColors.current
    val rowBg = if (rowIndex % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val (statusIcon, statusTint) = when (status) {
        ProblemStatus.DONE -> Icons.Filled.CheckCircle to statusColors.onDoneContainer
        ProblemStatus.CODE_DONE -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
        ProblemStatus.LOGIC_DONE -> Icons.Outlined.Pending to MaterialTheme.colorScheme.primary
        ProblemStatus.TRIED -> Icons.Outlined.Adjust to statusColors.onTriedContainer
        ProblemStatus.NOT_ATTEMPTED -> Icons.Outlined.RadioButtonUnchecked to MaterialTheme.colorScheme.outline
    }
    val statusCd = stringResource(R.string.cd_update_problem_status, problem.problemName)
    val rowShape = if (isLastRow) {
        RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp)
    } else {
        RoundedCornerShape(0.dp)
    }

    val statusScale = remember(problem.problemId) { Animatable(1f) }
    val doneFlashAlpha = remember(problem.problemId) { Animatable(0f) }
    var previousStatus by remember(problem.problemId) { mutableStateOf(status) }

    LaunchedEffect(status) {
        if (status == ProblemStatus.DONE && previousStatus != ProblemStatus.DONE) {
            statusScale.snapTo(1.28f)
            doneFlashAlpha.snapTo(0.55f)
            coroutineScope {
                launch {
                    statusScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
                launch {
                    doneFlashAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 680),
                    )
                }
            }
        }
        previousStatus = status
    }

    val animatedRowBg = lerp(
        start = rowBg,
        stop = statusColors.doneContainer,
        fraction = doneFlashAlpha.value,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("leetcode_problem_row_${problem.serialNo}"),
        shape = rowShape,
        color = animatedRowBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clickable(onClick = onRowClick)
                    .padding(start = 2.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onStatusClick?.invoke() },
                    enabled = onStatusClick != null,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("leetcode_status_btn_${problem.serialNo}"),
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = statusCd,
                        tint = statusTint,
                        modifier = Modifier
                            .size(20.dp)
                            .scale(statusScale.value),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${problem.serialNo}.",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoFontFamily,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = problem.problemName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val subtitle = if (problem.subtopic.isNotBlank()) {
                            "${problem.topic} · ${problem.subtopic}"
                        } else {
                            problem.topic
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (revisit == RevisitStatus.REVISIT || revisit == RevisitStatus.CAN_REVISIT) {
                            val (tagBg, tagFg) = if (revisit == RevisitStatus.REVISIT) {
                                statusColors.triedContainer to statusColors.onTriedContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(tagBg)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = revisit.displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tagFg,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PlatformBadge(platform = problem.platform)
                    DifficultyBadge(
                        difficulty = problem.difficulty,
                        compact = true,
                    )
                }
            }
            if (!isLastRow) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}
