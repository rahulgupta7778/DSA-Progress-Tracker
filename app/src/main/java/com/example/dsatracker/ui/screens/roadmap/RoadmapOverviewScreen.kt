package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.RoadmapPhaseSummary
import com.example.dsatracker.domain.model.RoadmapTopicSummary
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.components.staggeredEntrance
import com.example.dsatracker.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun RoadmapOverviewScreen(
    viewModel: RoadmapOverviewViewModel,
    onOpenPhase: (phaseName: String) -> Unit,
    onOpenTopic: (phaseName: String, topicName: String) -> Unit,
    onOpenSearchResult: (problem: MasterProblem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.roadmap_error_no_browser)
    var statusSheetProblem by remember { mutableStateOf<MasterProblem?>(null) }
    var activeFilterSheetMode by remember { mutableStateOf<RoadmapFilterSheetMode?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.errorFeedback.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val handleOpenUrl: (String) -> Unit = { url ->
        val opened = ExternalLinkLauncher.openProblemUrl(context, url)
        if (!opened) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(noBrowserMessage)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("roadmap_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            uiState.isLoading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    strokeWidth = 2.5.dp,
                )
            }

            uiState.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.ErrorOutline,
                        title = stringResource(R.string.roadmap_load_error_title),
                        body = uiState.errorMessage ?: stringResource(R.string.roadmap_load_error_body),
                    )
                }
            }

            uiState.isEmptyRoadmap -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    EmptyStatePanel(
                        icon = Icons.AutoMirrored.Outlined.ListAlt,
                        title = stringResource(R.string.roadmap_empty_title),
                        body = stringResource(R.string.roadmap_empty_body),
                        badgeText = stringResource(R.string.dashboard_status_not_initialized),
                    )
                }
            }

            else -> {
                val isAllProblemsMode = uiState.viewMode == RoadmapViewMode.ALL_PROBLEMS
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = if (isAllProblemsMode) {
                        Arrangement.Top
                    } else {
                        Arrangement.spacedBy(12.dp)
                    },
                ) {
                    item(key = "roadmap_header") {
                        Column(
                            modifier = if (isAllProblemsMode) Modifier.padding(bottom = 12.dp) else Modifier,
                        ) {
                            Text(
                                text = stringResource(R.string.roadmap_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.roadmap_overview_counts,
                                    uiState.phases.size,
                                    uiState.totalTopics,
                                    uiState.totalProblems,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("roadmap_overview_counts"),
                            )
                        }
                    }

                    item(key = "roadmap_view_mode_toggle") {
                        RoadmapViewModeToggle(
                            selectedMode = uiState.viewMode,
                            onSelectMode = viewModel::selectViewMode,
                            modifier = if (isAllProblemsMode) Modifier.padding(bottom = 12.dp) else Modifier,
                        )
                    }

                    item(key = "roadmap_search_bar") {
                        RoadmapSearchBar(
                            query = uiState.searchQuery,
                            onQueryChanged = viewModel::onSearchQueryChanged,
                            onClear = viewModel::clearSearch,
                            modifier = if (isAllProblemsMode) Modifier.padding(bottom = 8.dp) else Modifier,
                        )
                    }

                    item(key = "roadmap_filter_sort_bar") {
                        RoadmapFilterAndSortBar(
                            criteria = uiState.filterCriteria,
                            availableFilters = uiState.availableFilters,
                            onOpenSheet = { mode -> activeFilterSheetMode = mode },
                            modifier = if (isAllProblemsMode) Modifier.padding(bottom = 6.dp) else Modifier,
                        )
                    }

                    if (uiState.hasActiveFilters || uiState.hasNonDefaultSort) {
                        item(key = "roadmap_active_filters_strip") {
                            ActiveFiltersStrip(
                                criteria = uiState.filterCriteria,
                                onClearPhase = { viewModel.selectPhaseFilter(null) },
                                onClearTopic = { viewModel.selectTopicFilter(null) },
                                onClearSubtopic = { viewModel.selectSubtopicFilter(null) },
                                onClearPlatform = { viewModel.selectPlatformFilter(null) },
                                onRemoveDifficulty = viewModel::toggleDifficultyFilter,
                                onClearStatus = { viewModel.selectStatusFilter(null) },
                                onClearRevisit = { viewModel.selectRevisitFilter(null) },
                                onResetSort = viewModel::resetSortOption,
                                onClearAll = viewModel::clearAllFilters,
                                modifier = if (isAllProblemsMode) Modifier.padding(bottom = 6.dp) else Modifier,
                            )
                        }
                    }

                    if (isAllProblemsMode) {
                        item(key = "leetcode_showing_count") {
                            Text(
                                text = stringResource(
                                    R.string.roadmap_list_showing_count,
                                    uiState.filteredProblems.size,
                                    uiState.totalProblems,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(bottom = 10.dp)
                                    .testTag("leetcode_list_count"),
                            )
                        }

                        if (uiState.filteredProblems.isEmpty()) {
                            item(key = "leetcode_list_empty") {
                                FilterEmptyStateBlock(
                                    onClearAll = viewModel::clearAllFilters,
                                    buttonTag = "leetcode_list_empty_reset_button",
                                )
                            }
                        } else {
                            item(key = "leetcode_list_header") {
                                LeetCodeListHeaderRow()
                            }

                            itemsIndexed(
                                items = uiState.filteredProblems,
                                key = { _, problem -> "lc_list_${problem.problemId}" },
                            ) { index, problem ->
                                LeetCodeProblemListRow(
                                    problem = problem,
                                    rowIndex = index,
                                    isLastRow = index == uiState.filteredProblems.lastIndex,
                                    status = uiState.statusForProblem(problem.problemId),
                                    revisit = uiState.revisitForProblem(problem.problemId),
                                    onStatusClick = if (uiState.activeUserId != null) {
                                        { statusSheetProblem = problem }
                                    } else {
                                        null
                                    },
                                    onRowClick = { onOpenSearchResult(problem) },
                                )
                            }
                        }
                    } else if (uiState.isResultsModeActive) {
                        if (uiState.filteredProblems.isEmpty()) {
                            item(key = "search_empty") {
                                FilterEmptyStateBlock(
                                    onClearAll = viewModel::clearAllFilters,
                                    buttonTag = "roadmap_search_empty_clear_button",
                                )
                            }
                        } else {
                            item(key = "search_results_count") {
                                Text(
                                    text = stringResource(
                                        R.string.roadmap_list_showing_count,
                                        uiState.filteredProblems.size,
                                        uiState.totalProblems,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("roadmap_search_results_count"),
                                )
                            }

                            items(
                                items = uiState.filteredProblems,
                                key = { problem -> "search_${problem.problemId}" },
                            ) { problem ->
                                val contextLabel = if (problem.subtopic.isNotBlank()) {
                                    "${problem.topic} · ${problem.subtopic}"
                                } else {
                                    problem.topic
                                }
                                ProblemCard(
                                    problem = problem,
                                    onOpenUrl = handleOpenUrl,
                                    status = uiState.statusForProblem(problem.problemId),
                                    revisit = uiState.revisitForProblem(problem.problemId),
                                    onStatusClick = if (uiState.activeUserId != null) {
                                        { statusSheetProblem = problem }
                                    } else {
                                        null
                                    },
                                    contextSubtitle = contextLabel,
                                    onCardClick = { onOpenSearchResult(problem) },
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = uiState.phases,
                            key = { _, phase -> "phase_${phase.phaseIndex}_${phase.phaseName}" },
                        ) { index, phase ->
                            PhaseOverviewCard(
                                phase = phase,
                                onOpenPhase = { onOpenPhase(phase.phaseName) },
                                onOpenTopic = { topic -> onOpenTopic(phase.phaseName, topic.topicName) },
                                modifier = Modifier.staggeredEntrance(
                                    index = index,
                                    maxStaggerIndex = 7,
                                    staggerStepMillis = 32L,
                                    key = "phase_card_anim_${phase.phaseIndex}",
                                ),
                            )
                        }
                    }
                }
            }
        }

        val activeSheetProblem = statusSheetProblem
        if (activeSheetProblem != null) {
            QuickStatusPickerBottomSheet(
                problem = activeSheetProblem,
                currentStatus = uiState.statusForProblem(activeSheetProblem.problemId),
                onSelectStatus = { selected ->
                    viewModel.updateProblemStatus(activeSheetProblem.problemId, selected)
                    statusSheetProblem = null
                },
                onDismiss = { statusSheetProblem = null },
            )
        }

        val sheetMode = activeFilterSheetMode
        if (sheetMode != null) {
            RoadmapFilterBottomSheet(
                mode = sheetMode,
                criteria = uiState.filterCriteria,
                availableFilters = uiState.availableFilters,
                matchingCount = uiState.filteredProblems.size,
                onSelectPhase = viewModel::selectPhaseFilter,
                onSelectTopic = viewModel::selectTopicFilter,
                onSelectSubtopic = viewModel::selectSubtopicFilter,
                onSelectPlatform = viewModel::selectPlatformFilter,
                onToggleDifficulty = viewModel::toggleDifficultyFilter,
                onClearDifficulty = viewModel::clearDifficultyFilter,
                onSelectStatus = viewModel::selectStatusFilter,
                onSelectRevisit = viewModel::selectRevisitFilter,
                onSelectSort = viewModel::selectSortOption,
                onClearAll = viewModel::clearAllFilters,
                onDismiss = { activeFilterSheetMode = null },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}

@Composable
private fun FilterEmptyStateBlock(
    onClearAll: () -> Unit,
    buttonTag: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyStatePanel(
            icon = Icons.Outlined.SearchOff,
            title = stringResource(R.string.roadmap_list_empty_title),
            body = stringResource(R.string.roadmap_list_empty_body),
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onClearAll,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(buttonTag),
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                text = stringResource(R.string.roadmap_filter_action_clear_all),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhaseOverviewCard(
    phase: RoadmapPhaseSummary,
    onOpenPhase: () -> Unit,
    onOpenTopic: (RoadmapTopicSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("phase_card_${phase.phaseIndex}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPhase)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = phase.phaseIndex.toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = phase.phaseName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(
                            R.string.roadmap_phase_counts,
                            phase.topicCount,
                            phase.problemCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_open_phase, phase.phaseName),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (phase.topics.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    phase.topics.forEach { topic ->
                        TopicQuickChip(
                            topic = topic,
                            onClick = { onOpenTopic(topic) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicQuickChip(
    topic: RoadmapTopicSummary,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .pressSpringScale(interactionSource, pressedScale = 0.96f)
            .testTag("overview_topic_chip_${topic.topicName}"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = topic.topicName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = topic.problemCount.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
