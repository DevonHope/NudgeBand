package io.github.devonhope.nudgeband.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.protocol.BandState
import io.github.devonhope.nudgeband.protocol.MotionSample
import io.github.devonhope.nudgeband.protocol.MotorCheck
import io.github.devonhope.nudgeband.protocol.WakeReason
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val X_COLOR = Color(0xFFFF8A80)
private val Y_COLOR = Color(0xFF8FE3B0)
private val Z_COLOR = Color(0xFF9DB7FF)

/** Debug & Test tab: live accelerometer and a quick end-to-end alarm test. */
@Composable
fun DebugScreen(vm: BandViewModel, modifier: Modifier = Modifier) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val connected = link is LinkState.Connected

    // The band streams only while this tab is open and connected (it costs battery).
    // Keyed on the link, so it starts again after a reconnect.
    DisposableEffect(connection, connected) {
        if (connected && connection.canStreamMotion) vm.startMotion()
        onDispose { vm.stopMotion() }
    }

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHeader("Test")
        if (!connected) {
            PageCard {
                Text(
                    "Connect to a band on the Band tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        AlarmTestCard(vm) // first, so Stop is on screen without scrolling
        MotionCard(vm, connection.canStreamMotion)
    }
}

@Composable
private fun MotionCard(vm: BandViewModel, supported: Boolean) {
    val samples by vm.motionSamples.collectAsStateWithLifecycle()
    val on by vm.motionOn.collectAsStateWithLifecycle()
    PageCard {
        SectionTitle("Accelerometer", note = if (supported) "live" else null)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!supported) {
                Text("Live readings need band firmware 0.9 or newer.", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            val last = samples.lastOrNull()
            if (last == null) {
                Text(
                    if (on) "Waiting for readings..." else "Starting...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Reading("X", last.x, X_COLOR)
                    Reading("Y", last.y, Y_COLOR)
                    Reading("Z", last.z, Z_COLOR)
                }
                MotionChart(samples, Modifier.fillMaxWidth().height(150.dp))
                ValueRow("Total", "${last.magnitude.roundToInt()} mg")
                RowDivider()
                ValueRow("Movement", "${movement(samples)} mg")
                Note(
                    "In milli-g: about 1000 mg is gravity, so a still band shows ~1000 total. " +
                        "Shake or turn the band and the lines should follow at once. " +
                        "Movement is the change between readings, the same idea the band uses to score sleep.",
                )
            }
        }
    }
}

@Composable
private fun Reading(axis: String, mg: Int, color: Color) {
    Column {
        Text(axis, color = color, style = MaterialTheme.typography.labelMedium)
        Text("$mg", style = MaterialTheme.typography.titleLarge)
    }
}

/** Average change between neighbouring samples over the last second (12 samples). */
private fun movement(samples: List<MotionSample>): Int {
    val recent = samples.takeLast(13)
    if (recent.size < 2) return 0
    return recent.zipWithNext { a, b -> abs(b.x - a.x) + abs(b.y - a.y) + abs(b.z - a.z) }.average().roundToInt()
}

@Composable
private fun MotionChart(samples: List<MotionSample>, modifier: Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val range = 2000f // +-2 g fills the chart
        fun y(mg: Int) = size.height / 2 - (mg.coerceIn(-2000, 2000) / range) * (size.height / 2)
        drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        drawLine(grid, Offset(0f, y(1000)), Offset(size.width, y(1000)), strokeWidth = 0.5f)
        drawLine(grid, Offset(0f, y(-1000)), Offset(size.width, y(-1000)), strokeWidth = 0.5f)
        if (samples.size < 2) return@Canvas
        val step = size.width / (250 - 1)
        val x0 = size.width - step * (samples.size - 1)
        listOf<Pair<Color, (MotionSample) -> Int>>(
            X_COLOR to { it.x }, Y_COLOR to { it.y }, Z_COLOR to { it.z },
        ).forEach { (color, axis) ->
            val path = Path()
            samples.forEachIndexed { i, s ->
                val px = x0 + i * step
                if (i == 0) path.moveTo(px, y(axis(s))) else path.lineTo(px, y(axis(s)))
            }
            drawPath(path, color, style = Stroke(width = 2.5f))
        }
    }
}

@Composable
private fun AlarmTestCard(vm: BandViewModel) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val status by connection.status.collectAsStateWithLifecycle()
    val alarm by connection.alarm.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var delaySeconds by remember { mutableIntStateOf(10) }
    var firesAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(firesAt) {
        while (firesAt > now) {
            delay(250)
            now = System.currentTimeMillis()
        }
    }
    val state = status?.state
    val waking = state == BandState.WAKING || state == BandState.WAITING_TO_REPEAT
    LaunchedEffect(waking) { if (waking) firesAt = 0L }

    val c = sleepColors()
    PageCard {
        SectionTitle("Alarm test", note = "uses your saved buzz")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Fixed layout (device test 2026-12-09): nothing is inserted or removed while a test
            // runs, so the buttons never move under a finger, and Stop sits at the top.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.testAlarm(delaySeconds)
                        now = System.currentTimeMillis()
                        firesAt = now + delaySeconds * 1000L
                    },
                    enabled = !busy && !waking && firesAt <= now,
                ) { Text("Test alarm") }
                Button(
                    onClick = { firesAt = 0L; vm.dismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = c.wake, contentColor = STOP_TEXT),
                ) { Text("Stop alarm") }
            }
            Text(
                when {
                    waking -> "Band: ${state?.label}"
                    firesAt > now -> "Alarm in ${(firesAt - now + 999) / 1000} s"
                    else -> "Band: ${state?.label ?: "..."}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            SliderRow(
                "Start in", "$delaySeconds s", delaySeconds.toFloat(), 0f..60f, steps = 11,
            ) { delaySeconds = it.roundToInt() }
            Note(
                "Runs the band's real wake-up with your saved alarm settings: the ramp, the buzz and " +
                    "the repeats. Your saved alarm time doesn't change. Stop it here or on the band.",
            )
            alarm?.let {
                ValueRow("Vibration", "${it.pattern.label}, strength ${it.intensity}")
                RowDivider()
                ValueRow("Ramp / buzz", "${it.rampSeconds} s / ${it.buzzSeconds} s")
                RowDivider()
                ValueRow("Repeats", if (it.maxRepeats == 0) "None" else "${it.maxRepeats} x every ${it.repeatMinutes} min")
                RowDivider()
            }
            ValueRow(
                "Last test",
                status?.takeIf { it.lastWakeReason == WakeReason.TEST_BUZZ }?.let { formatTime(it.lastWakeUtc) } ?: "None yet",
            )
            RowDivider()
            MotorRow(status?.motorCheck ?: MotorCheck.UNKNOWN)
            ButtonRow {
                OutlinedButton(onClick = { vm.testBuzz(150) }, enabled = !busy) { Text("Quick buzz") }
                OutlinedButton(onClick = vm::identify, enabled = !busy) { Text("Blink LED") }
            }
        }
    }
}

/** The band checks each buzz with its motion sensor; "not felt" points at the motor or its driver. */
@Composable
fun MotorRow(check: MotorCheck) {
    val c = sleepColors()
    ValueRow(
        "Motor",
        check.label,
        valueColor = when (check) {
            MotorCheck.NOT_FELT -> c.wake
            MotorCheck.FELT -> c.better
            MotorCheck.UNKNOWN -> Color.Unspecified
        },
    )
}

/** Dark text on the coral Stop button. */
private val STOP_TEXT = Color(0xFF3A0D0A)
