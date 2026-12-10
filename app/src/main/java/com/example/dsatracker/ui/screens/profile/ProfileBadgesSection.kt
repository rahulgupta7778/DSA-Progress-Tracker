package com.example.dsatracker.ui.screens.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.BadgeCategory
import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.model.BadgeProgress
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.badgeCategoryLabel
import com.example.dsatracker.ui.components.badgeIconFor
import com.example.dsatracker.ui.components.badgeTierColors
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import kotlin.math.roundToInt

private enum class BadgeCategoryFilter {
    ALL,
    MILESTONE,
    PHASE,
    TOPIC,
}

private enum class BadgeStatusFilter {
    ALL,
    UNLOCKED,
    IN_PROGRESS,
}

@Composable
fun ProfileBadgesCard(
    summary: BadgeCollectionSummary,
    onOpenPhase: (String) -> Unit,
    onOpenTopic: (phaseName: String, topicName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var categoryFilter by remember { mutableStateOf(BadgeCategoryFilter.ALL) }
    var statusFilter by remember { mutableStateOf(BadgeStatusFilter.ALL) }
    var inspectedBadge by remember { mutableStateOf<BadgeProgress?>(null) }

    val milestoneCount = remember(summary.badges) {
        summary.badges.count { it.category == BadgeCategory.MILESTONE }
    }
    val phaseCount = remember(summary.badges) {
        summary.badges.count { it.category == BadgeCategory.PHASE }
    }
    val topicCount = remember(summary.badges) {
        summary.badges.count { it.category == BadgeCategory.TOPIC }
    }

    val filteredBadges = remember(summary.badges, categoryFilter, statusFilter) {
        summary.badges.filter { badge ->
            val matchesCategory = when (categoryFilter) {
                BadgeCategoryFilter.ALL -> true
                BadgeCategoryFilter.MILESTONE -> badge.category == BadgeCategory.MILESTONE
                BadgeCategoryFilter.PHASE -> badge.category == BadgeCategory.PHASE
                BadgeCategoryFilter.TOPIC -> badge.category == BadgeCategory.TOPIC
            }
            val matchesStatus = when (statusFilter) {
                BadgeStatusFilter.ALL -> true
                BadgeStatusFilter.UNLOCKED -> badge.isUnlocked
                BadgeStatusFilter.IN_PROGRESS -> !badge.isUnlocked
            }
            matchesCategory && matchesStatus
        }
    }

    val statusColors = LocalDsaStatusColors.current
    val animatedCollectionProgress by animateFloatAsState(
        targetValue = if (summary.totalCount > 0) {
            summary.unlockedCount.toFloat() / summary.totalCount.toFloat()
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 450),
        label = "badge_collection_progress",
    )

    DsaCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("profile_badges_card"),
    ) {
        // Header row with icon + unlocked counter pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.profile_section_badges),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.badges_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Unlocked summary bar + Closest to Unlock pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (summary.unlockedCount > 0) {
                    statusColors.doneContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ) {
                Text(
                    text = stringResource(
                        R.string.badges_unlocked_counter,
                        summary.unlockedCount,
                        summary.totalCount,
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (summary.unlockedCount > 0) {
                        statusColors.onDoneContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("profile_badges_counter"),
                )
            }

            Text(
                text = "${summary.completionPercent}%",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (summary.totalCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { animatedCollectionProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = if (summary.unlockedCount == summary.totalCount) {
                    statusColors.onDoneContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
        }

        // Closest to Unlock tappable chip
        summary.closestNextBadge?.let { closest ->
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { inspectedBadge = closest }
                    .testTag("profile_badges_closest_chip"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TrackChanges,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.badges_closest_label),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                R.string.badges_closest_ratio,
                                closest.title,
                                closest.currentCount,
                                closest.targetCount,
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Zero-unlocked authentic hint
        if (summary.totalCount > 0 && summary.unlockedCount == 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.badges_zero_unlocked_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (summary.totalCount == 0) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.badges_empty_no_roadmap),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@DsaCard
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                BadgeCategoryFilter.ALL to stringResource(R.string.badges_filter_all, summary.totalCount),
                BadgeCategoryFilter.MILESTONE to stringResource(R.string.badges_filter_milestones, milestoneCount),
                BadgeCategoryFilter.PHASE to stringResource(R.string.badges_filter_phases, phaseCount),
                BadgeCategoryFilter.TOPIC to stringResource(R.string.badges_filter_topics, topicCount),
            ).forEach { (filter, label) ->
                val selected = categoryFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { categoryFilter = filter },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.testTag("badge_filter_${filter.name.lowercase()}"),
                )
            }
        }

        // Status Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                BadgeStatusFilter.ALL to stringResource(R.string.badges_status_all),
                BadgeStatusFilter.UNLOCKED to stringResource(R.string.badges_status_unlocked),
                BadgeStatusFilter.IN_PROGRESS to stringResource(R.string.badges_status_in_progress),
            ).forEach { (filter, label) ->
                val selected = statusFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { statusFilter = filter },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                    },
                    modifier = Modifier.testTag("badge_status_${filter.name.lowercase()}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredBadges.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Text(
                    text = if (statusFilter == BadgeStatusFilter.UNLOCKED) {
                        stringResource(R.string.badges_empty_filtered_unlocked)
                    } else {
                        stringResource(R.string.badges_empty_filtered_in_progress)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            // Adaptive multi-column grid inside LazyColumn item
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 560.dp) 3 else 2
                val rows = remember(filteredBadges, columns) { filteredBadges.chunked(columns) }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { badge ->
                                BadgeGridItemCard(
                                    badge = badge,
                                    onClick = { inspectedBadge = badge },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedBadge?.let { badge ->
        BadgeDetailDialog(
            badge = badge,
            onDismiss = { inspectedBadge = null },
            onViewProblems = {
                inspectedBadge = null
                val phase = badge.filterPhase
                val topic = badge.filterTopic
                when {
                    !phase.isNullOrBlank() && !topic.isNullOrBlank() -> onOpenTopic(phase, topic)
                    !phase.isNullOrBlank() -> onOpenPhase(phase)
                }
            },
        )
    }
}

@Composable
private fun BadgeGridItemCard(
    badge: BadgeProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tierColors = badgeTierColors(badge.tier)
    val statusColors = LocalDsaStatusColors.current
    val percent = (badge.progressRatio * 100f).roundToInt()
    val remaining = (badge.targetCount - badge.currentCount).coerceAtLeast(0)

    val borderColor = if (badge.isUnlocked) {
        tierColors.accent
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val cardBackground = if (badge.isUnlocked) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val emblemBg = if (badge.isUnlocked) {
        tierColors.container
    } else {
        MaterialTheme.colorScheme.surface
    }
    val emblemTint = if (badge.isUnlocked) {
        tierColors.onContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val progressColor = if (badge.isUnlocked) {
        tierColors.accent
    } else {
        MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("badge_item_${badge.id}"),
        shape = MaterialTheme.shapes.medium,
        color = cardBackground,
        border = BorderStroke(if (badge.isUnlocked) 1.2.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(emblemBg)
                            .alpha(if (badge.isUnlocked) 1f else 0.72f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badgeIconFor(badge),
                            contentDescription = null,
                            tint = emblemTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(
                                if (badge.isUnlocked) {
                                    statusColors.onDoneContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (badge.isUnlocked) Icons.Outlined.CheckCircle else Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = if (badge.isUnlocked) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }

                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (badge.isUnlocked) {
                        tierColors.accent
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = badge.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = badge.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { badge.progressRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = progressColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${badge.currentCount}/${badge.targetCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (badge.isUnlocked) {
                            stringResource(R.string.badges_status_unlocked)
                        } else {
                            stringResource(R.string.badges_remaining_short, remaining)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (badge.isUnlocked) {
                            statusColors.onDoneContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BadgeDetailDialog(
    badge: BadgeProgress,
    onDismiss: () -> Unit,
    onViewProblems: () -> Unit,
) {
    val tierColors = badgeTierColors(badge.tier)
    val percent = (badge.progressRatio * 100f).roundToInt()
    val remaining = (badge.targetCount - badge.currentCount).coerceAtLeast(0)
    val canJumpToProblems = !badge.filterPhase.isNullOrBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (badge.isUnlocked) tierColors.container else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = badgeIconFor(badge),
                    contentDescription = null,
                    tint = if (badge.isUnlocked) tierColors.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = badgeCategoryLabel(badge.category).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (badge.isUnlocked) tierColors.accent else MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = badge.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = badge.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (badge.isUnlocked) {
                                    stringResource(R.string.badges_status_label_unlocked)
                                } else {
                                    stringResource(R.string.badges_status_label_in_progress)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        LinearProgressIndicator(
                            progress = { badge.progressRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = if (badge.isUnlocked) tierColors.accent else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surface,
                            strokeCap = StrokeCap.Round,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.badges_solved_ratio,
                                    badge.currentCount,
                                    badge.targetCount,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = when {
                                    badge.isUnlocked -> stringResource(R.string.badges_all_criteria_met)
                                    remaining == 1 -> stringResource(R.string.badges_remaining_single)
                                    else -> stringResource(R.string.badges_remaining_plural, remaining)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (canJumpToProblems) {
                Button(
                    onClick = onViewProblems,
                    modifier = Modifier.testTag("badge_dialog_view_problems"),
                ) {
                    Text(text = stringResource(R.string.badges_view_problems))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = if (canJumpToProblems) {
            {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_close))
                }
            }
        } else {
            null
        },
    )
}
