package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PlatformIdentifier
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.EmptyStatePanel
import com.example.dsatracker.ui.components.KeyValueRow
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun ProblemDetailScreen(
    viewModel: ProblemDetailViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val noBrowserMessage = stringResource(R.string.roadmap_error_no_browser)
    val notesSavedMessage = stringResource(R.string.problem_detail_feedback_notes_saved)
    val notesClearedMessage = stringResource(R.string.problem_detail_feedback_notes_cleared)
    val saveErrorFallback = stringResource(R.string.problem_detail_error_save_failed)
    val noActiveUserMessage = stringResource(R.string.problem_detail_no_active_user)

    LaunchedEffect(viewModel) {
        viewModel.feedback.collect { event ->
            val message = when (event) {
                ProblemDetailFeedback.NotesSaved -> notesSavedMessage
                ProblemDetailFeedback.NotesCleared -> notesClearedMessage
                is ProblemDetailFeedback.SaveError -> event.message ?: saveErrorFallback
                ProblemDetailFeedback.NoActiveUser -> noActiveUserMessage
            }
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

    val contentState = uiState as? ProblemDetailUiState.Content

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("problem_detail_screen"),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RoadmapTopBar(
                title = stringResource(R.string.problem_detail_title),
                subtitle = contentState?.problem?.phase,
                onNavigateBack = onNavigateBack,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (val state = uiState) {
                    ProblemDetailUiState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            strokeWidth = 2.5.dp,
                        )
                    }

                    ProblemDetailUiState.NotFound -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.AutoMirrored.Outlined.ListAlt,
                                title = stringResource(R.string.problem_detail_not_found_title),
                                body = stringResource(R.string.problem_detail_not_found_body),
                            )
                        }
                    }

                    is ProblemDetailUiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Outlined.ErrorOutline,
                                title = stringResource(R.string.problem_detail_load_error_title),
                                body = state.message,
                            )
                        }
                    }

                    is ProblemDetailUiState.Content -> {
                        ProblemDetailContent(
                            state = state,
                            onSelectStatus = viewModel::selectStatus,
                            onSelectRevisit = viewModel::selectRevisit,
                            onNotesChanged = viewModel::onNotesDraftChanged,
                            onSaveNotes = viewModel::saveNotes,
                            onClearNotes = viewModel::clearNotes,
                            onOpenUrl = handleOpenUrl,
                        )
                    }
                }
            }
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
private fun ProblemDetailContent(
    state: ProblemDetailUiState.Content,
    onSelectStatus: (ProblemStatus) -> Unit,
    onSelectRevisit: (RevisitStatus) -> Unit,
    onNotesChanged: (String) -> Unit,
    onSaveNotes: () -> Unit,
    onClearNotes: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "problem_info") {
            ProblemInformationCard(
                problem = state.problem,
                onOpenUrl = onOpenUrl,
            )
        }

        item(key = "status_section") {
            ProblemStatusSectionCard(
                selectedStatus = state.status,
                onSelectStatus = onSelectStatus,
            )
        }

        item(key = "revisit_section") {
            RevisitStatusSectionCard(
                selectedRevisit = state.revisit,
                onSelectRevisit = onSelectRevisit,
            )
        }

        item(key = "notes_section") {
            PersonalNotesSectionCard(
                notesDraft = state.notesDraft,
                savedNotes = state.savedNotes,
                hasUnsavedNotes = state.hasUnsavedNotes,
                canClearNotes = state.canClearNotes,
                isSavingNotes = state.isSavingNotes,
                onNotesChanged = onNotesChanged,
                onSaveNotes = onSaveNotes,
                onClearNotes = onClearNotes,
            )
        }
    }
}

