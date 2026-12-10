package com.example.dsatracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.dsatracker.domain.model.ThemePreference

@Immutable
data class BadgeColorPair(
    val container: Color,
    val content: Color,
    val dot: Color = content,
)

@Immutable
data class DsaStatusColors(
    val isDark: Boolean,
    val doneContainer: Color,
    val onDoneContainer: Color,
    val triedContainer: Color,
    val onTriedContainer: Color,
    val accentCyan: Color,
    val leetCode: BadgeColorPair,
    val geeksForGeeks: BadgeColorPair,
    val cses: BadgeColorPair,
    val hackerRank: BadgeColorPair,
    val naukri: BadgeColorPair,
    val codeforces: BadgeColorPair,
    val difficulty1: BadgeColorPair,
    val difficulty2: BadgeColorPair,
    val difficulty3: BadgeColorPair,
    val difficulty4: BadgeColorPair,
    val difficulty5: BadgeColorPair,
)

private val LightDsaStatusColors = DsaStatusColors(
    isDark = false,
    doneContainer = LightStatusDoneContainer,
    onDoneContainer = LightOnStatusDoneContainer,
    triedContainer = LightStatusTriedContainer,
    onTriedContainer = LightOnStatusTriedContainer,
    accentCyan = LightAccentCyan,
    leetCode = BadgeColorPair(LightPlatLeetCodeBg, LightPlatLeetCodeFg),
    geeksForGeeks = BadgeColorPair(LightPlatGfgBg, LightPlatGfgFg),
    cses = BadgeColorPair(LightPlatCsesBg, LightPlatCsesFg),
    hackerRank = BadgeColorPair(LightPlatHackerRankBg, LightPlatHackerRankFg),
    naukri = BadgeColorPair(LightPlatNaukriBg, LightPlatNaukriFg),
    codeforces = BadgeColorPair(LightPlatCodeforcesBg, LightPlatCodeforcesFg),
    difficulty1 = BadgeColorPair(LightDiff1Bg, LightDiff1Fg, LightDiff1Dot),
    difficulty2 = BadgeColorPair(LightDiff2Bg, LightDiff2Fg, LightDiff2Dot),
    difficulty3 = BadgeColorPair(LightDiff3Bg, LightDiff3Fg, LightDiff3Dot),
    difficulty4 = BadgeColorPair(LightDiff4Bg, LightDiff4Fg, LightDiff4Dot),
    difficulty5 = BadgeColorPair(LightDiff5Bg, LightDiff5Fg, LightDiff5Dot),
)

private val DarkDsaStatusColors = DsaStatusColors(
    isDark = true,
    doneContainer = DarkStatusDoneContainer,
    onDoneContainer = DarkOnStatusDoneContainer,
    triedContainer = DarkStatusTriedContainer,
    onTriedContainer = DarkOnStatusTriedContainer,
    accentCyan = DarkAccentCyan,
    leetCode = BadgeColorPair(DarkPlatLeetCodeBg, DarkPlatLeetCodeFg),
    geeksForGeeks = BadgeColorPair(DarkPlatGfgBg, DarkPlatGfgFg),
    cses = BadgeColorPair(DarkPlatCsesBg, DarkPlatCsesFg),
    hackerRank = BadgeColorPair(DarkPlatHackerRankBg, DarkPlatHackerRankFg),
    naukri = BadgeColorPair(DarkPlatNaukriBg, DarkPlatNaukriFg),
    codeforces = BadgeColorPair(DarkPlatCodeforcesBg, DarkPlatCodeforcesFg),
    difficulty1 = BadgeColorPair(DarkDiff1Bg, DarkDiff1Fg, DarkDiff1Dot),
    difficulty2 = BadgeColorPair(DarkDiff2Bg, DarkDiff2Fg, DarkDiff2Dot),
    difficulty3 = BadgeColorPair(DarkDiff3Bg, DarkDiff3Fg, DarkDiff3Dot),
    difficulty4 = BadgeColorPair(DarkDiff4Bg, DarkDiff4Fg, DarkDiff4Dot),
    difficulty5 = BadgeColorPair(DarkDiff5Bg, DarkDiff5Fg, DarkDiff5Dot),
)

val LocalDsaStatusColors = staticCompositionLocalOf { LightDsaStatusColors }

private val DsaLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightBorderSubtle,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

private val DsaDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkBorderSubtle,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

@Composable
fun DsaTrackerTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = if (useDarkTheme) DsaDarkColorScheme else DsaLightColorScheme
    val statusColors = if (useDarkTheme) DarkDsaStatusColors else LightDsaStatusColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    CompositionLocalProvider(LocalDsaStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DsaTrackerTypography,
            shapes = DsaTrackerShapes,
            content = content,
        )
    }
}
