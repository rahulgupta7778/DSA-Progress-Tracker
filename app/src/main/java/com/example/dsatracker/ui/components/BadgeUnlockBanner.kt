package com.example.dsatracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.domain.model.BadgeCategory
import com.example.dsatracker.domain.model.BadgeUnlockEvent
import com.example.dsatracker.ui.theme.BadgeCobaltAccent
import com.example.dsatracker.ui.theme.BadgeVaultBgBottom
import com.example.dsatracker.ui.theme.BadgeVaultBgMid
import com.example.dsatracker.ui.theme.BadgeVaultBgTop
import com.example.dsatracker.ui.theme.BadgeVaultSurfaceOverlay
import com.example.dsatracker.ui.theme.BadgeVaultTextPrimary
import com.example.dsatracker.ui.theme.BadgeVaultTextSecondary
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import kotlinx.coroutines.delay

@Composable
internal fun badgeCategoryLabel(category: BadgeCategory): String = when (category) {
    BadgeCategory.MILESTONE -> stringResource(R.string.badges_category_milestone)
    BadgeCategory.PHASE -> stringResource(R.string.badges_category_phase)
}

/**
 * Theme-aware celebration toast shown whenever marking a problem Done unlocks one or more
 * authentic roadmap badges. Uses crisp porcelain + metallic tier accent in Light Theme and
 * deep obsidian metallic styling in Dark Theme. Includes haptic feedback.
 */
@Composable
fun BadgeUnlockToastOverlay(
    event: BadgeUnlockEvent?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val isDark = LocalDsaStatusColors.current.isDark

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
            val metal = medalPaletteFor(badge.tier, unlocked = true, isDark = isDark)
            val categoryLabel = badgeCategoryLabel(badge.category)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("badge_unlock_toast"),
                shape = MaterialTheme.shapes.large,
                color = if (isDark) BadgeVaultBgTop else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, metal.rimMid),
                shadowElevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isDark) {
                                Brush.linearGradient(
                                    listOf(BadgeVaultBgTop, BadgeVaultBgMid, BadgeVaultBgBottom),
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(metal.lightCardWash, MaterialTheme.colorScheme.surface),
                                )
                            },
                        )
                        .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val popScale = remember(badge.id) { Animatable(0.55f) }
                    LaunchedEffect(badge.id) {
                        popScale.snapTo(0.55f)
                        popScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                    }
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = popScale.value
                            scaleY = popScale.value
                        },
                    ) {
                        BadgeMedalEmblem(
                            badge = badge,
                            size = 52.dp,
                            animateSheen = true,
                            showcaseBurst = true,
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
                                color = if (isDark) BadgeVaultSurfaceOverlay else metal.lightTagBg,
                            ) {
                                Text(
                                    text = categoryLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = if (isDark) metal.accent else metal.lightAccentFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (event.additionalCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isDark) {
                                        BadgeCobaltAccent.copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.badges_toast_more_unlocked,
                                            event.additionalCount,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (isDark) {
                                            BadgeVaultTextPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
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
                            color = if (isDark) {
                                BadgeVaultTextPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = badge.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDark) {
                                BadgeVaultTextSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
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
                            tint = if (isDark) {
                                BadgeVaultTextSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
