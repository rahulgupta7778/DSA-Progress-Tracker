package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.AvailableFilterOptions
import com.example.dsatracker.domain.model.ProblemFilterCriteria
import com.example.dsatracker.domain.model.ProblemSortOption

enum class RoadmapFilterSheetMode {
    ALL_FILTERS,
    SORT,
    STATUS,
    PLATFORM,
    DIFFICULTY,
}

@Composable
fun ProblemSortOption.displayLabel(): String = when (this) {
    ProblemSortOption.ORIGINAL_ORDER -> stringResource(R.string.roadmap_sort_original)
    ProblemSortOption.NAME_ASC -> stringResource(R.string.roadmap_sort_name_asc)
    ProblemSortOption.DIFFICULTY_ASC -> stringResource(R.string.roadmap_sort_difficulty_asc)
    ProblemSortOption.DIFFICULTY_DESC -> stringResource(R.string.roadmap_sort_difficulty_desc)
}

@Composable
fun ProblemSortOption.shortLabel(): String = when (this) {
    ProblemSortOption.ORIGINAL_ORDER -> stringResource(R.string.roadmap_sort_original_short)
    ProblemSortOption.NAME_ASC -> stringResource(R.string.roadmap_sort_name_asc_short)
    ProblemSortOption.DIFFICULTY_ASC -> stringResource(R.string.roadmap_sort_difficulty_asc_short)
    ProblemSortOption.DIFFICULTY_DESC -> stringResource(R.string.roadmap_sort_difficulty_desc_short)
}

/**
 * Compact, non-intrusive filter and sort bar positioned beneath the Roadmap search bar.
 * Opens dedicated Material 3 bottom sheets instead of Popup DropdownMenus inside LazyRow
 * for reliable mobile readability and clean window surface lifecycles.
 */
