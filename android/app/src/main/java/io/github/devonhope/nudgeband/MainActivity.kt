package io.github.devonhope.nudgeband

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.devonhope.nudgeband.ui.sleepColors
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
        // Light status and navigation bar icons: the app is always dark (night look).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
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
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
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
    // The clock on the popup, so a half-awake glance shows the time too.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(5_000)
        }
    }
    val c = sleepColors()
    val accent = if (ringing) c.wake else c.awake
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlarmPulse(accent, animate = ringing && !stopping)
                Spacer(Modifier.height(18.dp))
                Text(
                    formatTime(nowMs / 1000),
                    style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Light),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        ringing -> "Alarm is going off"
                        paused -> "Alarm paused"
                        else -> "Alarm"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        stopping -> "Stopping the alarm… keep the phone near the band."
                        ringing -> "Tap Stop alarm to stop the band buzzing."
                        paused -> "The band is between buzzes and will buzz again soon. Stop alarm ends it now."
                        else -> "Your wake window is open. Stop alarm stops it now and skips this morning's alarm."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                // Big on purpose: this is pressed half awake.
                Button(
                    onClick = { vm.stopAlarm(key) },
                    enabled = !stopping,
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    shape = RoundedCornerShape(36.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.wake, contentColor = Color(0xFF3A0D0A)),
                ) {
                    if (stopping) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = Color(0xFF3A0D0A))
                        Spacer(Modifier.width(12.dp))
                    }
                    Text("Stop alarm", fontSize = 22.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { vm.hideStopPopup(key) },
                    enabled = !stopping,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Not now", fontSize = 16.sp) }
            }
        }
    }
}

/** Rings around a dot; they breathe while the band is buzzing. */
@Composable
private fun AlarmPulse(color: Color, animate: Boolean) {
    val scale = if (animate) {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(
            initialValue = 0.82f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "pulseScale",
        ).value
    } else {
        1f
    }
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(88.dp).scale(scale).background(color.copy(alpha = 0.14f), CircleShape))
        Box(Modifier.size(48.dp).scale(scale).background(color.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.size(20.dp).background(color, CircleShape))
    }
}
