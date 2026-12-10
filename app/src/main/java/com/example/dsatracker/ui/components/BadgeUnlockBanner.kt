package com.example.dsatracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.BadgeCategory
import com.example.dsatracker.domain.model.BadgeProgress
import com.example.dsatracker.domain.model.BadgeTier
import com.example.dsatracker.domain.model.BadgeUnlockEvent
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import kotlinx.coroutines.delay

@Composable
internal fun badgeIconFor(badge: BadgeProgress): ImageVector {
    if (badge.id == "milestone:roadmap") return Icons.Outlined.EmojiEvents
    return when (badge.category) {
        BadgeCategory.MILESTONE -> Icons.Outlined.MilitaryTech
        BadgeCategory.PHASE -> Icons.Outlined.Layers
        BadgeCategory.TOPIC -> Icons.Outlined.Explore
    }
}

@Composable
internal fun badgeCategoryLabel(category: BadgeCategory): String = when (category) {
    BadgeCategory.MILESTONE -> stringResource(R.string.badges_category_milestone)
    BadgeCategory.PHASE -> stringResource(R.string.badges_category_phase)
    BadgeCategory.TOPIC -> stringResource(R.string.badges_category_topic)
}

internal data class BadgeTierColors(
    val accent: Color,
    val container: Color,
    val onContainer: Color,
)

@Composable
internal fun badgeTierColors(tier: BadgeTier): BadgeTierColors {
    val statusColors = LocalDsaStatusColors.current
    val scheme = MaterialTheme.colorScheme
    return when (tier) {
        BadgeTier.GOLD -> BadgeTierColors(
            accent = statusColors.onTriedContainer,
            container = statusColors.triedContainer,
            onContainer = statusColors.onTriedContainer,
        )
        BadgeTier.EMERALD -> BadgeTierColors(
            accent = statusColors.onDoneContainer,
            container = statusColors.doneContainer,
            onContainer = statusColors.onDoneContainer,
        )
        BadgeTier.COBALT -> BadgeTierColors(
            accent = scheme.primary,
            container = scheme.primaryContainer,
            onContainer = scheme.onPrimaryContainer,
        )
        BadgeTier.BRONZE -> BadgeTierColors(
            accent = statusColors.leetCode.content,
            container = statusColors.leetCode.container,
            onContainer = statusColors.leetCode.content,
        )
    }
}

/**
 * Floating celebration toast shown whenever marking a problem Done unlocks one or more
 * authentic roadmap badges. Includes haptic feedback and automatic dismissal.
 */
@Composable
fun BadgeUnlockToastOverlay(
    event: BadgeUnlockEvent?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(event) {
        if (event != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(5_000L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = event != null,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        if (event != null) {
            val badge = event.primaryBadge
            val colors = badgeTierColors(badge.tier)
            val categoryLabel = badgeCategoryLabel(badge.category)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("badge_unlock_toast"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, colors.accent),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.container),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badgeIconFor(badge),
                            contentDescription = null,
                            tint = colors.onContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colors.container,
                            ) {
                                Text(
                                    text = categoryLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = colors.onContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (event.additionalCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.badges_toast_more_unlocked,
                                            event.additionalCount,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }

                        Text(
                            text = stringResource(R.string.badges_toast_title, badge.title),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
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

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("badge_unlock_toast_dismiss"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_dismiss_badge_unlock),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