@Composable
fun RoadmapFilterAndSortBar(
    criteria: ProblemFilterCriteria,
    availableFilters: AvailableFilterOptions,
    onOpenSheet: (RoadmapFilterSheetMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("roadmap_filter_sort_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "btn_all_filters") {
            val activeCount = criteria.activeFilterCount
            FilterChip(
                selected = activeCount > 0,
                onClick = { onOpenSheet(RoadmapFilterSheetMode.ALL_FILTERS) },
                label = {
                    Text(
                        text = if (activeCount > 0) {
                            stringResource(R.string.roadmap_filters_button_count, activeCount)
                        } else {
                            stringResource(R.string.roadmap_filters_button)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.cd_open_filters_sheet),
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = chipColors,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("roadmap_open_filters_button"),
            )
        }

        item(key = "chip_sort") {
            FilterChip(
                selected = criteria.hasNonDefaultSort,
                onClick = { onOpenSheet(RoadmapFilterSheetMode.SORT) },
                label = {
                    Text(
                        text = if (criteria.hasNonDefaultSort) {
                            criteria.sortOption.shortLabel()
                        } else {
                            stringResource(R.string.roadmap_sort_label)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = chipColors,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("roadmap_sort_chip"),
            )
        }

        item(key = "chip_status") {
            FilterChip(
                selected = criteria.selectedStatus != null,
                onClick = { onOpenSheet(RoadmapFilterSheetMode.STATUS) },
                label = {
                    Text(
                        text = criteria.selectedStatus?.displayLabel
                            ?: stringResource(R.string.roadmap_filter_status_all),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = chipColors,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("filter_chip_status"),
            )
        }

        if (availableFilters.platforms.isNotEmpty()) {
            item(key = "chip_platform") {
                FilterChip(
                    selected = criteria.selectedPlatform != null,
                    onClick = { onOpenSheet(RoadmapFilterSheetMode.PLATFORM) },
                    label = {
                        Text(
                            text = criteria.selectedPlatform
                                ?: stringResource(R.string.roadmap_filter_platform_all),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = chipColors,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("filter_chip_platform"),
                )
            }
        }

        if (availableFilters.difficulties.isNotEmpty()) {
            item(key = "chip_difficulty") {
                val selectedDiffs = criteria.selectedDifficulties
                FilterChip(
                    selected = selectedDiffs.isNotEmpty(),
                    onClick = { onOpenSheet(RoadmapFilterSheetMode.DIFFICULTY) },
                    label = {
                        Text(
                            text = when {
                                selectedDiffs.isEmpty() -> stringResource(R.string.roadmap_filter_difficulty_all)
                                selectedDiffs.size == 1 -> stringResource(
                                    R.string.roadmap_difficulty_value,
                                    selectedDiffs.first(),
                                )
                                else -> stringResource(
                                    R.string.roadmap_filter_difficulty_selected,
                                    selectedDiffs.size,
                                )
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = chipColors,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("filter_chip_difficulty"),
                )
            }
        }
    }
}

private data class ActiveFilterChipEntry(
    val key: String,
    val label: String,
    val testTag: String,
    val onRemove: () -> Unit,
)

/**
 * Displays every active filter (and non-default sort) as an individually dismissible chip,
 * plus a one-tap Clear All action.
 */
@Composable
fun ActiveFiltersStrip(
    criteria: ProblemFilterCriteria,
    onClearPhase: () -> Unit,
    onClearTopic: () -> Unit,
    onClearSubtopic: () -> Unit,
    onClearPlatform: () -> Unit,
    onRemoveDifficulty: (String) -> Unit,
    onClearStatus: () -> Unit,
    onClearRevisit: () -> Unit,
    onResetSort: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!criteria.hasAnyFilter && !criteria.hasNonDefaultSort) return

    val entries = buildList {
        criteria.selectedPhase?.let { phase ->
            add(
                ActiveFilterChipEntry(
                    key = "active_phase",
                    label = stringResource(R.string.roadmap_active_chip_phase, phase),
                    testTag = "active_filter_phase",
                    onRemove = onClearPhase,
                ),
            )
        }
        criteria.selectedTopic?.let { topic ->
            add(
                ActiveFilterChipEntry(
                    key = "active_topic",
                    label = stringResource(R.string.roadmap_active_chip_topic, topic),
                    testTag = "active_filter_topic",
                    onRemove = onClearTopic,
                ),
            )
        }
        criteria.selectedSubtopic?.let { subtopic ->
            add(
                ActiveFilterChipEntry(
                    key = "active_subtopic",
                    label = stringResource(R.string.roadmap_active_chip_subtopic, subtopic),
                    testTag = "active_filter_subtopic",
                    onRemove = onClearSubtopic,
                ),
            )
        }
        criteria.selectedPlatform?.let { platform ->
            add(
                ActiveFilterChipEntry(
                    key = "active_platform",
                    label = stringResource(R.string.roadmap_active_chip_platform, platform),
                    testTag = "active_filter_platform",
                    onRemove = onClearPlatform,
                ),
            )
        }
        criteria.selectedDifficulties
            .sortedWith(compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })
            .forEach { diff ->
                add(
                    ActiveFilterChipEntry(
                        key = "active_diff_$diff",
                        label = stringResource(R.string.roadmap_active_chip_difficulty, diff),
                        testTag = "active_filter_difficulty_$diff",
                        onRemove = { onRemoveDifficulty(diff) },
                    ),
                )
            }
        criteria.selectedStatus?.let { status ->
            add(
                ActiveFilterChipEntry(
                    key = "active_status",
                    label = stringResource(R.string.roadmap_active_chip_status, status.displayLabel),
                    testTag = "active_filter_status",
                    onRemove = onClearStatus,
                ),
            )
        }
        criteria.selectedRevisit?.let { revisit ->
            add(
                ActiveFilterChipEntry(
                    key = "active_revisit",
                    label = stringResource(R.string.roadmap_active_chip_revisit, revisit.displayLabel),
                    testTag = "active_filter_revisit",
                    onRemove = onClearRevisit,
                ),
            )
        }
        if (criteria.hasNonDefaultSort) {
            add(
                ActiveFilterChipEntry(
                    key = "active_sort",
                    label = stringResource(R.string.roadmap_active_chip_sort, criteria.sortOption.shortLabel()),
                    testTag = "active_filter_sort",
                    onRemove = onResetSort,
                ),
            )
        }
    }

    if (entries.isEmpty()) return

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_filters_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = entries, key = { it.key }) { entry ->
            InputChip(
                selected = true,
                onClick = entry.onRemove,
                label = {
                    Text(
                        text = entry.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_remove_filter, entry.label),
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = InputChipDefaults.inputChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(entry.testTag),
            )
        }

        item(key = "active_clear_all") {
            FilterChip(
                selected = false,
                onClick = onClearAll,
                label = { Text(stringResource(R.string.roadmap_filter_action_clear_all)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("filter_chip_reset"),
            )
        }
    }
}
