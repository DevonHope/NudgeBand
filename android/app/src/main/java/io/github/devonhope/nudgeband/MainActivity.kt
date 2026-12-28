package io.github.devonhope.nudgeband

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.BandState
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.ui.AlarmScreen
import io.github.devonhope.nudgeband.ui.BandScreen
import io.github.devonhope.nudgeband.ui.DebugScreen
import io.github.devonhope.nudgeband.ui.NudgeTheme
import io.github.devonhope.nudgeband.ui.SleepScreen
import io.github.devonhope.nudgeband.ui.formatTime
import io.github.devonhope.nudgeband.ui.hasBluetoothPermissions

class MainActivity : ComponentActivity() {
    private val vm: BandViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NudgeTheme { NudgeApp(vm) } }
    }

    // Reconnect to the saved band whenever the app is on screen; pause in the background.
    override fun onStart() {
        super.onStart()
        vm.onAppForeground(hasBluetoothPermissions(this))
    }

    override fun onStop() {
        vm.onAppBackground()
        super.onStop()
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    BAND("Band", Icons.Filled.Home),
    ALARM("Alarm", Icons.Filled.Notifications),
    SLEEP("Sleep", Icons.Filled.DateRange),
    TEST("Test", Icons.Filled.Build),
}

@Composable
private fun NudgeApp(vm: BandViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (Tab.entries[tab]) {
            Tab.BAND -> BandScreen(vm, modifier)
            Tab.ALARM -> AlarmScreen(vm, modifier)
            Tab.SLEEP -> SleepScreen(vm, modifier)
            Tab.TEST -> DebugScreen(vm, modifier)
        }
    }
    StopAlarmPopup(vm)
    AlarmConflictDialog(vm)
}

/**
 * On connect, the app had an alarm saved while disconnected that differs from the band's. Ask
 * instead of overwriting the band (2026-12-11: a stale pending alarm re-rang the same morning).
 */
@Composable
private fun AlarmConflictDialog(vm: BandViewModel) {
    val conflict by vm.alarmConflict.collectAsStateWithLifecycle()
    val c = conflict ?: return
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Which alarm should the band use?") },
        text = {
            Text(
                "The band has ${alarmLabel(c.band)}.\n\nThis phone has an alarm you saved while the band " +
                    "was away, not sent yet: ${alarmLabel(c.app)}.",
            )
        },
        confirmButton = { Button(onClick = { vm.resolveAlarmConflict(useApp = false) }) { Text("Keep the band's") } },
        dismissButton = { TextButton(onClick = { vm.resolveAlarmConflict(useApp = true) }) { Text("Send this phone's") } },
    )
}

private val dayLetters = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun alarmLabel(a: AlarmConfig): String {
    if (!a.enabled) return "the alarm off"
    val days = when (a.days) {
        0, 0x7F -> "every day"
        0x1F -> "weekdays"
        0x60 -> "weekends"
        else -> dayLetters.filterIndexed { i, _ -> a.days and (1 shl i) != 0 }.joinToString(", ")
    }
    return "${formatTime(a.hour, a.minute)}, $days"
}

/**
 * While the alarm is in its wake window or ringing, every tab shows "Stop alarm". It keeps
 * sending Dismiss (connecting first if needed) until the band confirms.
 */
@Composable
private fun StopAlarmPopup(vm: BandViewModel) {
    val connection by vm.connection.collectAsStateWithLifecycle()
    val status by connection.status.collectAsStateWithLifecycle()
    val link by connection.link.collectAsStateWithLifecycle()
    val stopped by vm.stoppedAlarm.collectAsStateWithLifecycle()
    val stopping by vm.stopping.collectAsStateWithLifecycle()
    var alarm by remember { mutableStateOf<Long?>(null) }
    // Re-check on every Status change and every 10 s (the window opens by the clock too).
    LaunchedEffect(status, link, stopped, stopping) {
        while (true) {
            alarm = vm.alarmToStop()
            delay(10_000)
        }
    }
    val key = alarm ?: return
    val ringing = status?.state == BandState.WAKING
    val paused = status?.state == BandState.WAITING_TO_REPEAT
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = {
            Text(
                when {
                    ringing -> "Alarm is going off"
                    paused -> "Alarm paused"
                    else -> "Alarm"
                },
            )
        },
        text = {
            Text(
                when {
                    stopping -> "Stopping the alarm… keep the phone near the band."
                    ringing -> "Tap Stop alarm to stop the band buzzing."
                    paused -> "The band is between buzzes and will buzz again soon. Stop alarm ends it now."
                    else -> "Your wake window is open. Stop alarm stops it now and skips this morning's alarm."
                },
            )
        },
        confirmButton = {
            Button(onClick = { vm.stopAlarm(key) }, enabled = !stopping) { Text("Stop alarm") }
        },
        dismissButton = {
            TextButton(onClick = { vm.hideStopPopup(key) }, enabled = !stopping) { Text("Not now") }
        },
    )
}
