package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.RoadmapSubtopicGroup
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.components.staggeredEntrance
import kotlinx.coroutines.launch

@Composable
fun TopicProblemsScreen(
    phaseName: String,
    topicName: String,
    viewModel: TopicProblemsViewModel,
    onNavigateBack: () -> Unit,
    onOpenProblemDetail: (problemId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.roadmap_error_no_browser)
    val listState = rememberLazyListState()
    var hasScrolledToTarget by rememberSaveable(phaseName, topicName) { mutableStateOf(false) }
    var statusSheetProblem by remember { mutableStateOf<MasterProblem?>(null) }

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

    val contentState = uiState as? TopicProblemsUiState.Content
    LaunchedEffect(contentState?.highlightedProblemId, contentState?.subtopics, contentState?.isSearchActive) {
        val state = contentState ?: return@LaunchedEffect
        val targetId = state.highlightedProblemId ?: return@LaunchedEffect
        if (hasScrolledToTarget || state.isSearchActive) return@LaunchedEffect

        // Compute flat LazyColumn index: item 0 is search bar, item 1 is summary header, followed by subtopic headers & expanded problems
        var flatIndex = 2
        for (group in state.subtopics) {
            flatIndex += 1 // subtopic header
            val isExpanded = group.subtopicName !in state.collapsedSubtopics
            if (isExpanded) {
                for (problem in group.problems) {
                    if (problem.problemId == targetId) {
                        listState.scrollToItem(flatIndex)
                        hasScrolledToTarget = true
                        return@LaunchedEffect
                    }
                    flatIndex += 1
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("topic_problems_screen"),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RoadmapTopBar(
                title = topicName,
                subtitle = phaseName,
                onNavigateBack = onNavigateBack,
                trailingAction = if (contentState != null && !contentState.isSearchActive && contentState.subtopics.size > 1) {
                    {
                        IconButton(
                            onClick = viewModel::toggleExpandOrCollapseAll,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("toggle_all_subtopics_button"),
                        ) {
                            Icon(
                                imageVector = if (contentState.areAllCollapsed) {
                                    Icons.Outlined.UnfoldMore
                                } else {
                                    Icons.Outlined.UnfoldLess
                                },
                                contentDescription = if (contentState.areAllCollapsed) {
                                    stringResource(R.string.cd_expand_all_subtopics)
                                } else {
                                    stringResource(R.string.cd_collapse_all_subtopics)
                                },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    null
                },
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (val state = uiState) {
                    is TopicProblemsUiState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            strokeWidth = 2.5.dp,
                        )
                    }

                    is TopicProblemsUiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Outlined.ErrorOutline,
                                title = stringResource(R.string.roadmap_load_error_title),
                                body = state.message,
                            )
                        }
                    }

                    is TopicProblemsUiState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.AutoMirrored.Outlined.ListAlt,
                                title = stringResource(R.string.roadmap_topic_empty_title),
                                body = stringResource(R.string.roadmap_topic_empty_body),
                            )
                        }
                    }

                    is TopicProblemsUiState.Content -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item(key = "topic_search_bar") {
                                RoadmapSearchBar(
                                    query = state.searchQuery,
                                    onQueryChanged = viewModel::onSearchQueryChanged,
                                    onClear = viewModel::clearSearch,
                                    placeholder = stringResource(
                                        R.string.roadmap_topic_search_placeholder,
                                        topicName,
                                    ),
                                )
                            }

                            item(key = "topic_summary_bar") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (state.isSearchActive) {
                                            stringResource(
                                                R.string.roadmap_search_results_count,
                                                state.matchingProblemCount,
                                            )
                                        } else {
                                            stringResource(
                                                R.string.roadmap_topic_counts,
                                                state.subtopics.size,
                                                state.totalProblems,
                                            )
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("topic_summary_counts"),
                                    )
                                }
                            }

                            if (state.isSearchActive && state.subtopics.isEmpty()) {
                                item(key = "topic_search_empty") {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        EmptyStatePanel(
                                            icon = Icons.Outlined.SearchOff,
                                            title = stringResource(R.string.roadmap_search_empty_title),
                                            body = stringResource(
                                                R.string.roadmap_search_empty_body,
                                                state.searchQuery.trim(),
                                            ),
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        OutlinedButton(
                                            onClick = viewModel::clearSearch,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("topic_search_empty_clear_button"),
                                            shape = MaterialTheme.shapes.small,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.roadmap_action_clear_search),
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                        }
                                    }
                                }
                            } else {
                                state.subtopics.forEach { group ->
                                    val isExpanded = group.subtopicName !in state.collapsedSubtopics

                                    item(key = "subtopic_header_${group.subtopicName}") {
                                        SubtopicSectionHeader(
                                            group = group,
                                            isExpanded = isExpanded,
                                            onToggle = { viewModel.toggleSubtopic(group.subtopicName) },
                                        )
                                    }

                                    if (isExpanded) {
                                        itemsIndexed(
                                            items = group.problems,
                                            key = { _, problem -> "problem_${problem.problemId}" },
                                        ) { index, problem ->
                                            ProblemCard(
                                                problem = problem,
                                                onOpenUrl = handleOpenUrl,
                                                status = state.statusForProblem(problem.problemId),
                                                onStatusClick = if (state.activeUserId != null) {
                                                    { statusSheetProblem = problem }
                                                } else {
                                                    null
                                                },
                                                isHighlighted = problem.problemId == state.highlightedProblemId,
                                                onCardClick = { onOpenProblemDetail(problem.problemId) },
                                                modifier = Modifier.staggeredEntrance(
                                                    index = index,
                                                    maxStaggerIndex = 6,
                                                    staggerStepMillis = 26L,
                                                    key = "topic_problem_${problem.problemId}",
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val activeSheetProblem = statusSheetProblem
        if (activeSheetProblem != null && contentState != null) {
            QuickStatusPickerBottomSheet(
                problem = activeSheetProblem,
                currentStatus = contentState.statusForProblem(activeSheetProblem.problemId),
                onSelectStatus = { selected ->
                    viewModel.updateProblemStatus(activeSheetProblem.problemId, selected)
                    statusSheetProblem = null
                },
                onDismiss = { statusSheetProblem = null },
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
private fun SubtopicSectionHeader(
    group: RoadmapSubtopicGroup,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "subtopic_chevron_rotation",
    )

    Surface(
        onClick = onToggle,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .heightIn(min = 48.dp)
            .pressSpringScale(interactionSource, pressedScale = 0.985f)
            .testTag("subtopic_header_${group.subtopicName}"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = group.subtopicName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            StatusPill(
                text = stringResource(R.string.roadmap_problem_count_short, group.problemCount),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = if (isExpanded) {
                    stringResource(R.string.cd_collapse_subtopic, group.subtopicName)
                } else {
                    stringResource(R.string.cd_expand_subtopic, group.subtopicName)
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}
