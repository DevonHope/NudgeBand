package io.github.devonhope.nudgeband.ui

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.protocol.NightAnalysis
import io.github.devonhope.nudgeband.protocol.NightBar
import io.github.devonhope.nudgeband.protocol.SleepAnalyzer
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.SleepProfile
import io.github.devonhope.nudgeband.protocol.SleepStage
import io.github.devonhope.nudgeband.protocol.SleepView
import io.github.devonhope.nudgeband.protocol.WakeKind
import io.github.devonhope.nudgeband.protocol.WakeSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/** One stored night and its analysis (null when it has no 20 min of sleep). */
private class NightItem(val log: SleepLog, val analysis: NightAnalysis?) {
    val startUtc get() = log.epochs.first().utc
}

private fun offsetMinutes(utc: Long) =
    ZoneId.systemDefault().rules.getOffset(Instant.ofEpochSecond(utc)).totalSeconds / 60

@Composable
fun SleepScreen(vm: BandViewModel, modifier: Modifier = Modifier) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    // Oldest first; the page opens on the newest night.
    val nights = remember(history) { history.nights().map { NightItem(it, SleepAnalyzer.analyse(it)) } }
    var selectedStart by rememberSaveable { mutableStateOf<Long?>(null) }
    // The system's Save dialog: the user picks where the zip goes (e.g. Downloads), nothing is shared.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(vm::exportSleep)
    }
    val index = nights.indexOfFirst { it.startUtc == selectedStart }.takeIf { it >= 0 } ?: nights.lastIndex

    LazyColumn(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sleep", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(
                    onClick = { exportLauncher.launch("nudgeband-sleep-${LocalDate.now()}.zip") },
                    enabled = history.epochs.isNotEmpty() && !busy,
                ) { Text("Export") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = vm::syncLog, enabled = link is LinkState.Connected && !busy) { Text("Sync") }
            }
        }
        if (nights.isEmpty()) {
            item {
                Text(
                    "No nights yet. Wear the band to bed: the phone fetches each night by itself about an hour " +
                        "after the alarm (or tap Sync while connected)." +
                        if (connection.isSimulated) " With the simulator, tap \"Simulate a night\" on the Band tab first (each tap adds the night before). Simulated nights are kept apart from real ones." else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@LazyColumn
        }
        val item = nights[index]
        val analysed = nights.mapNotNull { n -> n.analysis?.let { n to it } }
        item {
            RecentNightsCard(analysed, item, profile) { picked -> selectedStart = picked.startUtc }
        }
        item {
            NightNav(
                item,
                hasOlder = index > 0,
                hasNewer = index < nights.lastIndex,
                onOlder = { selectedStart = nights[index - 1].startUtc },
                onNewer = { selectedStart = nights[index + 1].startUtc },
            )
        }
        val a = item.analysis
        if (a == null) {
            item { ShortNightCard(item.log) }
        } else {
            val wake = SleepView.wake(item.log, a)
            item { HeadlineCard(a, wake, profile) }
            item { ThroughTheNightCard(item.log, a, wake) }
            item { NightTiles(a, profile) }
        }
        profile?.let { p -> item { UsualCard(p) } }
        item {
            Text(
                "From wrist movement only. Settled and Restless say how still you were, not sleep stages " +
                    "like deep, light or REM. An estimate, not a medical measurement.",
                Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            TextButton(onClick = vm::clearHistory) { Text("Delete history on this phone") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String, note: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(
            title.uppercase(),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (note != null) {
            Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun PageCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

// ---- Last 2 weeks ------------------------------------------------------------------------------

/**
 * One bar per night from falling asleep to waking, on a clock axis (9 PM at the top, 11 AM at
 * the bottom), with the usual times as dashed lines. Tap a bar to open that night.
 */
@Composable
private fun RecentNightsCard(
    nights: List<Pair<NightItem, NightAnalysis>>,
    selected: NightItem,
    profile: SleepProfile?,
    onSelect: (NightItem) -> Unit,
) {
    if (nights.isEmpty()) return
    val days = 14
    val bars = remember(nights) { SleepView.bars(nights.map { it.second }, ::offsetMinutes, days) }
    val barItems = remember(bars) { bars.map { it to nights[it.index].first } }
    val c = sleepColors()
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.outline
    val strong = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val usualOnset = profile?.takeIf { it.ready }?.typicalOnsetMinute?.let(SleepView::aroundMidnight)
    val usualWake = profile?.takeIf { it.ready }?.typicalWakeMinute?.let(SleepView::aroundMidnight)
    val newest = nights.maxBy { it.second.onsetUtc }.second
    val newestDay = SleepView.eveningDay(newest.onsetUtc, offsetMinutes(newest.onsetUtc))

    PageCard {
        SectionTitle("Last 2 weeks", if (usualOnset != null) "dashed = your usual" else null)
        Canvas(
            Modifier.fillMaxWidth().height(160.dp)
                .semantics { contentDescription = "Bedtime and wake time for the last ${bars.size} nights" }
                .pointerInput(barItems) {
                    detectTapGestures { pos ->
                        val left = 40.dp.toPx()
                        val slot = (size.width - left) / days
                        val k = ((pos.x - left) / slot).toInt()
                        val daysAgo = days - 1 - k
                        barItems.firstOrNull { it.first.daysAgo == daysAgo }?.let { onSelect(it.second) }
                    }
                },
        ) {
            val left = 40.dp.toPx()
            val bottom = 18.dp.toPx()
            val top = 6.dp.toPx()
            val fromMin = -180 // 9 PM
            val toMin = 660 // 11 AM
            fun y(m: Int) = top + (m - fromMin).toFloat() / (toMin - fromMin) * (size.height - top - bottom)
            val small = TextStyle(fontSize = 10.sp, color = labelColor)
            for (m in listOf(-120, 0, 120, 240, 360, 480, 600)) {
                drawLine(grid, Offset(left, y(m)), Offset(size.width, y(m)), strokeWidth = 1f)
                val h = Math.floorMod(m / 60, 24)
                val label = if (is24) "%02d".format(h) else "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"
                val t = measurer.measure(label, small)
                drawText(t, topLeft = Offset(left - 6.dp.toPx() - t.size.width, y(m) - t.size.height / 2))
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
            usualOnset?.let { drawLine(c.barSelected.copy(alpha = 0.5f), Offset(left, y(it)), Offset(size.width, y(it)), 2f, pathEffect = dash) }
            usualWake?.let { drawLine(c.barSelected.copy(alpha = 0.5f), Offset(left, y(it)), Offset(size.width, y(it)), 2f, pathEffect = dash) }
            val slot = (size.width - left) / days
            val w = slot * 0.6f
            for (k in 0 until days) {
                val daysAgo = days - 1 - k
                val x = left + k * slot + (slot - w) / 2
                val dayNum = Instant.ofEpochSecond((newestDay - daysAgo + 1) * 86_400L + 12 * 3600)
                    .atZone(ZoneId.of("UTC")).dayOfMonth
                val bar = barItems.firstOrNull { it.first.daysAgo == daysAgo }
                val isSel = bar?.second === selected
                val t = measurer.measure(
                    dayNum.toString(),
                    small.copy(color = if (isSel) strong else labelColor, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal),
                )
                drawText(t, topLeft = Offset(x + w / 2 - t.size.width / 2, size.height - t.size.height))
                if (bar == null) continue
                val b: NightBar = bar.first
                val y1 = y(b.onsetMinute.coerceIn(fromMin, toMin))
                val y2 = y(b.wakeMinute.coerceIn(fromMin, toMin))
                drawRoundRect(
                    if (isSel) c.barSelected else c.bar,
                    Offset(x, y1), Size(w, max(w, y2 - y1)), CornerRadius(w / 2, w / 2),
                    alpha = if (b.complete) 1f else 0.5f,
                )
            }
        }
    }
}

// ---- Night header ------------------------------------------------------------------------------

@Composable
private fun NightNav(item: NightItem, hasOlder: Boolean, hasNewer: Boolean, onOlder: () -> Unit, onNewer: () -> Unit) {
    val evening = item.analysis?.onsetUtc ?: item.startUtc
    // A night that starts after midnight still belongs to the evening before.
    val eveningUtc = evening - if (SleepView.aroundMidnight(evening, offsetMinutes(evening)) in 0 until 720) 86_400L else 0L
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onOlder, enabled = hasOlder) { Text("‹", fontSize = 20.sp) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${formatDate(eveningUtc)} night", style = MaterialTheme.typography.titleMedium)
            Text(
                "${formatDate(eveningUtc + 86_400L)} morning",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalIconButton(onClick = onNewer, enabled = hasNewer) { Text("›", fontSize = 20.sp) }
    }
}

@Composable
private fun ShortNightCard(log: SleepLog) {
    PageCard {
        Text("Not enough sleep to read", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        val end = log.epochs.last().utc + log.epochSeconds
        Text(
            "The band logged ${formatTime(log.epochs.first().utc)} to ${formatTime(end)} but found no 20 minutes " +
                "of sleep in it (band off the wrist, or a short nap).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---- Headline ----------------------------------------------------------------------------------

@Composable
private fun HeadlineCard(a: NightAnalysis, wake: WakeSummary, profile: SleepProfile?) {
    val c = sleepColors()
    val usual = profile?.takeIf { it.ready }?.let { it.typicalSleptMinutes ?: it.typicalAsleepMinutes }
    PageCard {
        if (usual != null) {
            val d = a.asleepMinutes - usual
            val (text, color) = when {
                abs(d) < 10 -> "About your usual" to MaterialTheme.colorScheme.onSurfaceVariant
                d > 0 -> "${formatMinutes(d)} more than usual" to c.better
                else -> "${formatMinutes(-d)} less than usual" to c.worse
            }
            Pill(text, color)
            Spacer(Modifier.height(8.dp))
        }
        Text(
            buildAnnotatedString {
                val dim = SpanStyle(fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                append("${a.asleepMinutes / 60}")
                withStyle(dim) { append(" h ") }
                append("%02d".format(a.asleepMinutes % 60))
                withStyle(dim) { append(" min") }
            },
            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Light),
        )
        Text(
            "asleep, ${formatTime(a.onsetUtc)} to ${formatTime(a.finalWakeUtc)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        val (title, detail) = wakeWords(wake)
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(if (wake.kind == WakeKind.NONE) c.offWrist else c.wake, CircleShape))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.bodyMedium)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun wakeWords(w: WakeSummary): Pair<String, String> {
    val at = w.utc?.let(::formatTime) ?: ""
    return when (w.kind) {
        WakeKind.SMART -> "Smart wake at $at" to
            (w.minutesIntoWindow?.let { "In a restless moment, ${formatMinutes(it)} into your window" } ?: "In a restless moment")
        WakeKind.WINDOW_END -> "Alarm at $at" to "No restless moment in the window, so it woke you at the end"
        WakeKind.STOPPED -> "Stopped at $at" to "You stopped the alarm"
        WakeKind.EXACT -> "Alarm at $at" to "Exact alarm, no smart window"
        WakeKind.NONE -> "Night ended early" to "No wake-up recorded, so the times are a best guess"
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(12.dp)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

// ---- Through the night -------------------------------------------------------------------------

/**
 * Settled, Restless and Awake each on their own row, a movement strip underneath (bright bars are
 * epochs that count as a move), the wake window shaded and the wake-up as a line.
 */
@Composable
private fun ThroughTheNightCard(log: SleepLog, a: NightAnalysis, wake: WakeSummary) {
    val c = sleepColors()
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val axisColor = MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outlineVariant
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val epochs = log.epochs
    val ep = log.epochSeconds
    val from = epochs.indexOfFirst { it.utc >= a.bandOnUtc }.coerceAtLeast(0)
    val to = (a.periodEnd + 30).coerceAtMost(epochs.size) // 15 min past the wake-up
    if (to <= from) return
    val runs = remember(a) { SleepView.runs(a.stages, from, to) }
    val moveBar = max(SleepAnalyzer.MOVE_FLOOR_MG, SleepAnalyzer.MOVE_FACTOR * a.baseline)

    PageCard {
        SectionTitle("Through the night", "band on ${formatTime(a.bandOnUtc)}")
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).semantics {
                contentDescription = "Night chart: ${formatMinutes(a.settledMinutes)} settled, " +
                    "${formatMinutes(a.restlessMinutes)} restless, ${formatMinutes(a.awakeMinutes)} awake"
            },
        ) {
            val left = 62.dp.toPx()
            val lane = 26.dp.toPx()
            val gap = 4.dp.toPx()
            val lanesH = 3 * (lane + gap)
            val moveTop = lanesH + 10.dp.toPx()
            val moveH = 40.dp.toPx()
            val axisY = moveTop + moveH
            val width = size.width - left
            val startUtc = epochs[from].utc
            val span = ((to - from) * ep).toFloat().coerceAtLeast(1f)
            fun x(utc: Long) = left + width * (utc - startUtc) / span
            fun xi(i: Int) = left + width * (i - from) / (to - from).toFloat()

            wake.windowStartUtc?.let { ws ->
                val end = wake.utc ?: epochs[to - 1].utc
                drawRect(c.awake.copy(alpha = 0.13f), Offset(x(ws), 0f), Size(x(end) - x(ws), axisY))
            }
            val labelStyle = TextStyle(fontSize = 11.sp, color = labelColor)
            listOf("Awake", "Restless", "Settled", "Moves").forEachIndexed { k, name ->
                val cy = if (k < 3) k * (lane + gap) + lane / 2 else moveTop + moveH / 2
                if (k < 3) drawRoundRect(c.lane, Offset(left, k * (lane + gap)), Size(width, lane), CornerRadius(6.dp.toPx()))
                val t = measurer.measure(name, labelStyle)
                drawText(t, topLeft = Offset(left - 8.dp.toPx() - t.size.width, cy - t.size.height / 2))
            }
            val inset = 3.dp.toPx()
            for (r in runs) {
                val x1 = xi(r.start)
                val w = max(1.5f, xi(r.end) - x1)
                val laneIndex = when (r.stage) {
                    SleepStage.AWAKE -> 0
                    SleepStage.RESTLESS -> 1
                    SleepStage.SETTLED -> 2
                    else -> -1
                }
                if (laneIndex >= 0) {
                    val color = when (r.stage) {
                        SleepStage.AWAKE -> c.awake
                        SleepStage.RESTLESS -> c.restless
                        else -> c.settled
                    }
                    drawRoundRect(
                        color, Offset(x1, laneIndex * (lane + gap) + inset), Size(w, lane - 2 * inset),
                        CornerRadius(minOf(4.dp.toPx(), w / 2)),
                    )
                } else if (r.stage == SleepStage.OFF_WRIST) {
                    drawRect(c.offWrist.copy(alpha = 0.35f), Offset(x1, 0f), Size(w, lanesH - gap))
                }
            }
            // Movement: log scale from half the quiet level to a big turn-over.
            val lo = ln(max(1.0, a.baseline * 0.5))
            val hi = ln(60_000.0)
            val bw = max(1f, width / (to - from))
            for (i in from until to) {
                val v = epochs[i].activity
                if (!epochs[i].hasData || a.stages[i] == SleepStage.OFF_WRIST) continue
                val f = ((ln(v.toDouble().coerceAtLeast(1.0)) - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat()
                if (f < 0.04f) continue
                drawRect(if (v >= moveBar) c.move else c.motion, Offset(xi(i), axisY - f * moveH), Size(bw, f * moveH))
            }
            drawLine(grid, Offset(left, axisY), Offset(size.width, axisY), 1f)
            wake.utc?.let { wu ->
                drawLine(c.wake, Offset(x(wu), 0f), Offset(x(wu), axisY), strokeWidth = 2.dp.toPx())
                drawCircle(c.wake, 3.5.dp.toPx(), Offset(x(wu), 3.5.dp.toPx()))
            }
            // Hour ticks: every hour on short nights, every 2 h otherwise.
            val step = if (span > 6 * 3600) 2 else 1
            val zone = ZoneId.systemDefault()
            var tick = Instant.ofEpochSecond(startUtc).atZone(zone).withMinute(0).withSecond(0).withNano(0).plusHours(1)
            val endUtc = startUtc + span.toLong()
            val axisStyle = TextStyle(fontSize = 10.sp, color = axisColor)
            while (tick.toEpochSecond() < endUtc) {
                if (tick.hour % step == 0) {
                    val tx = x(tick.toEpochSecond())
                    drawLine(grid.copy(alpha = 0.4f), Offset(tx, 0f), Offset(tx, axisY), 1f)
                    val h = tick.hour
                    val label = if (is24) "%02d".format(h) else "${if (h % 12 == 0) 12 else h % 12}${if (h < 12) "a" else "p"}"
                    val t = measurer.measure(label, axisStyle)
                    drawText(t, topLeft = Offset(tx - t.size.width / 2, size.height - t.size.height))
                }
                tick = tick.plusHours(1)
            }
        }
        Spacer(Modifier.height(14.dp))
        StageSplit(a)
    }
}

@Composable
private fun StageSplit(a: NightAnalysis) {
    val c = sleepColors()
    val parts = listOf(
        Triple("Settled", a.settledMinutes, c.settled),
        Triple("Restless", a.restlessMinutes, c.restless),
        Triple("Awake", a.awakeMinutes, c.awake),
    )
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.filter { it.second > 0 }.forEach { (_, m, color) ->
            Box(Modifier.weight(m.toFloat()).height(12.dp).background(color))
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        parts.forEach { (name, m, color) ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(color, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(formatMinutes(m), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

// ---- Tiles -------------------------------------------------------------------------------------

@Composable
private fun NightTiles(a: NightAnalysis, profile: SleepProfile?) {
    val p = profile?.takeIf { it.ready }
    val tiles = listOf(
        Triple("Fell asleep", formatTime(a.onsetUtc), "${formatMinutes(a.settlingMinutes.coerceAtLeast(0))} after band on"),
        Triple(
            "Sleep efficiency", "${(a.efficiency * 100).roundToInt()} %",
            p?.efficiency?.let { "usual ${(it * 100).roundToInt()} %" } ?: "asleep / in bed",
        ),
        Triple(
            "Awake in the night", formatMinutes(a.awakeMinutes),
            "${a.awakenings} ${if (a.awakenings == 1) "time" else "times"}, ${a.longAwakenings} over 5 min",
        ),
        Triple("Longest settled", formatMinutes(a.longestSettledMinutes), "without a restless spell"),
        Triple(
            "Restless spells", "${a.restlessSpells}",
            if (a.restlessSpells > 0) "about one every ${formatMinutes(a.periodMinutes / a.restlessSpells)}" else "none this night",
        ),
        Triple(
            "Turning over", "%.1f / h".format(a.movesPerHour),
            p?.movesPerHour?.let { "usual %.1f / h".format(it) } ?: "moves per hour asleep",
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value, hint) -> Tile(label, value, hint, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, hint: String, modifier: Modifier) {
    Card(
        modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.titleLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, minLines = 2)
        }
    }
}

// ---- Your usual (profile) ----------------------------------------------------------------------

/** "Your usual": the profile learned from every stored night, rebuilt after each download. */
@Composable
private fun UsualCard(p: SleepProfile) {
    fun clock(m: Int?) = m?.let { formatTime(it / 60, it % 60) } ?: "not clear yet"
    fun spread(m: Int?) = m?.let { "  ± ${formatMinutes(it)}" } ?: ""
    PageCard {
        SectionTitle("Your usual", "median of ${p.nightsUsed} ${if (p.nightsUsed == 1) "night" else "nights"}")
        if (!p.ready) {
            Text(
                "Learning from ${p.nightsUsed} of ${SleepProfile.MIN_NIGHTS} nights so far. It fills in after a few more nights.",
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        UsualRow("Asleep by", clock(p.typicalOnsetMinute) + spread(p.onsetSpreadMinutes))
        UsualRow("Up at", clock(p.typicalWakeMinute) + spread(p.wakeSpreadMinutes))
        (p.typicalSleptMinutes ?: p.typicalAsleepMinutes)?.let { UsualRow("Time asleep", formatMinutes(it)) }
        p.typicalAwakeMinutes?.let { m ->
            UsualRow("Awake in the night", formatMinutes(m) + (p.typicalAwakenings?.let { ", $it times" } ?: ""))
        }
        p.efficiency?.let { UsualRow("Sleep efficiency", "${(it * 100).roundToInt()} %") }
        UsualRow("Restless spells every", p.cycleMinutes?.let { "about ${formatMinutes(it)} (rough)" } ?: "not clear yet")
        Text(
            "Kept on this phone only.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun UsualRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
