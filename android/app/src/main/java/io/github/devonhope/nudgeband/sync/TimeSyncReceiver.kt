package io.github.devonhope.nudgeband.sync

import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import io.github.devonhope.nudgeband.protocol.Advertising
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Woken by the background scan when the saved band asks for the time. See [TimeSyncScan]. */
class TimeSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val results: List<ScanResult> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT)
        } ?: return
        val result = results.firstOrNull {
            Advertising.wantsTimeSync(it.scanRecord?.getManufacturerSpecificData(Advertising.COMPANY_ID))
        } ?: return
        // The open app sets the time itself on connect; don't race it for the band's one link.
        if (TimeSyncScan.appConnected || TimeSyncScan.appInForeground) return
        if (!TimeSyncScan.claimAttempt(context)) return
        Log.i("NudgeBand", "band asked for the time: syncing in the background")
        val pending = goAsync()
        scope.launch {
            try {
                // A background broadcast may run up to about a minute; stay well inside it.
                withTimeoutOrNull(30_000) { TimeSyncScan.syncOnce(context.applicationContext, result.device) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

/** Background scans are dropped at reboot and app update: leave it with the system again. */
class TimeSyncBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val address = context.getSharedPreferences("nudgeband", Context.MODE_PRIVATE).getString("band_address", null) ?: return
        val simulated = context.getSharedPreferences("nudgeband", Context.MODE_PRIVATE).getBoolean("use_simulator", true)
        if (simulated || !io.github.devonhope.nudgeband.ui.hasBluetoothPermissions(context)) return
        TimeSyncScan.register(context, address)
    }
}
