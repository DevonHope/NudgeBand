package io.github.devonhope.nudgeband.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.BandViewModel.BandFirmware
import io.github.devonhope.nudgeband.protocol.BandStatus
import io.github.devonhope.nudgeband.update.FirmwareVersion
import io.github.devonhope.nudgeband.update.updateBlock

/**
 * Band firmware version and Bluetooth updates (Band tab, while connected to a real band).
 * The rules shown here are the band's own (firmware/src/dfu_guard.c).
 */
@Composable
fun BandFirmwareCard(vm: BandViewModel, status: BandStatus?) {
    val state by vm.bandFirmware.collectAsStateWithLifecycle()
    val alarm by vm.savedAlarm.collectAsStateWithLifecycle()
    var confirmFile by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.updateBandFromFile(uri)
    }
    val working = state is BandFirmware.Working
    val block = status?.let { updateBlock(it, alarm, System.currentTimeMillis() / 1000) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Band firmware " + (status?.let { FirmwareVersion.of(it).let { v -> "${v.major}.${v.minor}" } } ?: ""),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = { vm.checkBandFirmware() }, enabled = !working && status != null) {
                    Text("Check for updates")
                }
            }
            when (val s = state) {
                is BandFirmware.Checking -> Text("Checking...", style = MaterialTheme.typography.bodySmall)
                is BandFirmware.UpToDate -> Text("The band has the newest firmware.", style = MaterialTheme.typography.bodySmall)
                is BandFirmware.Available -> {
                    Text(
                        "Firmware ${s.version} is available (${s.release.tag})." +
                            if (s.release.preRelease) " This is a test build." else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { vm.updateBandFromRelease(s.release) }, enabled = block == null) {
                        Text("Update band")
                    }
                }
                is BandFirmware.Working -> {
                    if (s.percent != null) {
                        LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("${s.stage}... ${s.percent} %", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("${s.stage}...", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Keep the phone near the band and the app open.", style = MaterialTheme.typography.bodySmall)
                }
                is BandFirmware.Done -> Text(
                    "Updated to ${s.version}. The band kept its alarm, pairing and nights.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                is BandFirmware.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                BandFirmware.Idle -> Unit
            }
            if (block != null && !working) {
                Text(block.message, style = MaterialTheme.typography.bodySmall)
            }
            if (!working) {
                TextButton(onClick = { confirmFile = true }, enabled = block == null) { Text("Update from a file...") }
            }
        }
    }

    if (confirmFile) {
        AlertDialog(
            onDismissRequest = { confirmFile = false },
            title = { Text("Update from a file") },
            text = {
                Text(
                    "Pick a signed band firmware file (.bin) from a release or a project build. " +
                        "The band only starts firmware signed with the project key, and goes back to its " +
                        "current firmware if the new one doesn't start properly.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFile = false
                    picker.launch(arrayOf("application/octet-stream", "*/*"))
                }) { Text("Choose file") }
            },
            dismissButton = { TextButton(onClick = { confirmFile = false }) { Text("Cancel") } },
        )
    }
}
