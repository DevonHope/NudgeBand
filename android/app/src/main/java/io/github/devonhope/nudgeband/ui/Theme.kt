package io.github.devonhope.nudgeband.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Colours for the sleep page: one set for dark themes, one with more contrast for light ones. */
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

private val SleepLight = SleepColors(
    settled = Color(0xFF3949AB),
    restless = Color(0xFF7FA0F0),
    awake = Color(0xFFE09A2E),
    offWrist = Color(0xFFA0A4B8),
    wake = Color(0xFFE53935),
    motion = Color(0xFFC5CAE9),
    move = Color(0xFF3949AB),
    lane = Color(0x0F000040),
    bar = Color(0xFFB3BDEB),
    barSelected = Color(0xFF3949AB),
    better = Color(0xFF2E7D4F),
    worse = Color(0xFFC0532E),
)

@Composable
fun sleepColors(): SleepColors = if (isSystemInDarkTheme()) SleepDark else SleepLight

private val NightDark = darkColorScheme(
    primary = Color(0xFF9FB4FF),
    secondary = Color(0xFFF4D58D),
    background = Color(0xFF14182B),
    surface = Color(0xFF14182B),
    surfaceVariant = Color(0xFF242A47),
)

private val NightLight = lightColorScheme(
    primary = Color(0xFF3F51B5),
    secondary = Color(0xFF8A6D1F),
)

@Composable
fun NudgeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> NightDark
        else -> NightLight
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
