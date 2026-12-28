package io.github.devonhope.nudgeband.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.BandName
import io.github.devonhope.nudgeband.protocol.BandStatus
import io.github.devonhope.nudgeband.protocol.MotorCheck
import io.github.devonhope.nudgeband.protocol.WakeReason

@Composable
fun BandScreen(vm: BandViewModel, modifier: Modifier = Modifier) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val found by connection.found.collectAsStateWithLifecycle()
    val status by connection.status.collectAsStateWithLifecycle()
    val alarm by connection.alarm.collectAsStateWithLifecycle()
    val bandName by connection.bandName.collectAsStateWithLifecycle()
    val useSim by vm.useSimulator.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val autoReconnecting by vm.autoReconnecting.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results -> if (results.values.all { it }) vm.startScan() }

    fun scan() {
        if (connection.isSimulated || hasBluetoothPermissions(context)) vm.startScan()
        else permissionLauncher.launch(bluetoothPermissions())
    }

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHeader("NudgeBand")
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        UpdateBanner(vm)

        when (val l = link) {
            is LinkState.Connected -> {
                ConnectedCard(bandName ?: l.name, bandName != null, status, alarm, vm)
                status?.let { StatusTiles(it, vm) }
            }
            is LinkState.Connecting -> PageCard {
                SectionTitle("Your band")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Connecting to ${l.name}...", style = MaterialTheme.typography.bodyLarge)
                }
            }
            else -> PageCard {
                SectionTitle("Your band")
                Pill("Not connected", MaterialTheme.colorScheme.onSurfaceVariant, dot = true)
                if (autoReconnecting && vm.savedBandName != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Looking for ${vm.savedBandName}. Keep the band nearby.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (l is LinkState.Failed) {
                    Spacer(Modifier.height(10.dp))
                    Text(l.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                if (l == LinkState.Scanning) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Looking for bands nearby. Take the band off the dock to wake its radio.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    found.forEach { band ->
                        RowDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.connect(band) }.padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(band.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text("${band.rssi} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    ButtonRow { TextButton(onClick = vm::stopScan) { Text("Stop looking") } }
                } else {
                    ButtonRow {
                        Button(onClick = { scan() }) { Text("Find my band") }
                        val saved = vm.savedBandAddress
                        if (!useSim && saved != null) {
                            OutlinedButton(onClick = vm::reconnectSaved) { Text("Reconnect to ${vm.savedBandName}") }
                        }
                    }
                }
            }
        }

        // Band firmware: while connected, and through a Bluetooth update (the link drops while the band restarts).
        val bandFw by vm.bandFirmware.collectAsStateWithLifecycle()
        if (!connection.isSimulated && (link is LinkState.Connected || bandFw is BandViewModel.BandFirmware.Working)) {
            BandFirmwareCard(vm, status)
        }

        if (useSim) SimulatorCard(vm, link is LinkState.Connected)
        AppVersionCard(vm)

        // At the bottom (user, 2026-12-09): a setting for trying the app, not daily use.
        PageCard {
            SwitchRow(
                "Use simulated band",
                "Try the app before your band is built. Turn off to connect a real band.",
                checked = useSim,
                onCheckedChange = vm::setUseSimulator,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ConnectedCard(name: String, canRename: Boolean, status: BandStatus?, alarm: AlarmConfig?, vm: BandViewModel) {
    val c = sleepColors()
    var renaming by remember { mutableStateOf(false) }
    if (renaming) RenameDialog(name, onDismiss = { renaming = false }) {
        renaming = false
        vm.renameBand(it)
    }
    PageCard {
        SectionTitle(name, trailing = { if (canRename) TextButton(onClick = { renaming = true }) { Text("Rename") } })
        if (status == null) {
            Pill("Connected", c.better, dot = true)
            Spacer(Modifier.height(8.dp))
            Text("Reading status...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Pill(
                when {
                    status.charging -> "Connected, charging"
                    status.docked -> "Connected, on the dock"
                    else -> "Connected"
                },
                c.better,
                dot = true,
            )
            Spacer(Modifier.height(8.dp))
            val dim = SpanStyle(fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                buildAnnotatedString {
                    if (status.batteryKnown) {
                        append("${status.batteryPercent}")
                        withStyle(dim) { append(" %") }
                    } else {
                        append("--")
                    }
                },
                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Light),
            )
            Text(
                when {
                    !status.batteryKnown -> "battery not measured yet"
                    status.charging -> "battery, charging on the dock"
                    status.docked -> "battery, on the dock"
                    else -> "battery"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (status.batteryKnown) {
                Spacer(Modifier.height(12.dp))
                val fill = when {
                    status.batteryPercent < 10 -> c.wake
                    status.batteryPercent < 25 -> c.awake
                    else -> c.better
                }
                Box(
                    Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(status.batteryPercent.coerceIn(2, 100) / 100f)
                            .clip(RoundedCornerShape(5.dp)).background(fill),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            val alarmOn = alarm?.enabled == true
            if (status.nextAlarmUtc != 0L && alarmOn) {
                DotLine(
                    "Next alarm ${formatDate(status.nextAlarmUtc)}, ${formatTime(status.nextAlarmUtc)}",
                    if (alarm != null && alarm.smartWake && alarm.windowMinutes > 0) "Smart wake in the ${alarm.windowMinutes} min before"
                    else "Exact time",
                    MaterialTheme.colorScheme.primary,
                )
            } else {
                DotLine("Next alarm: off", "Set one on the Alarm tab", MaterialTheme.colorScheme.outline)
            }
            if (!status.timeSet) {
                Spacer(Modifier.height(8.dp))
                Text("The band's clock is not set yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        ButtonRow(Modifier.padding(top = 4.dp)) {
            Button(onClick = { vm.testBuzz(150) }) { Text("Test buzz") }
            OutlinedButton(onClick = vm::identify) { Text("Blink LED") }
            OutlinedButton(onClick = vm::dismiss) { Text("Stop alarm") }
            TextButton(onClick = vm::disconnect) { Text("Disconnect") }
        }
    }
}

/** What the band is doing, its last wake-up, its clock and its motor, as tiles. */
@Composable
private fun StatusTiles(status: BandStatus, vm: BandViewModel) {
    val c = sleepColors()
    val bgSync = remember { vm.lastBackgroundTimeSync() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Now", status.state.label, "firmware ${status.firmwareVersion}", Modifier.weight(1f).fillMaxHeight())
            if (status.lastWakeReason != WakeReason.NONE) {
                Tile(
                    "Last wake", formatTime(status.lastWakeUtc),
                    "${formatDate(status.lastWakeUtc)}, ${status.lastWakeReason.label.lowercase()}", Modifier.weight(1f).fillMaxHeight(),
                )
            } else {
                Tile("Last wake", "None yet", "since the band started", Modifier.weight(1f).fillMaxHeight())
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(
                "Clock",
                if (status.timeSet) "Set" else "Not set",
                if (bgSync > 0) "synced in background ${formatDate(bgSync / 1000)}, ${formatTime(bgSync / 1000)}"
                else "set by the app when it connects",
                Modifier.weight(1f).fillMaxHeight(),
                valueColor = if (status.timeSet) Color.Unspecified else MaterialTheme.colorScheme.error,
            )
            when (status.motorCheck) {
                MotorCheck.FELT -> Tile("Motor", "Working", "the sensor felt the last buzz", Modifier.weight(1f).fillMaxHeight())
                MotorCheck.NOT_FELT -> Tile("Motor", "Not felt", "check the motor", Modifier.weight(1f).fillMaxHeight(), valueColor = c.wake)
                MotorCheck.UNKNOWN -> Tile("Motor", "Not checked", "checked on the next buzz", Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SimulatorCard(vm: BandViewModel, connected: Boolean) {
    val sim = vm.simulator ?: return
    val buzzing by sim.buzzing.collectAsStateWithLifecycle()
    PageCard {
        SectionTitle("Simulator")
        Text(
            if (buzzing) "The simulated motor is buzzing now."
            else "Fake a night of sleep, then open the Sleep tab and tap Sync.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ButtonRow {
            Button(onClick = vm::simulateNight, enabled = connected) { Text("Simulate a night") }
            OutlinedButton(onClick = { sim.toggleDock() }, enabled = connected) { Text("Dock / undock") }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    val problem = BandName.problem(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this band") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = {
                        Text(problem ?: "Kept on the band. Up to ${BandName.MAX_BYTES} letters.")
                    },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(text) }, enabled = problem == null && text.trim() != current) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
