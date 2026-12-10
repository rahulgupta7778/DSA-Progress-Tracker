package com.example.dsatracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dsatracker.domain.model.BadgeCategory
import com.example.dsatracker.domain.model.BadgeProgress
import com.example.dsatracker.domain.model.BadgeTier
import com.example.dsatracker.ui.theme.BadgeBronzeAccent
import com.example.dsatracker.ui.theme.BadgeBronzeDark
import com.example.dsatracker.ui.theme.BadgeBronzeInnerBottom
import com.example.dsatracker.ui.theme.BadgeBronzeInnerTop
import com.example.dsatracker.ui.theme.BadgeBronzeLight
import com.example.dsatracker.ui.theme.BadgeBronzeLightFg
import com.example.dsatracker.ui.theme.BadgeBronzeLightTagBg
import com.example.dsatracker.ui.theme.BadgeBronzeLightWash
import com.example.dsatracker.ui.theme.BadgeBronzeMid
import com.example.dsatracker.ui.theme.BadgeCobaltAccent
import com.example.dsatracker.ui.theme.BadgeCobaltDark
import com.example.dsatracker.ui.theme.BadgeCobaltInnerBottom
import com.example.dsatracker.ui.theme.BadgeCobaltInnerTop
import com.example.dsatracker.ui.theme.BadgeCobaltLight
import com.example.dsatracker.ui.theme.BadgeCobaltLightFg
import com.example.dsatracker.ui.theme.BadgeCobaltLightTagBg
import com.example.dsatracker.ui.theme.BadgeCobaltLightWash
import com.example.dsatracker.ui.theme.BadgeCobaltMid
import com.example.dsatracker.ui.theme.BadgeEmeraldAccent
import com.example.dsatracker.ui.theme.BadgeEmeraldDark
import com.example.dsatracker.ui.theme.BadgeEmeraldInnerBottom
import com.example.dsatracker.ui.theme.BadgeEmeraldInnerTop
import com.example.dsatracker.ui.theme.BadgeEmeraldLight
import com.example.dsatracker.ui.theme.BadgeEmeraldLightFg
import com.example.dsatracker.ui.theme.BadgeEmeraldLightTagBg
import com.example.dsatracker.ui.theme.BadgeEmeraldLightWash
import com.example.dsatracker.ui.theme.BadgeEmeraldMid
import com.example.dsatracker.ui.theme.BadgeGoldAccent
import com.example.dsatracker.ui.theme.BadgeGoldDark
import com.example.dsatracker.ui.theme.BadgeGoldInnerBottom
import com.example.dsatracker.ui.theme.BadgeGoldInnerTop
import com.example.dsatracker.ui.theme.BadgeGoldLight
import com.example.dsatracker.ui.theme.BadgeGoldLightFg
import com.example.dsatracker.ui.theme.BadgeGoldLightTagBg
import com.example.dsatracker.ui.theme.BadgeGoldLightWash
import com.example.dsatracker.ui.theme.BadgeGoldMid
import com.example.dsatracker.ui.theme.BadgeLockedInnerBottom
import com.example.dsatracker.ui.theme.BadgeLockedInnerTop
import com.example.dsatracker.ui.theme.BadgeLockedLightInnerBottom
import com.example.dsatracker.ui.theme.BadgeLockedLightInnerTop
import com.example.dsatracker.ui.theme.BadgeLockedLightRimDark
import com.example.dsatracker.ui.theme.BadgeLockedLightRimLight
import com.example.dsatracker.ui.theme.BadgeLockedLightRimMid
import com.example.dsatracker.ui.theme.BadgeLockedLightText
import com.example.dsatracker.ui.theme.BadgeLockedRimDark
import com.example.dsatracker.ui.theme.BadgeLockedRimLight
import com.example.dsatracker.ui.theme.BadgeLockedRimMid
import com.example.dsatracker.ui.theme.BadgeLockedText
import com.example.dsatracker.ui.theme.LocalDsaStatusColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal data class MedalMetalPalette(
    val rimLight: Color,
    val rimMid: Color,
    val rimDark: Color,
    val innerTop: Color,
    val innerBottom: Color,
    val text: Color,
    val accent: Color,
    val lightCardWash: Color,
    val lightTagBg: Color,
    val lightAccentFg: Color,
)

