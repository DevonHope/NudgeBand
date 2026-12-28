package io.github.devonhope.nudgeband.sync

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import io.github.devonhope.nudgeband.protocol.Advertising
import io.github.devonhope.nudgeband.protocol.NudgeUuids
import io.github.devonhope.nudgeband.protocol.TimeSync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.util.TimeZone

/**
 * Keeps the band's clock right without the app open (fw 0.9+).
 *
 * The band can't call the phone (it is the Bluetooth peripheral), so it asks: when its clock is
 * unset, or in the evening before the night if the clock is 12 h old (fw 0.12+; every 6 hours
 * before), it sets a "time sync wanted" flag in its advertising. The app leaves a
 * background scan with the system (BluetoothLeScanner with a PendingIntent, no Google services)
 * that matches only the saved band with that flag set. When it matches, [TimeSyncReceiver] wakes,
 * connects for a second or two, writes the time and disconnects. The band clears the flag.
 */
object TimeSyncScan {
    private const val TAG = "NudgeBand"
    private const val REQUEST = 7001
    private const val PREFS = "time_sync"
    private const val KEY_LAST = "last_sync_ms"
    private const val KEY_LAST_TRY = "last_try_ms"

    /** At most one background attempt in this window, so a band that can't be reached isn't hammered. */
    private const val MIN_TRY_GAP_MS = 10 * 60 * 1000L

    @Volatile
    var appConnected = false

    /** The app is on screen: it connects (and sets the time) itself, so the background sync
     *  must not race it for the band's one connection. */
    @Volatile
    var appInForeground = false

    /** A Bluetooth firmware update owns the band's connection: stay away. */
    @Volatile
    var bandUpdating = false

    /** Downloads in the background: at most one at a time. */
    private val nightSyncBusy = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, TimeSyncReceiver::class.java).setPackage(context.packageName)
        // Mutable: the system adds the scan results to it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, REQUEST, intent, flags)
    }

    /** Leave the background scan with the system for the band at [address]. Safe to call often. */
    @SuppressLint("MissingPermission")
    fun register(context: Context, address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return // PendingIntent scans: Android 8+
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        // Either flag wakes the app: "set my clock" or (fw 0.10) "a new night is saved".
        val filters = listOf(
            Advertising.TIME_SYNC_FILTER_DATA to Advertising.TIME_SYNC_FILTER_MASK,
            Advertising.LOG_READY_FILTER_DATA to Advertising.LOG_READY_FILTER_MASK,
        ).map { (data, mask) ->
            ScanFilter.Builder().setDeviceAddress(address).setManufacturerData(Advertising.COMPANY_ID, data, mask).build()
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        runCatching {
            scanner.stopScan(pendingIntent(context))
            val err = scanner.startScan(filters, settings, pendingIntent(context))
            Log.i(TAG, "background time-sync scan for $address: ${if (err == 0) "on" else "error $err"}")
        }.onFailure { Log.w(TAG, "background time-sync scan failed: ${it.message}") }
    }

    @SuppressLint("MissingPermission")
    fun unregister(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        runCatching { scanner.stopScan(pendingIntent(context)) }
    }

    fun lastSyncMs(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0)

    internal fun markSynced(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    /** True if a background attempt may start now (and records it). */
    internal fun claimAttempt(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - p.getLong(KEY_LAST_TRY, 0) < MIN_TRY_GAP_MS) return false
        p.edit().putLong(KEY_LAST_TRY, now).apply()
        return true
    }

    /**
     * Connect to the bonded band, write the time, disconnect. Never pairs: a band that isn't
     * bonded is left alone (pairing needs the user, in the app).
     */
    @SuppressLint("MissingPermission")
    suspend fun syncOnce(context: Context, device: BluetoothDevice): Boolean {
        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            Log.i(TAG, "time sync: band not paired with this phone, skipping")
            return false
        }
        val connected = CompletableDeferred<Unit>()
        val discovered = CompletableDeferred<Unit>()
        val written = CompletableDeferred<Unit>()
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    connected.complete(Unit)
                } else {
                    val e = IllegalStateException("link lost (status $status)")
                    connected.completeExceptionally(e)
                    discovered.completeExceptionally(e)
                    written.completeExceptionally(e)
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                // Android may answer early with an empty table; wait for the real one.
                if (status == BluetoothGatt.GATT_SUCCESS && g.getService(NudgeUuids.SERVICE) != null) discovered.complete(Unit)
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) written.complete(Unit)
                else written.completeExceptionally(IllegalStateException("write failed (status $status)"))
            }
        }
        val gatt = device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE) ?: return false
        return try {
            withTimeout(20_000) {
                connected.await()
                delay(300)
                gatt.discoverServices()
                discovered.await()
                val c = gatt.getService(NudgeUuids.SERVICE)?.getCharacteristic(NudgeUuids.TIME)
                    ?: error("no Time characteristic")
                val now = System.currentTimeMillis()
                val value = TimeSync(now / 1000, TimeZone.getDefault().getOffset(now) / 60_000).encode()
                // The write needs the encrypted link; Android encrypts with the bond first.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(c, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                } else {
                    @Suppress("DEPRECATION")
                    c.value = value
                    c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(c)
                }
                written.await()
            }
            markSynced(context)
            Log.i(TAG, "time sync: band clock set in the background")
            true
        } catch (e: Exception) {
            Log.w(TAG, "time sync failed: ${e.message}")
            false
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    /**
     * The band saved a night (advertising flag bit 1): connect with no screen open, set the
     * clock, download every saved night into the phone's store and rebuild the sleep profile.
     * Reading the log clears the band's flag. Never pairs.
     */
    @SuppressLint("MissingPermission")
    suspend fun syncNights(context: Context, device: BluetoothDevice): Boolean {
        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            Log.i(TAG, "night sync: band not paired with this phone, skipping")
            return false
        }
        if (!nightSyncBusy.compareAndSet(false, true)) return false
        val band = io.github.devonhope.nudgeband.band.BleBandConnection(context, background = true)
        return try {
            band.connect(io.github.devonhope.nudgeband.band.FoundBand("NudgeBand", device.address, 0))
            markSynced(context) // connecting set the clock too
            val new = io.github.devonhope.nudgeband.data.SleepData.get(context).downloadFrom(band)
            Log.i(TAG, "night sync: done in the background, $new new epochs")
            true
        } catch (e: Exception) {
            Log.w(TAG, "night sync failed: ${e.message}")
            false
        } finally {
            band.close()
            nightSyncBusy.set(false)
        }
    }
}
