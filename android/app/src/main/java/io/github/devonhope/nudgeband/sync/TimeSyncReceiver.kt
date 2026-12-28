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
        fun data(r: ScanResult) = r.scanRecord?.getManufacturerSpecificData(Advertising.COMPANY_ID)
        val nights = results.firstOrNull { Advertising.wantsLogSync(data(it)) }
        val result = nights ?: results.firstOrNull { Advertising.wantsTimeSync(data(it)) } ?: return
        // The open app sets the time and downloads nights itself while connected.
        if (TimeSyncScan.appConnected || TimeSyncScan.appInForeground || TimeSyncScan.bandUpdating) return
        if (!TimeSyncScan.claimAttempt(context)) return
        Log.i("NudgeBand", if (nights != null) "band saved a night: downloading in the background" else "band asked for the time: syncing in the background")
        val pending = goAsync()
        scope.launch {
            try {
                // A background broadcast may run up to about a minute; stay well inside it.
                if (nights != null) {
                    withTimeoutOrNull(50_000) { TimeSyncScan.syncNights(context.applicationContext, result.device) }
                } else {
                    withTimeoutOrNull(30_000) { TimeSyncScan.syncOnce(context.applicationContext, result.device) }
                }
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
