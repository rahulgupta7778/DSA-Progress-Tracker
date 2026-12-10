package com.example.dsatracker.ui.screens.roadmap

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PlatformIdentifier
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.ui.components.pressSpringScale
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import com.example.dsatracker.ui.theme.MonoFontFamily

@Composable
fun RoadmapTopBar(
    title: String,
    subtitle: String?,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("roadmap_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailingAction != null) {
                Spacer(modifier = Modifier.width(4.dp))
                trailingAction()
            }
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
fun RoadmapSearchBar(
    query: String,
    onQueryChanged: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.roadmap_search_placeholder),
) {
    val focusManager = LocalFocusManager.current

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChanged,
        modifier = modifier
            .fillMaxWidth()
            .testTag("roadmap_search_input"),
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("roadmap_search_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = { focusManager.clearFocus() },
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

/**
 * Color-coded platform badge reflecting actual platform values present in the authentic dataset.
 */
@Composable
fun PlatformBadge(
    platform: String,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalDsaStatusColors.current
    val normalized = platform.trim().lowercase()
    val (bgColor, textColor, borderColor) = when {
        normalized.contains("leetcode") -> Triple(
            statusColors.leetCode.container,
            statusColors.leetCode.content,
            null,
        )
        normalized.contains("geeksforgeeks") || normalized == "gfg" -> Triple(
            statusColors.geeksForGeeks.container,
            statusColors.geeksForGeeks.content,
            null,
        )
        normalized.contains("codeforces") -> Triple(
            statusColors.codeforces.container,
            statusColors.codeforces.content,
            null,
        )
        normalized.contains("cses") || normalized.contains("interviewbit") -> Triple(
            statusColors.cses.container,
            statusColors.cses.content,
            null,
        )
        normalized.contains("hackerrank") || normalized.contains("hackerearth") -> Triple(
            statusColors.hackerRank.container,
            statusColors.hackerRank.content,
            null,
        )
        normalized.contains("naukri") || normalized.contains("coding ninjas") || normalized.contains("code360") -> Triple(
            statusColors.naukri.container,
            statusColors.naukri.content,
            null,
        )
        platform.isNotBlank() -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            null,
        )
        else -> Triple(
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = borderColor?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            text = platform.ifBlank { PlatformIdentifier.PLATFORM_UNKNOWN },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * Displays the authentic numeric difficulty value (1–5) with a color-graded dot indicator
 * and without inventing non-existent text labels.
 */
@Composable
fun DifficultyBadge(
    difficulty: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val statusColors = LocalDsaStatusColors.current
    val trimmed = difficulty.trim()
    val colors = when (trimmed) {
        "1" -> statusColors.difficulty1
        "2" -> statusColors.difficulty2
        "3" -> statusColors.difficulty3
        "4" -> statusColors.difficulty4
        "5" -> statusColors.difficulty5
        else -> null
    }

    val bgColor = colors?.container ?: MaterialTheme.colorScheme.surfaceVariant
    val fgColor = colors?.content ?: MaterialTheme.colorScheme.onSurfaceVariant
    val dotColor = colors?.dot ?: MaterialTheme.colorScheme.onSurfaceVariant

    val label = when {
        trimmed.isNotBlank() && compact -> "L$trimmed"
        trimmed.isNotBlank() -> stringResource(R.string.roadmap_difficulty_value, trimmed)
        else -> stringResource(R.string.roadmap_difficulty_unavailable)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
            ),
            color = fgColor,
            maxLines = 1,
        )
    }
}

/**
 * Restrained, theme-aware status badge reflecting the exact five workbook status values.
 */
@Composable
fun ProblemStatusBadge(
    status: ProblemStatus,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescriptionText: String? = null,
) {
    val statusColors = LocalDsaStatusColors.current
    val (bgColor, textColor, borderColor) = when (status) {
        ProblemStatus.NOT_ATTEMPTED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant,
        )
        ProblemStatus.TRIED -> Triple(
            statusColors.triedContainer,
            statusColors.onTriedContainer,
            null,
        )
        ProblemStatus.LOGIC_DONE -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            null,
        )
        ProblemStatus.CODE_DONE -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            null,
        )
        ProblemStatus.DONE -> Triple(
            statusColors.doneContainer,
            statusColors.onDoneContainer,
            null,
        )
    }

    val animatedBgColor by animateColorAsState(
        targetValue = bgColor,
        animationSpec = tween(durationMillis = 220),
        label = "status_badge_bg",
    )
    val animatedTextColor by animateColorAsState(
        targetValue = textColor,
        animationSpec = tween(durationMillis = 220),
        label = "status_badge_fg",
    )
    val badgeScale = remember { Animatable(1f) }
    var previousStatus by remember { mutableStateOf(status) }

    LaunchedEffect(status) {
        if (status == ProblemStatus.DONE && previousStatus != ProblemStatus.DONE) {
            badgeScale.snapTo(1.14f)
            badgeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
        previousStatus = status
    }

    val interactiveModifier = if (onClick != null) {
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .then(
                if (contentDescriptionText != null) {
                    Modifier.semantics { contentDescription = contentDescriptionText }
                } else {
                    Modifier
                },
            )
    } else {
        modifier
    }

    Box(
        modifier = interactiveModifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        Surface(
            modifier = Modifier.graphicsLayer {
                scaleX = badgeScale.value
                scaleY = badgeScale.value
            },
            shape = RoundedCornerShape(6.dp),
            color = animatedBgColor,
            border = borderColor?.let { BorderStroke(1.dp, it) },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = status.displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = animatedTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onClick != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = animatedTextColor,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

/**
 * Restrained badge for the exact four workbook revisit values.
 */
@Composable
fun RevisitStatusBadge(
    revisit: RevisitStatus,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalDsaStatusColors.current
    val (bgColor, textColor, borderColor) = when (revisit) {
        RevisitStatus.NOT_ATTEMPTED -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant,
        )
        RevisitStatus.REVISIT -> Triple(
            statusColors.triedContainer,
            statusColors.onTriedContainer,
            null,
        )
        RevisitStatus.CAN_REVISIT -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            null,
        )
        RevisitStatus.NO_REVISIT_REQUIRED -> Triple(
            statusColors.doneContainer,
            statusColors.onDoneContainer,
            null,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = borderColor?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            text = revisit.displayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * Lightweight bottom sheet allowing one-tap manual status updates directly from problem lists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickStatusPickerBottomSheet(
    problem: MasterProblem,
    currentStatus: ProblemStatus,
    onSelectStatus: (ProblemStatus) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("quick_status_bottom_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.quick_status_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = problem.problemName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProblemStatus.entries.forEach { option ->
                    TrackingOptionRow(
                        label = option.displayLabel,
                        selected = option == currentStatus,
                        onClick = {
                            val feedback = if (option == ProblemStatus.DONE) {
                                HapticFeedbackType.LongPress
                            } else {
                                HapticFeedbackType.TextHandleMove
                            }
                            haptics.performHapticFeedback(feedback)
                            onSelectStatus(option)
                        },
                        testTag = "quick_status_option_${option.name.lowercase()}",
                    )
                }
            }
        }
    }
}

@Composable
fun ProblemCard(
    problem: MasterProblem,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    status: ProblemStatus = ProblemStatus.NOT_ATTEMPTED,
    revisit: RevisitStatus? = null,
    onStatusClick: (() -> Unit)? = null,
    isHighlighted: Boolean = false,
    contextSubtitle: String? = null,
    onCardClick: (() -> Unit)? = null,
) {
    val validUrl = problem.problemUrl?.takeIf { PlatformIdentifier.isValidHttpUrl(it) }
    val statusColors = LocalDsaStatusColors.current
    val doneFlashAlpha = remember(problem.problemId) { Animatable(0f) }
    var previousStatus by remember(problem.problemId) { mutableStateOf(status) }

    LaunchedEffect(status) {
        if (status == ProblemStatus.DONE && previousStatus != ProblemStatus.DONE) {
            doneFlashAlpha.snapTo(0.55f)
            doneFlashAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 680),
            )
        }
        previousStatus = status
    }

    val cardColor = lerp(
        start = MaterialTheme.colorScheme.surface,
        stop = statusColors.doneContainer,
        fraction = doneFlashAlpha.value,
    )
    val baseBorderColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val animatedBorderColor = lerp(
        start = baseBorderColor,
        stop = statusColors.onDoneContainer,
        fraction = doneFlashAlpha.value,
    )
    val borderStroke = BorderStroke(
        width = if (isHighlighted || doneFlashAlpha.value > 0.1f) 1.5.dp else 1.dp,
        color = animatedBorderColor,
    )
    val serialLabel = if (problem.subSerialNo.isNotBlank()) {
        stringResource(R.string.roadmap_serial_with_sub, problem.serialNo, problem.subSerialNo)
    } else {
        stringResource(R.string.roadmap_serial_only, problem.serialNo)
    }
    val statusActionCd = stringResource(R.string.cd_update_problem_status, problem.problemName)
    val interactionSource = remember { MutableInteractionSource() }

    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = serialLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DifficultyBadge(difficulty = problem.difficulty)
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = problem.problemName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (!contextSubtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = contextSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProblemStatusBadge(
                    status = status,
                    onClick = onStatusClick,
                    contentDescriptionText = if (onStatusClick != null) statusActionCd else null,
                    modifier = Modifier.testTag("problem_status_badge_${problem.serialNo}"),
                )
                if (revisit != null && revisit != RevisitStatus.NOT_ATTEMPTED) {
                    RevisitStatusBadge(revisit = revisit)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlatformBadge(platform = problem.platform)

                if (validUrl != null) {
                    TextButton(
                        onClick = { onOpenUrl(validUrl) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_problem_${problem.serialNo}"),
                    ) {
                        Text(
                            text = stringResource(R.string.roadmap_action_open_problem),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp)
                            .testTag("link_unavailable_${problem.serialNo}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LinkOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.roadmap_link_unavailable),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (onCardClick != null) {
        Surface(
            onClick = onCardClick,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .pressSpringScale(interactionSource, pressedScale = 0.985f)
                .testTag("problem_card_${problem.serialNo}"),
            shape = MaterialTheme.shapes.medium,
            color = cardColor,
            border = borderStroke,
            content = cardContent,
        )
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("problem_card_${problem.serialNo}"),
            shape = MaterialTheme.shapes.medium,
            color = cardColor,
            border = borderStroke,
            content = cardContent,
        )
    }
}
