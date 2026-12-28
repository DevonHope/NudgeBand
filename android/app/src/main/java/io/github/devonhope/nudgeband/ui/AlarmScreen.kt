package io.github.devonhope.nudgeband.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.NightConfig
import io.github.devonhope.nudgeband.protocol.OneOffAlarm
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import io.github.devonhope.nudgeband.protocol.VibrationPattern
import kotlin.math.roundToInt

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** A round day button for the regular alarm: first letter shown, full name read out. */
@Composable
private fun DayButton(name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(40.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(vm: BandViewModel, modifier: Modifier = Modifier) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val bandAlarm by connection.alarm.collectAsStateWithLifecycle()
    val savedAlarm by vm.savedAlarm.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val connected = link is LinkState.Connected

    // Edit a local copy; it is saved (in the app, and on the band when connected) when you tap Save.
    // Connected, the band's alarm is the reference (the app syncs with it on connect).
    val reference = if (connected) bandAlarm ?: savedAlarm else savedAlarm
    var draft by remember { mutableStateOf(reference ?: AlarmConfig(enabled = true)) }
    LaunchedEffect(reference) { reference?.let { draft = it } }
    var pickTime by remember { mutableStateOf(false) }

    // Night settings (fw 0.10+): edited and saved together with the alarm.
    val bandNight by connection.night.collectAsStateWithLifecycle()
    val savedNight by vm.savedNight.collectAsStateWithLifecycle()
    val nightReference = if (connected) bandNight ?: savedNight else savedNight
    var nightDraft by remember { mutableStateOf(nightReference ?: NightConfig()) }
    LaunchedEffect(nightReference) { nightReference?.let { nightDraft = it } }
    var pickNightTime by remember { mutableStateOf(false) }
    val bandHasNight = !connected || bandNight != null
    val nightChanged = bandHasNight && nightDraft != (nightReference ?: NightConfig())

    val changed = reference == null || draft != reference || nightChanged

    val ringToday by vm.ringToday.collectAsStateWithLifecycle()
    ringToday?.let { q ->
        AlertDialog(
            onDismissRequest = { vm.answerRingToday(false) },
            title = { Text("Ring again today?") },
            text = {
                Text(
                    "You were already woken today, so the new time starts tomorrow. " +
                        "Should the band also ring today at ${formatTime(q.hour, q.minute)}?",
                )
            },
            confirmButton = { Button(onClick = { vm.answerRingToday(true) }) { Text("Ring today too") } },
            dismissButton = { TextButton(onClick = { vm.answerRingToday(false) }) { Text("From tomorrow") } },
        )
    }

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PageHeader("Alarm")
            if (!connected) {
                DotLine("Not connected", "A saved change goes to the band next time it connects.", sleepColors().awake)
            }

            PageCard {
                SectionTitle("Regular alarm", trailing = {
                    Switch(checked = draft.enabled, onCheckedChange = { draft = draft.copy(enabled = it) })
                })
                Text(
                    formatTime(draft.hour, draft.minute),
                    Modifier.clickable { pickTime = true },
                    style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Light),
                    color = if (draft.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                )
                Text(
                    when {
                        !draft.enabled -> "Off. Turn it on to wake at ${formatTime(draft.hour, draft.minute)}."
                        draft.smartWake && draft.windowMinutes > 0 ->
                            "Wakes you in light sleep between ${windowStartLabel(draft)} and ${formatTime(draft.hour, draft.minute)}."
                        else -> "Wakes you at ${formatTime(draft.hour, draft.minute)}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayNames.forEachIndexed { i, name ->
                        val bit = 1 shl i
                        DayButton(name, selected = draft.days and bit != 0, Modifier.weight(1f)) {
                            draft = draft.copy(days = draft.days xor bit)
                        }
                    }
                }
                Note(
                    if (draft.days == 0) "No days picked: rings every day. For a single date, use a one-off alarm."
                    else "Repeats on the picked days.",
                    Modifier.padding(top = 8.dp),
                )
                ButtonRow {
                    OutlinedButton(onClick = { pickTime = true }) { Text("Change time") }
                    OutlinedButton(onClick = { draft = draft.plusMinutes(-1) }) { Text("-1 min") }
                    OutlinedButton(onClick = { draft = draft.plusMinutes(1) }) { Text("+1 min") }
                }
            }

            OneOffCard(vm, regular = reference ?: draft)

            PageCard {
                SectionTitle("Smart wake")
                SwitchRow(
                    "Wait for light sleep",
                    "inside the window before the alarm",
                    checked = draft.smartWake,
                    onCheckedChange = { draft = draft.copy(smartWake = it) },
                )
                if (draft.smartWake) {
                    SliderRow("Window before the alarm", "${draft.windowMinutes} min", draft.windowMinutes.toFloat(), 5f..60f, steps = 10) {
                        draft = draft.copy(windowMinutes = (it / 5).roundToInt() * 5)
                    }
                }
            }

            if (bandHasNight) MoveToStopCard(nightDraft) { nightDraft = it }

            NightCard(
                night = nightDraft,
                alarm = draft,
                supported = bandHasNight,
                onChange = { nightDraft = it },
                onPickTime = { pickNightTime = true },
            )

            PageCard {
                SectionTitle("Vibration")
                Column {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        VibrationPattern.entries.forEachIndexed { i, p ->
                            SegmentedButton(
                                selected = draft.pattern == p,
                                onClick = { draft = draft.copy(pattern = p) },
                                shape = SegmentedButtonDefaults.itemShape(i, VibrationPattern.entries.size),
                            ) { Text(p.label, maxLines = 1) }
                        }
                    }
                    SliderRow("Strength", "${(draft.intensity * 100 / 255)} %", draft.intensity.toFloat(), 40f..255f) {
                        draft = draft.copy(intensity = it.roundToInt())
                    }
                    SliderRow("Soft start", "${draft.rampSeconds} s", draft.rampSeconds.toFloat(), 0f..60f) {
                        draft = draft.copy(rampSeconds = it.roundToInt())
                    }
                    SliderRow("Buzz for", "${draft.buzzSeconds} s", draft.buzzSeconds.toFloat(), 5f..120f) {
                        draft = draft.copy(buzzSeconds = it.roundToInt())
                    }
                    Note(
                        if (draft.repeatMinutes == 0) "Buzz once for ${draft.buzzSeconds} s"
                        else "Buzz ${draft.buzzSeconds} s, then again every ${draft.repeatMinutes} min (up to ${draft.maxRepeats} times)",
                    )
                    Spacer(Modifier.height(8.dp))
                    RowDivider()
                    // Repeats: how long to wait before buzzing again, and how many more times.
                    SwitchRow(
                        "Buzz again if not stopped",
                        checked = draft.repeatMinutes > 0,
                        onCheckedChange = {
                            draft = if (it) draft.copy(repeatMinutes = 2, maxRepeats = draft.maxRepeats.coerceAtLeast(1))
                            else draft.copy(repeatMinutes = 0)
                        },
                    )
                    if (draft.repeatMinutes > 0) {
                        SliderRow("Wait between buzzes", "${draft.repeatMinutes} min", draft.repeatMinutes.toFloat(), 1f..30f, steps = 28) {
                            draft = draft.copy(repeatMinutes = it.roundToInt().coerceIn(1, 30))
                        }
                        SliderRow(
                            "Repeat up to",
                            "${draft.maxRepeats} " + if (draft.maxRepeats == 1) "time" else "times",
                            draft.maxRepeats.toFloat(), 1f..10f, steps = 8,
                        ) {
                            draft = draft.copy(maxRepeats = it.roundToInt().coerceIn(1, 10))
                        }
                    }
                    ButtonRow {
                        OutlinedButton(onClick = { vm.testBuzz(draft.intensity) }, enabled = connected) { Text("Try it") }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        // Pinned under the list, so unsaved changes are never hidden off screen (band test 2026-12-09).
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            RowDivider()
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(8.dp).background(
                        if (changed) sleepColors().awake else sleepColors().better,
                        CircleShape,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (changed) "Unsaved changes" else if (connected) "Saved on the band" else "Saved",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (changed) TextButton(
                    onClick = {
                        reference?.let { draft = it }
                        nightDraft = nightReference ?: NightConfig()
                    },
                    enabled = !busy && reference != null,
                ) { Text("Undo") }
                Button(onClick = { vm.saveAlarm(draft, if (bandHasNight) nightDraft else null) }, enabled = !busy && changed) {
                    Text(if (connected) "Save to band" else "Save")
                }
            }
        }
    }

    if (pickTime) TimeDialog(draft.hour, draft.minute, onDismiss = { pickTime = false }) { h, m ->
        draft = draft.copy(hour = h, minute = m)
        pickTime = false
    }
    if (pickNightTime) TimeDialog(nightDraft.hour, nightDraft.minute, onDismiss = { pickNightTime = false }) { h, m ->
        nightDraft = nightDraft.copy(hour = h, minute = m)
        pickNightTime = false
    }
}

private val oneOffDateFormat = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * One-off alarm (fw 0.11+): one alarm on a picked date. It replaces that day's regular alarm, and
 * the regular schedule carries on the day after. Saved straight away (not with the Save bar).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneOffCard(vm: BandViewModel, regular: AlarmConfig) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val bandOneOff by connection.oneOff.collectAsStateWithLifecycle()
    val saved by vm.savedOneOff.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val connected = link is LinkState.Connected
    val current = (if (connected) bandOneOff else saved) ?: OneOffAlarm.NONE
    val supported = !connected || bandOneOff != null
    val today = LocalDate.now(ZoneId.systemDefault())
    // Picking: first the date, then the time.
    var pickDate by remember { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }

    PageCard {
        SectionTitle("One-off alarm", note = "replaces that day's alarm")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Note("An alarm for one date only. It replaces that day's regular alarm; the regular one carries on the next day.")
            if (!supported) {
                Text(
                    "This band's firmware is too old for one-off alarms (needs 0.11 or newer).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }
            val passed = current.set && current.date.isBefore(today)
            if (current.set && !passed) {
                Text(
                    "${oneOffDateFormat.format(current.date)}, ${formatTime(current.hour, current.minute)}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (current.done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    when {
                        current.done -> "Done: it already rang. No other alarm that day."
                        current.smartWake && regular.windowMinutes > 0 -> "Smart wake in the ${regular.windowMinutes} min before. Buzz settings from your regular alarm."
                        else -> "Exact time. Buzz settings from your regular alarm."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!current.done) {
                    RowDivider()
                    SwitchRow(
                        "Smart wake",
                        checked = current.smartWake,
                        enabled = !busy,
                        onCheckedChange = { vm.saveOneOff(current.copy(smartWake = it, done = false)) },
                    )
                }
                ButtonRow(Modifier.padding(top = 0.dp)) {
                    OutlinedButton(onClick = { pickDate = true }, enabled = !busy) { Text("Change") }
                    TextButton(onClick = { vm.saveOneOff(OneOffAlarm.NONE) }, enabled = !busy) {
                        Text(if (current.done) "Clear" else "Cancel it")
                    }
                }
            } else {
                OutlinedButton(onClick = { pickDate = true }, enabled = !busy) { Text("Set a one-off alarm") }
            }
        }
    }

    if (pickDate) {
        val startDate = if (current.set && !current.date.isBefore(today)) current.date else today
        val state = rememberDatePickerState(
            initialSelectedDateMillis = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                // The picker's dates are UTC midnights.
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val d = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return !d.isBefore(today) && d.year <= OneOffAlarm.MAX_YEAR
                }
                override fun isSelectableYear(year: Int): Boolean = year in today.year..OneOffAlarm.MAX_YEAR
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickedDate = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        pickDate = false
                    },
                    enabled = state.selectedDateMillis != null,
                ) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    pickedDate?.let { date ->
        val h = if (current.set) current.hour else regular.hour
        val m = if (current.set) current.minute else regular.minute
        TimeDialog(h, m, onDismiss = { pickedDate = null }) { hour, minute ->
            pickedDate = null
            vm.saveOneOff(
                OneOffAlarm(
                    set = true, date = date, hour = hour, minute = minute,
                    smartWake = if (current.set) current.smartWake else regular.smartWake,
                ),
            )
        }
    }
}

