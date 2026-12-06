package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.AvailableFilterOptions
import com.example.dsatracker.domain.model.ProblemFilterCriteria
import com.example.dsatracker.domain.model.ProblemSortOption
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.ui.theme.MonoFontFamily

/**
 * Unified Material 3 ModalBottomSheet handling both the complete Filters & Sort panel
 * and focused quick-pick modes (Sort, Status, Platform, Difficulty) without spawning
 * nested Popup windows.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoadmapFilterBottomSheet(
    mode: RoadmapFilterSheetMode,
    criteria: ProblemFilterCriteria,
    availableFilters: AvailableFilterOptions,
    matchingCount: Int,
    onSelectPhase: (String?) -> Unit,
    onSelectTopic: (String?) -> Unit,
    onSelectSubtopic: (String?) -> Unit,
    onSelectPlatform: (String?) -> Unit,
    onToggleDifficulty: (String) -> Unit,
    onClearDifficulty: () -> Unit,
    onSelectStatus: (ProblemStatus?) -> Unit,
    onSelectRevisit: (RevisitStatus?) -> Unit,
    onSelectSort: (ProblemSortOption) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

    val sheetTitle = when (mode) {
        RoadmapFilterSheetMode.ALL_FILTERS -> stringResource(R.string.roadmap_filter_sheet_title)
        RoadmapFilterSheetMode.SORT -> stringResource(R.string.roadmap_filter_section_sort)
        RoadmapFilterSheetMode.STATUS -> stringResource(R.string.roadmap_filter_section_status)
        RoadmapFilterSheetMode.PLATFORM -> stringResource(R.string.roadmap_filter_section_platform)
        RoadmapFilterSheetMode.DIFFICULTY -> stringResource(R.string.roadmap_filter_section_difficulty)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("roadmap_filter_bottom_sheet"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sheetTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (mode == RoadmapFilterSheetMode.ALL_FILTERS) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.roadmap_filter_sheet_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("filter_sheet_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_filter_sheet),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            when (mode) {
                RoadmapFilterSheetMode.SORT -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ProblemSortOption.entries.forEach { option ->
                            TrackingOptionRow(
                                label = option.displayLabel(),
                                selected = option == criteria.sortOption,
                                onClick = {
                                    onSelectSort(option)
                                    onDismiss()
                                },
                                testTag = "sort_option_${option.name.lowercase()}",
                            )
                        }
                    }
                }

                RoadmapFilterSheetMode.STATUS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TrackingOptionRow(
                            label = stringResource(R.string.roadmap_filter_option_all),
                            selected = criteria.selectedStatus == null,
                            onClick = {
                                onSelectStatus(null)
                                onDismiss()
                            },
                            testTag = "sheet_status_all",
                        )
                        ProblemStatus.entries.forEach { status ->
                            TrackingOptionRow(
                                label = status.displayLabel,
                                selected = criteria.selectedStatus == status,
                                onClick = {
                                    onSelectStatus(status)
                                    onDismiss()
                                },
                                testTag = "sheet_status_${status.name.lowercase()}",
                            )
                        }
                    }
                }

                RoadmapFilterSheetMode.PLATFORM -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TrackingOptionRow(
                            label = stringResource(R.string.roadmap_filter_option_all),
                            selected = criteria.selectedPlatform == null,
                            onClick = {
                                onSelectPlatform(null)
                                onDismiss()
                            },
                            testTag = "sheet_platform_all",
                        )
                        availableFilters.platforms.forEach { platform ->
                            TrackingOptionRow(
                                label = platform,
                                selected = criteria.selectedPlatform == platform,
                                onClick = {
                                    onSelectPlatform(platform)
                                    onDismiss()
                                },
                                testTag = "sheet_platform_${platform.lowercase()}",
                            )
                        }
                    }
                }

                RoadmapFilterSheetMode.DIFFICULTY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.roadmap_filter_difficulty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            availableFilters.difficulties.forEach { diff ->
                                val isSelected = diff in criteria.selectedDifficulties
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onToggleDifficulty(diff) },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.roadmap_difficulty_value, diff),
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = MonoFontFamily,
                                            ),
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    colors = chipColors,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sheet_difficulty_$diff"),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onClearDifficulty,
                                enabled = criteria.selectedDifficulties.isNotEmpty(),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.roadmap_filter_option_all))
                            }
                            Button(
                                onClick = onDismiss,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.roadmap_filter_action_apply_count, matchingCount),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                RoadmapFilterSheetMode.ALL_FILTERS -> {
                    FullFiltersSheetBody(
                        criteria = criteria,
                        availableFilters = availableFilters,
                        matchingCount = matchingCount,
                        chipColors = chipColors,
                        onSelectPhase = onSelectPhase,
                        onSelectTopic = onSelectTopic,
                        onSelectSubtopic = onSelectSubtopic,
                        onSelectPlatform = onSelectPlatform,
                        onToggleDifficulty = onToggleDifficulty,
                        onSelectStatus = onSelectStatus,
                        onSelectRevisit = onSelectRevisit,
                        onSelectSort = onSelectSort,
                        onClearAll = onClearAll,
                        onDismiss = onDismiss,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullFiltersSheetBody(
    criteria: ProblemFilterCriteria,
    availableFilters: AvailableFilterOptions,
    matchingCount: Int,
    chipColors: androidx.compose.material3.SelectableChipColors,
    onSelectPhase: (String?) -> Unit,
    onSelectTopic: (String?) -> Unit,
    onSelectSubtopic: (String?) -> Unit,
    onSelectPlatform: (String?) -> Unit,
    onToggleDifficulty: (String) -> Unit,
    onSelectStatus: (ProblemStatus?) -> Unit,
    onSelectRevisit: (RevisitStatus?) -> Unit,
    onSelectSort: (ProblemSortOption) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // 1. Roadmap Location (in-sheet expandable panels — no nested Pop-Up Windows)
            if (availableFilters.phases.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterSectionHeading(
                        title = stringResource(R.string.roadmap_filter_section_location),
                    )

                    ExpandableHierarchySelector(
                        label = stringResource(R.string.roadmap_filter_label_phase),
                        selectedValue = criteria.selectedPhase,
                        placeholder = stringResource(R.string.roadmap_filter_all_phases),
                        options = availableFilters.phases,
                        onSelect = onSelectPhase,
                        testTag = "filter_dropdown_phase",
                    )

                    ExpandableHierarchySelector(
                        label = stringResource(R.string.roadmap_filter_label_topic),
                        selectedValue = criteria.selectedTopic,
                        placeholder = stringResource(R.string.roadmap_filter_all_topics),
                        options = availableFilters.topics,
                        onSelect = onSelectTopic,
                        testTag = "filter_dropdown_topic",
                    )

                    if (availableFilters.subtopics.isNotEmpty()) {
                        ExpandableHierarchySelector(
                            label = stringResource(R.string.roadmap_filter_label_subtopic),
                            selectedValue = criteria.selectedSubtopic,
                            placeholder = stringResource(R.string.roadmap_filter_all_subtopics),
                            options = availableFilters.subtopics,
                            onSelect = onSelectSubtopic,
                            testTag = "filter_dropdown_subtopic",
                        )
                    }
                }
            }

            // 2. Platform
            if (availableFilters.platforms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterSectionHeading(
                        title = stringResource(R.string.roadmap_filter_section_platform),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        availableFilters.platforms.forEach { platform ->
                            val isSelected = criteria.selectedPlatform == platform
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    onSelectPlatform(if (isSelected) null else platform)
                                },
                                label = { Text(platform) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                colors = chipColors,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sheet_platform_${platform.lowercase()}"),
                            )
                        }
                    }
                }
            }

            // 3. Difficulty (1–5 multi-select)
            if (availableFilters.difficulties.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterSectionHeading(
                        title = stringResource(R.string.roadmap_filter_section_difficulty),
                    )
                    Text(
                        text = stringResource(R.string.roadmap_filter_difficulty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        availableFilters.difficulties.forEach { diff ->
                            val isSelected = diff in criteria.selectedDifficulties
                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleDifficulty(diff) },
                                label = {
                                    Text(
                                        text = diff,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = MonoFontFamily,
                                        ),
                                    )
                                },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                colors = chipColors,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sheet_difficulty_$diff"),
                            )
                        }
                    }
                }
            }

            // 4. Problem Status (exact 5 workbook values)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterSectionHeading(
                    title = stringResource(R.string.roadmap_filter_section_status),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProblemStatus.entries.forEach { status ->
                        val isSelected = criteria.selectedStatus == status
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onSelectStatus(if (isSelected) null else status)
                            },
                            label = { Text(status.displayLabel) },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = chipColors,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sheet_status_${status.name.lowercase()}"),
                        )
                    }
                }
            }

            // 5. Revisit Status (exact 4 workbook values)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterSectionHeading(
                    title = stringResource(R.string.roadmap_filter_section_revisit),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RevisitStatus.entries.forEach { revisit ->
                        val isSelected = criteria.selectedRevisit == revisit
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onSelectRevisit(if (isSelected) null else revisit)
                            },
                            label = { Text(revisit.displayLabel) },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = chipColors,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sheet_revisit_${revisit.name.lowercase()}"),
                        )
                    }
                }
            }

            // 6. Sort Order
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterSectionHeading(
                    title = stringResource(R.string.roadmap_filter_section_sort),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProblemSortOption.entries.forEach { option ->
                        TrackingOptionRow(
                            label = option.displayLabel(),
                            selected = option == criteria.sortOption,
                            onClick = { onSelectSort(option) },
                            testTag = "sheet_sort_${option.name.lowercase()}",
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onClearAll,
                enabled = criteria.isAnyCriteriaActive,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("filter_sheet_clear_all_button"),
            ) {
                Text(
                    text = stringResource(R.string.roadmap_filter_action_clear_all),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Button(
                onClick = onDismiss,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .weight(1.4f)
                    .heightIn(min = 48.dp)
                    .testTag("filter_sheet_apply_button"),
            ) {
                Text(
                    text = stringResource(R.string.roadmap_filter_action_apply_count, matchingCount),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FilterSectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/**
 * In-sheet expandable hierarchy selector (Phase / Topic / Subtopic) rendering directly
 * inside the sheet surface without creating nested Android Popup windows.
 */
@Composable
private fun ExpandableHierarchySelector(
    label: String,
    selectedValue: String?,
    placeholder: String,
    options: List<String>,
    onSelect: (String?) -> Unit,
    testTag: String,
) {
    var expanded by remember(options) { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.small,
        color = if (selectedValue != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selectedValue != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = selectedValue ?: placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selectedValue != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            HierarchyOptionRow(
                                text = placeholder,
                                selected = selectedValue == null,
                                onClick = {
                                    onSelect(null)
                                    expanded = false
                                },
                            )
                            options.forEach { option ->
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                HierarchyOptionRow(
                                    text = option,
                                    selected = option == selectedValue,
                                    onClick = {
                                        onSelect(option)
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HierarchyOptionRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
