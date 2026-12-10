package com.example.dsatracker.ui.screens.roadmap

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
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
import com.example.dsatracker.domain.model.RoadmapTopicSummary
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.components.staggeredEntrance
import com.example.dsatracker.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun PhaseDetailScreen(
    phaseName: String,
    viewModel: PhaseDetailViewModel,
    onNavigateBack: () -> Unit,
    onOpenTopic: (phaseName: String, topicName: String) -> Unit,
    onOpenProblemDetail: (problemId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.roadmap_error_no_browser)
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

    val contentState = uiState as? PhaseDetailUiState.Content
    val subtitle = when (val state = uiState) {
        is PhaseDetailUiState.Content -> stringResource(
            R.string.roadmap_phase_counts,
            state.topics.size,
            state.totalProblems,
        )
        else -> null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("phase_detail_screen"),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RoadmapTopBar(
                title = phaseName,
                subtitle = subtitle,
                onNavigateBack = onNavigateBack,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (val state = uiState) {
                    is PhaseDetailUiState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            strokeWidth = 2.5.dp,
                        )
                    }

                    is PhaseDetailUiState.Error -> {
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

                    is PhaseDetailUiState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.AutoMirrored.Outlined.ListAlt,
                                title = stringResource(R.string.roadmap_phase_empty_title),
                                body = stringResource(R.string.roadmap_phase_empty_body),
                            )
                        }
                    }

                    is PhaseDetailUiState.Content -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "phase_search_bar") {
                                RoadmapSearchBar(
                                    query = state.searchQuery,
                                    onQueryChanged = viewModel::onSearchQueryChanged,
                                    onClear = viewModel::clearSearch,
                                    placeholder = stringResource(R.string.roadmap_phase_search_placeholder),
                                )
                            }

                            if (state.isSearchActive) {
                                if (state.searchResults.isEmpty()) {
                                    item(key = "phase_search_empty") {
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
                                                    .testTag("phase_search_empty_clear_button"),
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
                                    item(key = "phase_search_results_count") {
                                        Text(
                                            text = stringResource(
                                                R.string.roadmap_search_results_count,
                                                state.searchResults.size,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("phase_search_results_count"),
                                        )
                                    }

                                    items(
                                        items = state.searchResults,
                                        key = { problem -> "phase_search_${problem.problemId}" },
                                    ) { problem ->
                                        val contextLabel = if (problem.subtopic.isNotBlank()) {
                                            "${problem.topic} · ${problem.subtopic}"
                                        } else {
                                            problem.topic
                                        }
                                        ProblemCard(
                                            problem = problem,
                                            onOpenUrl = handleOpenUrl,
                                            status = state.statusForProblem(problem.problemId),
                                            onStatusClick = if (state.activeUserId != null) {
                                                { statusSheetProblem = problem }
                                            } else {
                                                null
                                            },
                                            contextSubtitle = contextLabel,
                                            onCardClick = { onOpenProblemDetail(problem.problemId) },
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = state.topics,
                                    key = { _, topic -> "topic_${topic.topicName}" },
                                ) { index, topic ->
                                    PhaseTopicCard(
                                        index = index + 1,
                                        topic = topic,
                                        onClick = { onOpenTopic(state.phaseName, topic.topicName) },
                                        modifier = Modifier.staggeredEntrance(
                                            index = index,
                                            maxStaggerIndex = 7,
                                            staggerStepMillis = 30L,
                                            key = "phase_topic_anim_${topic.topicName}",
                                        ),
                                    )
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
private fun PhaseTopicCard(
    index: Int,
    topic: RoadmapTopicSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .pressSpringScale(interactionSource, pressedScale = 0.985f)
            .testTag("phase_topic_card_${topic.topicName}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = topic.topicName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.roadmap_subtopic_count_label, topic.subtopicCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            StatusPill(
                text = stringResource(R.string.roadmap_problem_count_short, topic.problemCount),
                isAccent = true,
            )

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_open_topic, topic.topicName),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
