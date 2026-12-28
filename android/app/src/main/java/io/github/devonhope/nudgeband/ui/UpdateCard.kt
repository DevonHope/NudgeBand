package io.github.devonhope.nudgeband.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.devonhope.nudgeband.BandViewModel
import io.github.devonhope.nudgeband.update.AppUpdater
import io.github.devonhope.nudgeband.update.AppUpdater.State

/** Shown at the top of the Band tab while an update is available, downloading or ready. */
@Composable
fun UpdateBanner(vm: BandViewModel) {
    val state by vm.updater.state.collectAsStateWithLifecycle()
    val s = state
    val release = when (s) {
        is State.Available -> s.release
        is State.Downloading -> s.release
        is State.ReadyToInstall -> s.release
        else -> return
    }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("App update", sleepColors().better, dot = true)
            Text(release.tag, style = MaterialTheme.typography.titleLarge)
            Text(
                "You have ${vm.updater.currentVersion}." + if (release.preRelease) " This is a test (pre-release) build." else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val context = LocalContext.current
            when (s) {
                is State.Available -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.downloadUpdate(release) }) { Text("Download") }
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)))
                    }) { Text("What's new") }
                    TextButton(onClick = vm.updater::dismiss) { Text("Later") }
                }
                is State.Downloading -> {
                    LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading... ${s.percent} %", style = MaterialTheme.typography.bodySmall)
                }
                is State.ReadyToInstall -> {
                    Button(onClick = { vm.installAppUpdate(s.apk) }) { Text("Install") }
                    Text(
                        "If Android asks, allow NudgeBand to install apps, then tap Install again.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                else -> Unit
            }
        }
    }
}

/** Version line, manual check, and the pre-release setting, at the bottom of the Band tab. */
@Composable
fun AppVersionCard(vm: BandViewModel) {
    val state by vm.updater.state.collectAsStateWithLifecycle()
    var pre by remember { mutableStateOf(vm.updater.includePreReleases) }
    val context = LocalContext.current
    PageCard {
        SectionTitle("App", note = vm.updater.currentVersion)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (val st = state) {
                    is State.Checking -> "Checking..."
                    is State.UpToDate -> "You have the newest version."
                    is State.Failed -> st.message
                    else -> "Updates come from the project's releases."
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state is State.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            TextButton(onClick = vm::checkForUpdates, enabled = state !is State.Checking && state !is State.Downloading) {
                Text("Check for updates")
            }
        }
        RowDivider()
        SwitchRow("Include test builds", checked = pre, onCheckedChange = {
            pre = it
            vm.updater.includePreReleases = it
        })
        RowDivider()
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdater.RELEASES_PAGE)))
        }) { Text("All releases") }
    }
}