internal fun medalPaletteFor(
    tier: BadgeTier,
    unlocked: Boolean,
    isDark: Boolean = true,
): MedalMetalPalette {
    if (!unlocked) {
        return if (isDark) {
            MedalMetalPalette(
                rimLight = BadgeLockedRimLight,
                rimMid = BadgeLockedRimMid,
                rimDark = BadgeLockedRimDark,
                innerTop = BadgeLockedInnerTop,
                innerBottom = BadgeLockedInnerBottom,
                text = BadgeLockedText,
                accent = BadgeLockedRimLight,
                lightCardWash = BadgeLockedLightInnerTop,
                lightTagBg = BadgeLockedLightInnerBottom,
                lightAccentFg = BadgeLockedLightText,
            )
        } else {
            MedalMetalPalette(
                rimLight = BadgeLockedLightRimLight,
                rimMid = BadgeLockedLightRimMid,
                rimDark = BadgeLockedLightRimDark,
                innerTop = BadgeLockedLightInnerTop,
                innerBottom = BadgeLockedLightInnerBottom,
                text = BadgeLockedLightText,
                accent = BadgeLockedLightRimMid,
                lightCardWash = BadgeLockedLightInnerTop,
                lightTagBg = BadgeLockedLightInnerBottom,
                lightAccentFg = BadgeLockedLightText,
            )
        }
    }
    return when (tier) {
        BadgeTier.GOLD -> MedalMetalPalette(
            rimLight = BadgeGoldLight,
            rimMid = BadgeGoldMid,
            rimDark = BadgeGoldDark,
            innerTop = BadgeGoldInnerTop,
            innerBottom = BadgeGoldInnerBottom,
            text = BadgeGoldLight,
            accent = BadgeGoldAccent,
            lightCardWash = BadgeGoldLightWash,
            lightTagBg = BadgeGoldLightTagBg,
            lightAccentFg = BadgeGoldLightFg,
        )
        BadgeTier.EMERALD -> MedalMetalPalette(
            rimLight = BadgeEmeraldLight,
            rimMid = BadgeEmeraldMid,
            rimDark = BadgeEmeraldDark,
            innerTop = BadgeEmeraldInnerTop,
            innerBottom = BadgeEmeraldInnerBottom,
            text = BadgeEmeraldLight,
            accent = BadgeEmeraldAccent,
            lightCardWash = BadgeEmeraldLightWash,
            lightTagBg = BadgeEmeraldLightTagBg,
            lightAccentFg = BadgeEmeraldLightFg,
        )
        BadgeTier.COBALT -> MedalMetalPalette(
            rimLight = BadgeCobaltLight,
            rimMid = BadgeCobaltMid,
            rimDark = BadgeCobaltDark,
            innerTop = BadgeCobaltInnerTop,
            innerBottom = BadgeCobaltInnerBottom,
            text = BadgeCobaltLight,
            accent = BadgeCobaltAccent,
            lightCardWash = BadgeCobaltLightWash,
            lightTagBg = BadgeCobaltLightTagBg,
            lightAccentFg = BadgeCobaltLightFg,
        )
        BadgeTier.BRONZE -> MedalMetalPalette(
            rimLight = BadgeBronzeLight,
            rimMid = BadgeBronzeMid,
            rimDark = BadgeBronzeDark,
            innerTop = BadgeBronzeInnerTop,
            innerBottom = BadgeBronzeInnerBottom,
            text = BadgeBronzeLight,
            accent = BadgeBronzeAccent,
            lightCardWash = BadgeBronzeLightWash,
            lightTagBg = BadgeBronzeLightTagBg,
            lightAccentFg = BadgeBronzeLightFg,
        )
    }
}