/** When the band starts tracking the night: a set time, taking it off the dock, or automatic. */
@Composable
private fun NightCard(
    night: NightConfig,
    alarm: AlarmConfig,
    supported: Boolean,
    onChange: (NightConfig) -> Unit,
    onPickTime: () -> Unit,
) {
    PageCard {
        SectionTitle("Night tracking")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Note("When the band starts recording your night. Smart wake judges light sleep against the night so far.")
            if (!supported) {
                Text(
                    "This band's firmware is too old for night settings (needs 0.10 or newer).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }
            SwitchRow(
                "Start at a set time",
                if (night.atTime) formatTime(night.hour, night.minute) else null,
                checked = night.atTime,
                onCheckedChange = { onChange(night.copy(atTime = it)) },
            )
            if (night.atTime) OutlinedButton(onClick = onPickTime) { Text("Change start time") }
            RowDivider()
            SwitchRow(
                "Start when taken off the dock",
                checked = night.whenUndocked,
                onCheckedChange = { onChange(night.copy(whenUndocked = it)) },
            )
            if (night.whenUndocked) {
                SliderRow(
                    "Start",
                    if (night.undockDelayMinutes == 0) "right away" else "${night.undockDelayMinutes} min after",
                    night.undockDelayMinutes.toFloat(),
                    0f..NightConfig.MAX_DELAY_MINUTES.toFloat(),
                    steps = NightConfig.MAX_DELAY_MINUTES / 5 - 1,
                ) { onChange(night.copy(undockDelayMinutes = (it / 5).roundToInt() * 5)) }
            }
            DotLine(nightSummary(night, alarm), null, MaterialTheme.colorScheme.primary)
        }
    }
}

/** Move to stop: moving for a while (getting up, walking) stops the ringing alarm. */
@Composable
private fun MoveToStopCard(night: NightConfig, onChange: (NightConfig) -> Unit) {
    PageCard {
        SectionTitle("Move to stop")
        Column {
            SwitchRow(
                "Get up and move to stop",
                "turns the alarm off without the phone",
                checked = night.moveStopSeconds > 0,
                onCheckedChange = { onChange(night.copy(moveStopSeconds = if (it) 60 else 0)) },
            )
            if (night.moveStopSeconds > 0) {
                SliderRow(
                    "Keep moving for",
                    "${night.moveStopSeconds} s",
                    night.moveStopSeconds.toFloat(),
                    NightConfig.MOVE_STOP_MIN.toFloat()..NightConfig.MOVE_STOP_MAX.toFloat(),
                    steps = (NightConfig.MOVE_STOP_MAX - NightConfig.MOVE_STOP_MIN) / 10 - 1,
                ) { onChange(night.copy(moveStopSeconds = (it / 10).roundToInt() * 10)) }
                Note(
                    "Only the pauses between buzzes count, because the motor shakes the band. A short stop " +
                        "(a few seconds) starts the count again. Stop alarm in the app still works.",
                )
            }
        }
    }
}

private fun nightSummary(n: NightConfig, a: AlarmConfig): String {
    val autoStart = (a.hour * 60 + a.minute - NightConfig.AUTO_HOURS * 60 + 24 * 60) % (24 * 60)
    return when {
        n.automatic -> "Automatic: tracking starts ${NightConfig.AUTO_HOURS} hours before the alarm (${formatTime(autoStart / 60, autoStart % 60)})."
        n.atTime && n.whenUndocked -> "Tracking starts at ${formatTime(n.hour, n.minute)} or when the band leaves the dock, whichever comes first."
        n.atTime -> "Tracking starts at ${formatTime(n.hour, n.minute)}."
        else -> "Tracking starts when the band leaves the dock. If it stays on the dock, it starts with the wake window."
    } + " Never more than 12 hours before the alarm; time on the dock isn't counted."
}

private fun AlarmConfig.plusMinutes(d: Int): AlarmConfig {
    val total = ((hour * 60 + minute + d) % (24 * 60) + 24 * 60) % (24 * 60)
    return copy(hour = total / 60, minute = total % 60)
}

private fun windowStartLabel(a: AlarmConfig): String {
    val total = (a.hour * 60 + a.minute - a.windowMinutes + 24 * 60) % (24 * 60)
    return formatTime(total / 60, total % 60)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val is24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(hour, minute, is24h)
    // The dial snaps minutes to steps of 5 when dragged; typing gives any minute.
    var typing by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onClick = { onPick(state.hour, state.minute) }) { Text("OK") } },
        dismissButton = {
            Row {
                TextButton(onClick = { typing = !typing }) { Text(if (typing) "Use dial" else "Type time") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        text = { if (typing) TimeInput(state) else TimePicker(state) },
    )
}
