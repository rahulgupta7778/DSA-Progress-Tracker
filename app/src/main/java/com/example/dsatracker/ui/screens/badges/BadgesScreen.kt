package com.example.dsatracker.ui.screens.badges

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.domain.model.BadgeCategory
import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.model.BadgeProgress
import com.example.dsatracker.ui.components.BadgeMedalEmblem
import com.example.dsatracker.ui.components.badgeCategoryLabel
import com.example.dsatracker.ui.components.medalPaletteFor
import com.example.dsatracker.ui.theme.BadgeCobaltAccent
import com.example.dsatracker.ui.theme.BadgeEmeraldMid
import com.example.dsatracker.ui.theme.BadgeGoldAccent
import com.example.dsatracker.ui.theme.BadgeGoldMid
import com.example.dsatracker.ui.theme.BadgeVaultBgBottom
import com.example.dsatracker.ui.theme.BadgeVaultBgMid
import com.example.dsatracker.ui.theme.BadgeVaultBgTop
import com.example.dsatracker.ui.theme.BadgeVaultBorderSubtle
import com.example.dsatracker.ui.theme.BadgeVaultEarnedBg
import com.example.dsatracker.ui.theme.BadgeVaultEarnedFg
import com.example.dsatracker.ui.theme.BadgeVaultSurfaceOverlay
import com.example.dsatracker.ui.theme.BadgeVaultTextPrimary
import com.example.dsatracker.ui.theme.BadgeVaultTextSecondary
import kotlin.math.roundToInt

private enum class BadgeCategoryFilter {
    ALL,
    MILESTONE,
    PHASE,
}

private enum class BadgeStatusFilter {
    ALL,
    UNLOCKED,
    LOCKED,
}

