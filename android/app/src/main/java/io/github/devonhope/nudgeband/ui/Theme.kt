package io.github.devonhope.nudgeband.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Chart and status colours of the night look (Sleep page charts, status dots, Stop button). */
data class SleepColors(
    val settled: Color,
    val restless: Color,
    val awake: Color,
    val offWrist: Color,
    val wake: Color,
    /** Movement strip: ordinary epochs, and epochs that count as a move. */
    val motion: Color,
    val move: Color,
    val lane: Color,
    val bar: Color,
    val barSelected: Color,
    val better: Color,
    val worse: Color,
)

private val SleepDark = SleepColors(
    settled = Color(0xFF5B6EF5),
    restless = Color(0xFF9DB7FF),
    awake = Color(0xFFF2B45C),
    offWrist = Color(0xFF59607E),
    wake = Color(0xFFFF8A80),
    motion = Color(0xFF3E4775),
    move = Color(0xFFC9D6FF),
    lane = Color(0x14FFFFFF),
    bar = Color(0xFF4B5799),
    barSelected = Color(0xFF9FB4FF),
    better = Color(0xFF8FE3B0),
    worse = Color(0xFFFFB199),
)

/** The whole app uses the night look (2026-12-28: dev asked for every tab to match the Sleep tab). */
@Composable
fun sleepColors(): SleepColors = SleepDark

/**
 * The Sleep tab's night palette for every screen. Always dark, and no wallpaper (dynamic)
 * colours, so every tab, dialog and popup looks the same on every phone.
 */
private val Night = darkColorScheme(
    primary = Color(0xFF9FB4FF),
    onPrimary = Color(0xFF1A2050),
    primaryContainer = Color(0xFF2E3760),
    onPrimaryContainer = Color(0xFFDCE2FF),
    secondary = Color(0xFFF4D58D),
    onSecondary = Color(0xFF3A2C05),
    // Navigation bar pill, selected segments and chips.
    secondaryContainer = Color(0xFF2E3760),
    onSecondaryContainer = Color(0xFFC9D6FF),
    tertiary = Color(0xFF8FE3B0),
    onTertiary = Color(0xFF0B3520),
    background = Color(0xFF121528),
    onBackground = Color(0xFFE7E9F5),
    surface = Color(0xFF121528),
    onSurface = Color(0xFFE7E9F5),
    surfaceVariant = Color(0xFF232945),
    onSurfaceVariant = Color(0xFFA3A9C6),
    surfaceTint = Color(0xFF121528),
    surfaceBright = Color(0xFF2A3052),
    surfaceDim = Color(0xFF121528),
    surfaceContainerLowest = Color(0xFF0E1122),
    surfaceContainerLow = Color(0xFF171B30),
    surfaceContainer = Color(0xFF1B2038),
    surfaceContainerHigh = Color(0xFF1F2440),
    surfaceContainerHighest = Color(0xFF232945),
    inverseSurface = Color(0xFFE7E9F5),
    inverseOnSurface = Color(0xFF1B2038),
    inversePrimary = Color(0xFF3F51B5),
    outline = Color(0xFF6E7495),
    outlineVariant = Color(0xFF2A3052),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0D0A),
    errorContainer = Color(0xFF5C1F1A),
    onErrorContainer = Color(0xFFFFDAD5),
    scrim = Color(0xFF050710),
)

@Composable
fun NudgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Night, content = content)
}
