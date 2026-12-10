package com.example.dsatracker.ui.screens.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.ui.components.ActivityHeatmapCard
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.SectionHeader
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.staggeredEntrance

@Composable
fun ProgressDashboardScreen(
    viewModel: ProgressDashboardViewModel,
    onOpenPhase: (phaseName: String) -> Unit,
    onOpenTopic: (phaseName: String, topicName: String) -> Unit,
    onOpenProblem: (problemId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("progress_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (val state = uiState) {
            is ProgressDashboardUiState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    strokeWidth = 2.5.dp,
                )
            }

            is ProgressDashboardUiState.NoActiveUser -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.PersonOutline,
                        title = stringResource(R.string.progress_no_user_title),
                        body = stringResource(R.string.progress_no_user_body),
                    )
                }
            }

            is ProgressDashboardUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.ErrorOutline,
                        title = stringResource(R.string.progress_load_error_title),
                        body = state.message,
                    )
                }
            }

            is ProgressDashboardUiState.EmptyRoadmap -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Insights,
                        title = stringResource(R.string.progress_empty_title),
                        body = stringResource(R.string.progress_empty_body),
                        badgeText = stringResource(R.string.dashboard_status_not_initialized),
                    )
                }
            }

            is ProgressDashboardUiState.Content -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "progress_header") {
                        Column {
                            Text(
                                text = stringResource(R.string.progress_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(
                                    R.string.progress_subtitle_for_user,
                                    state.user.name,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("progress_user_subtitle"),
                            )
                        }
                    }

                    // Section 1: Overall Progress
                    item(key = "section_overall_progress") {
                        OverallProgressCard(
                            analytics = state.analytics,
                            modifier = Modifier.staggeredEntrance(index = 0, key = "progress_overall"),
                        )
                    }

                    // Section 1b: Daily Activity Heatmap & Consistency Tracker
                    item(key = "section_activity_heatmap") {
                        ActivityHeatmapCard(
                            summary = state.analytics.activityConsistency,
                            modifier = Modifier.staggeredEntrance(index = 1, key = "progress_heatmap"),
                        )
                    }

                    // Section 2: Status Distribution
                    item(key = "section_status_header") {
                        Spacer(modifier = Modifier.height(4.dp))
                        SectionHeader(
                            title = stringResource(R.string.progress_section_status_distribution),
                        )
                    }

                    item(key = "section_status_distribution") {
                        StatusDistributionCard(
                            distribution = state.analytics.statusDistribution,
                            totalProblems = state.analytics.totalProblems,
                            modifier = Modifier.staggeredEntrance(index = 2, key = "progress_status"),
                        )
                    }

                    // Platform Progress
                    if (state.analytics.platformProgress.isNotEmpty()) {
                        item(key = "section_platform_header") {
                            Spacer(modifier = Modifier.height(4.dp))
                            SectionHeader(
                                title = stringResource(R.string.progress_section_platform_progress),
                                trailing = {
                                    StatusPill(
                                        text = stringResource(
                                            R.string.progress_platform_count_pill,
                                            state.analytics.platformProgress.size,
                                        ),
                                    )
                                },
                            )
                        }

                        item(key = "section_platform_progress") {
                            PlatformProgressCard(
                                platforms = state.analytics.platformProgress,
                                modifier = Modifier.staggeredEntrance(index = 3, key = "progress_platform"),
                            )
                        }
                    }

                    // Section 3: Phase Progress
                    item(key = "section_phase_header") {
                        Spacer(modifier = Modifier.height(4.dp))
                        SectionHeader(
                            title = stringResource(R.string.progress_section_phase_progress),
                            trailing = {
                                StatusPill(
                                    text = stringResource(
                                        R.string.progress_phase_count_pill,
                                        state.analytics.phaseProgress.size,
                                    ),
                                )
                            },
                        )
                    }

                    itemsIndexed(
                        items = state.analytics.phaseProgress,
                        key = { _, phase -> "progress_phase_${phase.phaseIndex}_${phase.phaseName}" },
                    ) { index, phase ->
                        PhaseProgressCard(
                            phase = phase,
                            onClick = { onOpenPhase(phase.phaseName) },
                            modifier = Modifier.staggeredEntrance(
                                index = index,
                                maxStaggerIndex = 6,
                                staggerStepMillis = 28L,
                                key = "progress_phase_anim_${phase.phaseIndex}",
                            ),
                        )
                    }

                    // Section 4: Topic Progress (expandable to prevent dashboard overcrowding)
                    item(key = "section_topic_progress") {
                        Spacer(modifier = Modifier.height(4.dp))
                        TopicProgressExpandableCard(
                            topics = state.analytics.topicProgress,
                            isExpanded = state.isTopicsExpanded,
                            onToggleExpanded = viewModel::toggleTopicsExpanded,
                            onOpenTopic = onOpenTopic,
                        )
                    }

                    // Section 5: Revisit Overview
                    item(key = "section_revisit_header") {
                        Spacer(modifier = Modifier.height(4.dp))
                        SectionHeader(
                            title = stringResource(R.string.progress_section_revisit_overview),
                        )
                    }

                    item(key = "section_revisit_overview") {
                        RevisitOverviewCard(
                            analytics = state.analytics,
                            expandedRevisitFilter = state.expandedRevisitFilter,
                            onToggleRevisitFilter = viewModel::toggleRevisitProblemList,
                            onOpenProblem = onOpenProblem,
                        )
                    }
                }
            }
        }
    }
}