@Composable
fun BadgesScreen(
    viewModel: BadgesViewModel,
    onOpenPhase: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary by viewModel.badgeSummary.collectAsStateWithLifecycle()
    var categoryFilter by rememberSaveable { mutableStateOf(BadgeCategoryFilter.ALL) }
    var statusFilter by rememberSaveable { mutableStateOf(BadgeStatusFilter.ALL) }
    var selectedBadge by remember { mutableStateOf<BadgeProgress?>(null) }

    val milestoneBadges = remember(summary.badges) {
        summary.badges.filter { it.category == BadgeCategory.MILESTONE }
    }
    val phaseBadges = remember(summary.badges) {
        summary.badges.filter { it.category == BadgeCategory.PHASE }
    }
    val milestoneUnlocked = remember(milestoneBadges) { milestoneBadges.count { it.isUnlocked } }
    val phaseUnlocked = remember(phaseBadges) { phaseBadges.count { it.isUnlocked } }

    val filteredBadges = remember(summary.badges, categoryFilter, statusFilter) {
        summary.badges
            .asSequence()
            .filter { badge ->
                when (categoryFilter) {
                    BadgeCategoryFilter.ALL -> true
                    BadgeCategoryFilter.MILESTONE -> badge.category == BadgeCategory.MILESTONE
                    BadgeCategoryFilter.PHASE -> badge.category == BadgeCategory.PHASE
                }
            }
            .filter { badge ->
                when (statusFilter) {
                    BadgeStatusFilter.ALL -> true
                    BadgeStatusFilter.UNLOCKED -> badge.isUnlocked
                    BadgeStatusFilter.LOCKED -> !badge.isUnlocked
                }
            }
            .sortedWith(
                compareByDescending<BadgeProgress> { it.isUnlocked }
                    .thenByDescending { if (it.isUnlocked) 1f else it.progressRatio },
            )
            .toList()
    }

    selectedBadge?.let { badge ->
        BadgeDetailDialog(
            badge = badge,
            onDismiss = { selectedBadge = null },
            onOpenPhase = { phase ->
                selectedBadge = null
                onOpenPhase(phase)
            },
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("badges_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        val columnCount = when {
            maxWidth >= 820.dp -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        val rows = remember(filteredBadges, columnCount) {
            filteredBadges.chunked(columnCount)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "vault_hero") {
                BadgeVaultHeroCard(
                    summary = summary,
                    milestoneUnlocked = milestoneUnlocked,
                    milestoneTotal = milestoneBadges.size,
                    phaseUnlocked = phaseUnlocked,
                    phaseTotal = phaseBadges.size,
                    onInspectClosest = { badge -> selectedBadge = badge },
                )
            }

            if (summary.totalCount == 0) {
                item(key = "empty_roadmap") {
                    BadgesEmptyStateCard(
                        message = stringResource(R.string.badges_empty_no_roadmap),
                        testTag = "badges_empty_roadmap",
                    )
                }
            } else {
                if (summary.unlockedCount == 0) {
                    item(key = "zero_unlocked_hint") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("badges_zero_unlocked_banner"),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.EmojiEvents,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.badges_zero_unlocked_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                item(key = "filters") {
                    BadgeFilterControls(
                        totalCount = summary.totalCount,
                        milestoneCount = milestoneBadges.size,
                        phaseCount = phaseBadges.size,
                        selectedCategory = categoryFilter,
                        selectedStatus = statusFilter,
                        onSelectCategory = { categoryFilter = it },
                        onSelectStatus = { statusFilter = it },
                    )
                }

                if (filteredBadges.isEmpty()) {
                    item(key = "empty_filtered") {
                        val emptyText = when (statusFilter) {
                            BadgeStatusFilter.UNLOCKED ->
                                stringResource(R.string.badges_empty_filtered_unlocked)
                            BadgeStatusFilter.LOCKED ->
                                stringResource(R.string.badges_empty_filtered_in_progress)
                            BadgeStatusFilter.ALL ->
                                stringResource(R.string.badges_empty_no_roadmap)
                        }
                        BadgesEmptyStateCard(
                            message = emptyText,
                            testTag = "badges_empty_filtered",
                        )
                    }
                } else {
                    items(
                        count = rows.size,
                        key = { rowIndex -> "badge_row_${rows[rowIndex].first().id}" },
                    ) { rowIndex ->
                        val rowBadges = rows[rowIndex]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (badge in rowBadges) {
                                SquareBadgeCard(
                                    badge = badge,
                                    onClick = { selectedBadge = badge },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columnCount - rowBadges.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun BadgeVaultHeroCard(
    summary: BadgeCollectionSummary,
    milestoneUnlocked: Int,
    milestoneTotal: Int,
    phaseUnlocked: Int,
    phaseTotal: Int,
    onInspectClosest: (BadgeProgress) -> Unit,
) {
    val ratio = if (summary.totalCount > 0) {
        (summary.unlockedCount.toFloat() / summary.totalCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("badges_vault_hero"),
        shape = MaterialTheme.shapes.extraLarge,
        color = BadgeVaultBgTop,
        border = BorderStroke(1.dp, BadgeVaultBorderSubtle),
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(BadgeVaultBgTop, BadgeVaultBgMid, BadgeVaultBgBottom),
                    ),
                ),
        ) {
            // Subtle metallic top-right radial sheen
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(BadgeGoldMid.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.08f),
                        radius = size.width * 0.55f,
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.92f, size.height * 0.08f),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EmojiEvents,
                                contentDescription = null,
                                tint = BadgeGoldAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.badges_vault_eyebrow),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = BadgeGoldAccent,
                            )
                        }
                        Text(
                            text = stringResource(R.string.badges_vault_title),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = BadgeVaultTextPrimary,
                        )
                        Text(
                            text = stringResource(R.string.badges_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = BadgeVaultTextSecondary,
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BadgeVaultSurfaceOverlay,
                        border = BorderStroke(1.dp, BadgeVaultBorderSubtle),
                        modifier = Modifier.padding(start = 10.dp),
                    ) {
                        Text(
                            text = "${summary.completionPercent}%",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = if (summary.unlockedCount > 0) BadgeGoldAccent else BadgeVaultTextSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                // 3 compact stat tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VaultStatTile(
                        label = stringResource(R.string.badges_total_earned),
                        value = "${summary.unlockedCount}/${summary.totalCount}",
                        accentColor = BadgeGoldAccent,
                        modifier = Modifier.weight(1f),
                    )
                    VaultStatTile(
                        label = stringResource(R.string.badges_milestones_short),
                        value = "$milestoneUnlocked/$milestoneTotal",
                        accentColor = BadgeVaultEarnedFg,
                        modifier = Modifier.weight(1f),
                    )
                    VaultStatTile(
                        label = stringResource(R.string.badges_phases_short),
                        value = "$phaseUnlocked/$phaseTotal",
                        accentColor = BadgeCobaltAccent,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Overall vault completion bar
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.badges_collection_progress),
                            style = MaterialTheme.typography.labelSmall,
                            color = BadgeVaultTextSecondary,
                        )
                        Text(
                            text = stringResource(
                                R.string.badges_unlocked_counter,
                                summary.unlockedCount,
                                summary.totalCount,
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = BadgeVaultTextPrimary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape),
                        color = if (ratio >= 1f) BadgeGoldMid else BadgeEmeraldMid,
                        trackColor = BadgeVaultSurfaceOverlay,
                        strokeCap = StrokeCap.Round,
                    )
                }

                // Closest next badge shortcut
                summary.closestNextBadge?.let { closest ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(
                                role = Role.Button,
                                onClick = { onInspectClosest(closest) },
                            )
                            .testTag("badges_closest_pill"),
                        shape = MaterialTheme.shapes.medium,
                        color = BadgeVaultSurfaceOverlay,
                        border = BorderStroke(1.dp, BadgeVaultBorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = BadgeGoldAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.badges_closest_label),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = BadgeGoldAccent,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.badges_closest_ratio,
                                        closest.title,
                                        closest.currentCount,
                                        closest.targetCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = BadgeVaultTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = BadgeVaultTextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultStatTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = BadgeVaultSurfaceOverlay,
        border = BorderStroke(1.dp, BadgeVaultBorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = BadgeVaultTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
                color = accentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BadgeFilterControls(
    totalCount: Int,
    milestoneCount: Int,
    phaseCount: Int,
    selectedCategory: BadgeCategoryFilter,
    selectedStatus: BadgeStatusFilter,
    onSelectCategory: (BadgeCategoryFilter) -> Unit,
    onSelectStatus: (BadgeStatusFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedCategory == BadgeCategoryFilter.ALL,
                onClick = { onSelectCategory(BadgeCategoryFilter.ALL) },
                label = { Text(stringResource(R.string.badges_filter_all, totalCount)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_filter_all"),
            )
            FilterChip(
                selected = selectedCategory == BadgeCategoryFilter.MILESTONE,
                onClick = { onSelectCategory(BadgeCategoryFilter.MILESTONE) },
                label = { Text(stringResource(R.string.badges_filter_milestones, milestoneCount)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_filter_milestones"),
            )
            FilterChip(
                selected = selectedCategory == BadgeCategoryFilter.PHASE,
                onClick = { onSelectCategory(BadgeCategoryFilter.PHASE) },
                label = { Text(stringResource(R.string.badges_filter_phases, phaseCount)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_filter_phases"),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedStatus == BadgeStatusFilter.ALL,
                onClick = { onSelectStatus(BadgeStatusFilter.ALL) },
                label = { Text(stringResource(R.string.badges_status_all)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_status_all"),
            )
            FilterChip(
                selected = selectedStatus == BadgeStatusFilter.UNLOCKED,
                onClick = { onSelectStatus(BadgeStatusFilter.UNLOCKED) },
                label = { Text(stringResource(R.string.badges_status_unlocked)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BadgeVaultBgMid,
                    selectedLabelColor = BadgeVaultTextPrimary,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_status_unlocked"),
            )
            FilterChip(
                selected = selectedStatus == BadgeStatusFilter.LOCKED,
                onClick = { onSelectStatus(BadgeStatusFilter.LOCKED) },
                label = { Text(stringResource(R.string.badges_status_in_progress)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("badges_status_locked"),
            )
        }
    }
}

/**
 * Square LeetCode-style badge card:
 * - Achieved: Bold DARK obsidian gradient card with vivid metallic tier border, ambient glow,
 *   luminous 3D hexagonal emblem, and high-contrast white typography.
 * - Locked: Clearly DIMMED surface with desaturated emblem and subtle bottom progress bar.
 */
@Composable
private fun SquareBadgeCard(
    badge: BadgeProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unlocked = badge.isUnlocked
    val metal = medalPaletteFor(badge.tier, unlocked = unlocked)
    val percent = (badge.progressRatio * 100f).roundToInt()
    val tagLabel = if (badge.category == BadgeCategory.PHASE) {
        stringResource(R.string.badges_tag_phase)
    } else {
        stringResource(R.string.badges_tag_milestone)
    }

    Surface(
        modifier = modifier
            .aspectRatio(1f)
            .alpha(if (unlocked) 1f else 0.54f)
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("badge_card_${badge.id}"),
        shape = MaterialTheme.shapes.large,
        color = if (unlocked) BadgeVaultBgTop else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (unlocked) 1.5.dp else 1.dp,
            color = if (unlocked) metal.rimMid else MaterialTheme.colorScheme.outlineVariant,
        ),
        shadowElevation = if (unlocked) 6.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (unlocked) {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(BadgeVaultBgTop, BadgeVaultBgMid, BadgeVaultBgBottom),
                            ),
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (unlocked) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(metal.rimMid.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.42f),
                            radius = size.width * 0.56f,
                        ),
                        radius = size.width * 0.56f,
                        center = Offset(size.width / 2f, size.height * 0.42f),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top metadata bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (unlocked) {
                            BadgeVaultSurfaceOverlay
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = tagLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (unlocked) {
                                metal.accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            maxLines = 1,
                        )
                    }

                    if (unlocked) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BadgeVaultEarnedBg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = BadgeVaultEarnedFg,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = stringResource(R.string.badges_earned_pill),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = BadgeVaultEarnedFg,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Centered 3D Hexagonal Metallic Medal
                BadgeMedalEmblem(
                    badge = badge,
                    size = 78.dp,
                )

                // Title & bottom progress / subtitle
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = badge.title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (unlocked) {
                            BadgeVaultTextPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (unlocked) {
                        Text(
                            text = badge.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = BadgeVaultTextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            LinearProgressIndicator(
                                progress = { badge.progressRatio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeCap = StrokeCap.Round,
                            )
                            Text(
                                text = "${badge.currentCount}/${badge.targetCount}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgesEmptyStateCard(
    message: String,
    testTag: String,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.EmojiEvents,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun BadgeDetailDialog(
    badge: BadgeProgress,
    onDismiss: () -> Unit,
    onOpenPhase: (String) -> Unit,
) {
    val unlocked = badge.isUnlocked
    val metal = medalPaletteFor(badge.tier, unlocked = unlocked)
    val remaining = (badge.targetCount - badge.currentCount).coerceAtLeast(0)
    val percent = (badge.progressRatio * 100f).roundToInt()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("badge_detail_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = if (unlocked) BadgeVaultBgTop else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = if (unlocked) 1.5.dp else 1.dp,
                color = if (unlocked) metal.rimMid else MaterialTheme.colorScheme.outlineVariant,
            ),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (unlocked) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    listOf(BadgeVaultBgTop, BadgeVaultBgMid, BadgeVaultBgBottom),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Category & status row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (unlocked) {
                            BadgeVaultSurfaceOverlay
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = badgeCategoryLabel(badge.category).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (unlocked) {
                                metal.accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (unlocked) {
                            BadgeVaultEarnedBg
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = if (unlocked) {
                                stringResource(R.string.badges_status_label_unlocked)
                            } else {
                                stringResource(R.string.badges_status_label_in_progress)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (unlocked) {
                                BadgeVaultEarnedFg
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                // Hero Medal
                BadgeMedalEmblem(
                    badge = badge,
                    size = 112.dp,
                )

                // Title & subtitle
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = badge.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (unlocked) {
                            BadgeVaultTextPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = badge.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (unlocked) {
                            BadgeVaultTextSecondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                    )
                }

                // Progress box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = if (unlocked) {
                        BadgeVaultSurfaceOverlay
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (unlocked) BadgeVaultBorderSubtle else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.badges_solved_ratio,
                                    badge.currentCount,
                                    badge.targetCount,
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (unlocked) {
                                    BadgeVaultTextPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = if (unlocked) {
                                    metal.accent
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }

                        LinearProgressIndicator(
                            progress = { badge.progressRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = if (unlocked) metal.rimMid else MaterialTheme.colorScheme.primary,
                            trackColor = if (unlocked) {
                                BadgeVaultSurfaceOverlay
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            strokeCap = StrokeCap.Round,
                        )

                        Text(
                            text = when {
                                unlocked -> stringResource(R.string.badges_all_criteria_met)
                                remaining == 1 -> stringResource(R.string.badges_remaining_single)
                                else -> stringResource(R.string.badges_remaining_plural, remaining)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (unlocked) {
                                BadgeVaultTextSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                // Actions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    badge.filterPhase?.let { phaseName ->
                        Button(
                            onClick = { onOpenPhase(phaseName) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("badge_detail_view_phase"),
                            colors = if (unlocked) {
                                ButtonDefaults.buttonColors(
                                    containerColor = metal.rimMid,
                                    contentColor = BadgeVaultBgBottom,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.badges_view_problems),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("badge_detail_close"),
                    ) {
                        Text(
                            text = stringResource(R.string.action_close),
                            color = if (unlocked) {
                                BadgeVaultTextPrimary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
        }
    }
}