@Composable
private fun ProblemInformationCard(
    problem: MasterProblem,
    onOpenUrl: (String) -> Unit,
) {
    val validUrl = problem.problemUrl?.takeIf { PlatformIdentifier.isValidHttpUrl(it) }
    val serialLabel = if (problem.subSerialNo.isNotBlank()) {
        stringResource(R.string.roadmap_serial_with_sub, problem.serialNo, problem.subSerialNo)
    } else {
        stringResource(R.string.roadmap_serial_only, problem.serialNo)
    }

    DsaCard(
        modifier = Modifier.testTag("problem_detail_info_card"),
        contentPadding = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = serialLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("problem_detail_serial"),
            )
            DifficultyBadge(difficulty = problem.difficulty)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = problem.problemName,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("problem_detail_name"),
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        KeyValueRow(
            label = stringResource(R.string.problem_detail_label_serial),
            value = "#${problem.serialNo}",
            showDivider = true,
        )

        if (problem.subSerialNo.isNotBlank()) {
            KeyValueRow(
                label = stringResource(R.string.problem_detail_label_sub_serial),
                value = problem.subSerialNo,
                showDivider = true,
            )
        }

        KeyValueRow(
            label = stringResource(R.string.problem_detail_label_topic),
            value = problem.topic,
            showDivider = true,
        )

        KeyValueRow(
            label = stringResource(R.string.problem_detail_label_subtopic),
            value = problem.subtopic.ifBlank { "—" },
            showDivider = true,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.problem_detail_label_platform),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PlatformBadge(platform = problem.platform)
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(12.dp))

        if (validUrl != null) {
            Text(
                text = stringResource(R.string.problem_detail_label_url),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = validUrl,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("problem_detail_url_text"),
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { onOpenUrl(validUrl) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("problem_detail_open_link_button"),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = stringResource(R.string.roadmap_action_open_problem),
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("problem_detail_link_unavailable"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LinkOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.roadmap_link_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProblemStatusSectionCard(
    selectedStatus: ProblemStatus,
    onSelectStatus: (ProblemStatus) -> Unit,
) {
    DsaCard(
        modifier = Modifier.testTag("problem_detail_status_card"),
        contentPadding = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.problem_detail_section_status),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            ProblemStatusBadge(status = selectedStatus)
        }

        Spacer(modifier = Modifier.height(12.dp))

        val haptics = LocalHapticFeedback.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProblemStatus.entries.forEach { option ->
                TrackingOptionRow(
                    label = option.displayLabel,
                    selected = option == selectedStatus,
                    onClick = {
                        val feedback = if (option == ProblemStatus.DONE) {
                            HapticFeedbackType.LongPress
                        } else {
                            HapticFeedbackType.TextHandleMove
                        }
                        haptics.performHapticFeedback(feedback)
                        onSelectStatus(option)
                    },
                    testTag = "status_option_${option.name.lowercase()}",
                )
            }
        }
    }
}

@Composable
private fun RevisitStatusSectionCard(
    selectedRevisit: RevisitStatus,
    onSelectRevisit: (RevisitStatus) -> Unit,
) {
    DsaCard(
        modifier = Modifier.testTag("problem_detail_revisit_card"),
        contentPadding = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.problem_detail_section_revisit),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            RevisitStatusBadge(revisit = selectedRevisit)
        }

        Spacer(modifier = Modifier.height(12.dp))

        val haptics = LocalHapticFeedback.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RevisitStatus.entries.forEach { option ->
                TrackingOptionRow(
                    label = option.displayLabel,
                    selected = option == selectedRevisit,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRevisit(option)
                    },
                    testTag = "revisit_option_${option.name.lowercase()}",
                )
            }
        }
    }
}

@Composable
private fun PersonalNotesSectionCard(
    notesDraft: String,
    savedNotes: String,
    hasUnsavedNotes: Boolean,
    canClearNotes: Boolean,
    isSavingNotes: Boolean,
    onNotesChanged: (String) -> Unit,
    onSaveNotes: () -> Unit,
    onClearNotes: () -> Unit,
) {
    DsaCard(
        modifier = Modifier.testTag("problem_detail_notes_card"),
        contentPadding = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.problem_detail_section_notes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            when {
                hasUnsavedNotes -> StatusPill(
                    text = stringResource(R.string.problem_detail_notes_unsaved_badge),
                    isAccent = true,
                )
                savedNotes.isNotEmpty() -> StatusPill(
                    text = stringResource(R.string.problem_detail_notes_saved_badge),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = notesDraft,
            onValueChange = onNotesChanged,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("problem_detail_notes_input"),
            minLines = 4,
            maxLines = 10,
            shape = MaterialTheme.shapes.small,
            placeholder = {
                Text(
                    text = stringResource(R.string.problem_detail_notes_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.background,
                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onClearNotes,
                enabled = canClearNotes && !isSavingNotes,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("problem_detail_clear_notes_button"),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = stringResource(R.string.problem_detail_action_clear_notes),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            val haptics = LocalHapticFeedback.current
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSaveNotes()
                },
                enabled = hasUnsavedNotes && !isSavingNotes,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("problem_detail_save_notes_button"),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = stringResource(R.string.problem_detail_action_save_notes),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
internal fun TrackingOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = tween(durationMillis = 180),
        label = "tracking_option_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(durationMillis = 180),
        label = "tracking_option_border",
    )
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