private fun buildHexagonPath(cx: Float, cy: Float, radius: Float): Path {
    val path = Path()
    for (i in 0 until 6) {
        val angleRad = (-90.0 + i * 60.0) * PI / 180.0
        val x = cx + (radius * cos(angleRad)).toFloat()
        val y = cy + (radius * sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

/**
 * Custom LeetCode-inspired 3D faceted hexagonal metallic badge drawn with Compose Canvas.
 * Adapts locked medallion finish cleanly to Light Theme (frosted silver) and Dark Theme (muted slate).
 */
@Composable
fun BadgeMedalEmblem(
    badge: BadgeProgress,
    size: Dp = 84.dp,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDsaStatusColors.current.isDark
    val palette = medalPaletteFor(badge.tier, badge.isUnlocked, isDark = isDark)
    val isUnlocked = badge.isUnlocked
    val scale = size.value / 88f
    val codeSp = when {
        badge.emblemCode.length >= 3 -> (17f * scale).sp
        badge.emblemCode.length == 2 -> (20f * scale).sp
        else -> (23f * scale).sp
    }
    val subCaptionSp = (6.8f * scale).coerceAtLeast(6f).sp
    val subCaption = if (badge.category == BadgeCategory.PHASE) "PHASE" else "SOLVED"

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val outerR = min(w, h) * 0.45f
            val innerR = outerR * 0.83f

            // Ambient radial halo behind achieved badges
            if (isUnlocked) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.rimMid.copy(alpha = if (isDark) 0.42f else 0.24f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = min(w, h) * 0.50f,
                    ),
                    radius = min(w, h) * 0.50f,
                    center = Offset(cx, cy),
                )
            }

            // Outer metallic beveled hexagon
            val outerHex = buildHexagonPath(cx, cy, outerR)
            drawPath(
                path = outerHex,
                brush = Brush.linearGradient(
                    colors = listOf(palette.rimLight, palette.rimMid, palette.rimDark),
                    start = Offset(cx - outerR, cy - outerR),
                    end = Offset(cx + outerR, cy + outerR),
                ),
                alpha = if (isUnlocked) 1f else if (isDark) 0.52f else 0.72f,
            )

            // Top-left bright bevel highlight for 3D machined rim
            val topBevel = Path().apply {
                val topY = cy - outerR
                val midUpperY = cy - outerR * 0.5f
                val dxOuter = outerR * 0.866f
                val dxInner = innerR * 0.866f
                moveTo(cx, topY)
                lineTo(cx + dxOuter, midUpperY)
                lineTo(cx + dxInner, cy - innerR * 0.5f)
                lineTo(cx, cy - innerR)
                lineTo(cx - dxInner, cy - innerR * 0.5f)
                lineTo(cx - dxOuter, midUpperY)
                close()
            }
            drawPath(
                path = topBevel,
                color = Color.White.copy(
                    alpha = when {
                        isUnlocked -> 0.28f
                        isDark -> 0.06f
                        else -> 0.35f
                    },
                ),
            )

            // Inner enameled plate
            val innerHex = buildHexagonPath(cx, cy, innerR)
            drawPath(
                path = innerHex,
                brush = Brush.linearGradient(
                    colors = listOf(palette.innerTop, palette.innerBottom),
                    start = Offset(cx - innerR, cy - innerR),
                    end = Offset(cx + innerR, cy + innerR),
                ),
            )
            drawPath(
                path = innerHex,
                color = palette.rimLight.copy(alpha = if (isUnlocked) 0.55f else 0.72f),
                style = Stroke(width = (1.1f * scale).dp.toPx()),
            )

            // Diagonal enamel specular reflection
            val sheenPath = Path().apply {
                val dx = innerR * 0.866f
                moveTo(cx, cy - innerR)
                lineTo(cx + dx, cy - innerR * 0.5f)
                lineTo(cx + dx, cy - innerR * 0.05f)
                lineTo(cx - dx, cy + innerR * 0.28f)
                lineTo(cx - dx, cy - innerR * 0.5f)
                close()
            }
            drawPath(
                path = sheenPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(
                            alpha = when {
                                isUnlocked -> 0.22f
                                isDark -> 0.04f
                                else -> 0.42f
                            },
                        ),
                        Color.Transparent,
                    ),
                    start = Offset(cx - innerR, cy - innerR),
                    end = Offset(cx + innerR * 0.5f, cy + innerR * 0.3f),
                ),
            )

            // Top vertex diamond sparkle accent
            val starY = cy - innerR * 0.64f
            val starR = outerR * 0.11f
            val starPath = Path().apply {
                moveTo(cx, starY - starR)
                lineTo(cx + starR * 0.72f, starY)
                lineTo(cx, starY + starR)
                lineTo(cx - starR * 0.72f, starY)
                close()
            }
            drawPath(
                path = starPath,
                color = palette.accent.copy(alpha = if (isUnlocked) 0.95f else 0.55f),
            )
        }

        // Bold metallic centered emblem code & caption
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(top = (4f * scale).dp),
        ) {
            Text(
                text = badge.emblemCode,
                color = palette.text.copy(alpha = if (isUnlocked) 1f else if (isDark) 0.55f else 0.82f),
                fontSize = codeSp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
            if (size >= 64.dp) {
                Text(
                    text = subCaption,
                    color = palette.accent.copy(alpha = if (isUnlocked) 0.88f else if (isDark) 0.42f else 0.75f),
                    fontSize = subCaptionSp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                )
            }
        }

        // Subtle lock icon at bottom edge when locked
        if (!isUnlocked && size >= 70.dp) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = palette.text.copy(alpha = 0.82f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (4f * scale).dp)
                    .size((12f * scale).dp),
            )
        }
    }
}
