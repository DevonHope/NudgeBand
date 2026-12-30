package io.github.devonhope.nudgeband.band

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.NightConfig
import io.github.devonhope.nudgeband.protocol.OneOffAlarm
import io.github.devonhope.nudgeband.protocol.BandName
import io.github.devonhope.nudgeband.protocol.BandStatus
import io.github.devonhope.nudgeband.protocol.ControlCommand
import io.github.devonhope.nudgeband.protocol.ControlResponse
import io.github.devonhope.nudgeband.protocol.ControlResult
import io.github.devonhope.nudgeband.protocol.LogAssembler
import io.github.devonhope.nudgeband.protocol.MotionPacket
import io.github.devonhope.nudgeband.protocol.MotionSample
import io.github.devonhope.nudgeband.protocol.NudgeUuids
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.TimeSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.TimeZone
import java.util.UUID

/**
 * Real Bluetooth LE link to a NudgeBand, following docs/ble-protocol.md.
 *
 * Android allows one GATT operation at a time, so every read/write goes through [op], which holds
 * a mutex and waits for the matching callback.
 *
 * Permissions (BLUETOOTH_SCAN / BLUETOOTH_CONNECT, or location on Android 11 and older) are
 * checked by the UI before any call here.
 */
@SuppressLint("MissingPermission")
/**
 * [background]: used by the background night sync with no screen open. It never pairs or removes
 * a bond (that needs the user), it just gives up.
 */
class BleBandConnection(private val context: Context, private val background: Boolean = false) : BandConnection {
    override val isSimulated = false
    private val _link = MutableStateFlow<LinkState>(LinkState.Disconnected)
    override val link: StateFlow<LinkState> = _link
    private val _found = MutableStateFlow<List<FoundBand>>(emptyList())
    override val found: StateFlow<List<FoundBand>> = _found
    private val _status = MutableStateFlow<BandStatus?>(null)
    override val status: StateFlow<BandStatus?> = _status
    private val _alarm = MutableStateFlow<AlarmConfig?>(null)
    override val alarm: StateFlow<AlarmConfig?> = _alarm
    private val _night = MutableStateFlow<NightConfig?>(null)
    override val night: StateFlow<NightConfig?> = _night
    private val _oneOff = MutableStateFlow<OneOffAlarm?>(null)
    override val oneOff: StateFlow<OneOffAlarm?> = _oneOff
    private val _bandName = MutableStateFlow<String?>(null)
    override val bandName: StateFlow<String?> = _bandName
    private val _motion = MutableSharedFlow<List<MotionSample>>(extraBufferCapacity = 64)
    override val motion: SharedFlow<List<MotionSample>> = _motion
    override val canStreamMotion: Boolean get() = hasCharacteristic(NudgeUuids.MOTION)

    override suspend fun setMotionStream(on: Boolean) {
        if (!hasCharacteristic(NudgeUuids.MOTION)) throw BandException("Update the band's firmware (0.9+) for live motion")
        enableNotify(NudgeUuids.MOTION, indicate = false, on = on)
    }

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter get() = manager?.adapter

    private var gatt: BluetoothGatt? = null
    private val opLock = Mutex()
    /** One connect at a time (auto-reconnect and a tap on Reconnect can race). */
    private val connectLock = Mutex()
    private var pendingOp: CompletableDeferred<Any>? = null
    private var connectWait: CompletableDeferred<Unit>? = null
    private var servicesWait: CompletableDeferred<Unit>? = null
    private var pendingControl: CompletableDeferred<ControlResponse>? = null
    private var assembler: LogAssembler? = null
    private var logDone: CompletableDeferred<Unit>? = null
    private var mtu = 23

    // ---- Scanning ----

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            // The scan filter already matches the NudgeBand service, so a renamed band shows too.
            val name = result.scanRecord?.deviceName ?: result.device.name ?: NudgeUuids.NAME_PREFIX
            val band = FoundBand(name, result.device.address, result.rssi)
            _found.value = (_found.value.filter { it.address != band.address } + band).sortedByDescending { it.rssi }
        }

        override fun onScanFailed(errorCode: Int) {
            _link.value = LinkState.Failed("Bluetooth scan failed (code $errorCode)")
        }
    }

    override fun startScan() {
        val scanner = adapter?.bluetoothLeScanner
        if (adapter?.isEnabled != true || scanner == null) {
            _link.value = LinkState.Failed("Bluetooth is off")
            return
        }
        _found.value = emptyList()
        _link.value = LinkState.Scanning
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(NudgeUuids.SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(filters, settings, scanCallback)
    }

    override fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        if (_link.value == LinkState.Scanning) _link.value = LinkState.Disconnected
    }

    // ---- Connection ----

    override suspend fun connect(band: FoundBand) = connectLock.withLock { connectLocked(band) }

    private suspend fun connectLocked(band: FoundBand) {
        stopScan()
        closeGatt() // never leave an old client registered (phone log 2026-12-09: 8 leaked clients)
        if (adapter?.isEnabled != true) fail("Bluetooth is off")
        _link.value = LinkState.Connecting(band.name)
        connectStartMs = SystemClock.elapsedRealtime()
        // Fastest way to the band first:
        // 1. The phone already holds a link to it (left by a killed app, or the background night
        //    sync is using it). The band doesn't advertise while linked, so a scan can never find
        //    it: join the link instead, which is instant.
        // 2. It's paired: connect straight to it. Android's bond record has the band's address
        //    type, and the connect goes out on the band's next advertisement (at most ~3.3 s with
        //    fw 0.12+), where scanning first costs one more advertisement and a scan start, which
        //    Android limits to 5 per 30 s per app (past that, scans silently find nothing).
        // 3. Not paired yet: find it on air first. A blind connect to an unknown address can wait
        //    forever, because Android may not know its address type (random): "Band did not
        //    answer", 2026-12-09. A scan result carries the right type.
        val linked = linkedDevice(band.address)
        val paired = if (linked == null) bondedDevice(band.address) else null
        var device: BluetoothDevice = linked ?: paired ?: findOnAir(band.address) ?: notFound(band.name)
        // A direct connect to a paired band that isn't advertising waits out its whole timeout,
        // so keep it to about two slow advertising rounds, then look on air.
        var connectTimeout = if (paired != null) DIRECT_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
        Log.i(TAG, "connecting: ${if (linked != null) "already linked" else if (paired != null) "paired, direct" else "found on air"}")
        var clearedBond = false
        var attempt = 0
        while (true) {
            attempt++
            try {
                // One attempt may not hang: a stuck step used to keep "Connecting..." up for 50 s+
                // (v0.9.0-beta.1 test, 2026-12-09). Fail it and start a fresh attempt instead.
                val limit = if (device.bondState == BluetoothDevice.BOND_BONDED) ATTEMPT_TIMEOUT_MS else PAIRING_ATTEMPT_TIMEOUT_MS
                withTimeout(limit) {
                    connectOnce(device, connectTimeout)
                    setUp()
                }
                gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                logStage("ready")
                _link.value = LinkState.Connected(band.name, band.address)
                return
            } catch (e: Exception) {
                closeGatt()
                if (e is CancellationException && e !is TimeoutCancellationException) {
                    _link.value = LinkState.Disconnected // stopped by the app (e.g. auto-reconnect paused)
                    throw e
                }
                val status = (e as? GattStatusException)?.status
                Log.w(TAG, "connect attempt $attempt failed: status=$status bond=${device.bondState} ${e.javaClass.simpleName}: ${e.message}")
                when {
                    // The phone still has a bond the band no longer knows (band erased or
                    // reflashed): drop the phone's side and pair again, once.
                    !background && !clearedBond && device.bondState == BluetoothDevice.BOND_BONDED && isAuthFailure(e) -> {
                        clearedBond = true
                        Log.w(TAG, "stale bond on the phone: removing it and pairing again")
                        if (!removeBond(device)) fail("Forget the band in Android's Bluetooth settings, then connect again")
                        delay(1_500)
                    }
                    // 133 and friends are usually a busy radio or a stale link: try again.
                    attempt < MAX_ATTEMPTS && (
                        status in RETRY_STATUSES || e is TimeoutCancellationException ||
                            ((e as? GattStatusException)?.linkLost == true && status in LINK_RETRY_STATUSES)
                        ) -> {
                        // A timeout already waited long enough; a busy radio (133...) gets a pause.
                        if (e !is TimeoutCancellationException) delay(800L * attempt)
                        // Look again before retrying: the band may have restarted advertising (a
                        // link from a killed app can linger), and a fresh result has the right
                        // address type. Not on air and not linked: say so now, instead of
                        // retrying blind for a minute or more of "Connecting...".
                        device = linkedDevice(band.address) ?: findOnAir(band.address, timeoutMs = 6_000) ?: notFound(band.name)
                        connectTimeout = CONNECT_TIMEOUT_MS
                    }
                    else -> fail(
                        when {
                            e is TimeoutCancellationException -> "Band did not answer"
                            status == 133 -> "Couldn't connect (Bluetooth error 133). Move closer and try again."
                            else -> e.message ?: "Connect failed"
                        },
                    )
                }
            }
        }
    }

    /** The band, if the phone already has a Bluetooth link to it (any app's). */
    private fun linkedDevice(address: String): BluetoothDevice? =
        runCatching { manager?.getConnectedDevices(BluetoothProfile.GATT) }.getOrNull()
            ?.firstOrNull { it.address.equals(address, ignoreCase = true) }

    /** The band, if it's paired with this phone. */
    private fun bondedDevice(address: String): BluetoothDevice? =
        runCatching { adapter?.bondedDevices }.getOrNull()?.firstOrNull { it.address.equals(address, ignoreCase = true) }

    override suspend fun awaitOnAir(address: String) {
        while (true) {
            if (adapter?.isEnabled != true) throw BandException("Bluetooth is off")
            if (linkedDevice(address) != null) return
            // One long scan rather than many short ones (Android's limit, see connectLocked).
            // Android turns a scan into a near-useless background one after 30 min: restart well before.
            if (findOnAir(address, timeoutMs = 10 * 60_000L) != null) return
        }
    }

    private var connectStartMs = 0L

    /** Logs how long since the connect started, to see where the time goes (adb logcat -s NudgeBand). */
    private fun logStage(stage: String) {
        Log.i(TAG, "connect timing: $stage at ${SystemClock.elapsedRealtime() - connectStartMs} ms")
    }

    private fun notFound(name: String): Nothing {
        val message = "Couldn't find $name. Is it nearby and awake? Taking it off the dock and back on wakes it."
        _link.value = LinkState.Failed(message)
        throw BandNotFoundException(message)
    }

    /** Scans up to [timeoutMs] for the band with [address]; null if it isn't advertising. */
    private suspend fun findOnAir(address: String, timeoutMs: Long = 10_000): BluetoothDevice? {
        val scanner = adapter?.bluetoothLeScanner ?: return null
        val found = CompletableDeferred<BluetoothDevice>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (result.device.address.equals(address, ignoreCase = true)) found.complete(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                found.completeExceptionally(BandException("Bluetooth scan failed (code $errorCode)"))
            }
        }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(NudgeUuids.SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        Log.i(TAG, "looking for $address")
        scanner.startScan(filters, settings, cb)
        return try {
            withTimeoutOrNull(timeoutMs) { found.await() }.also { Log.i(TAG, if (it != null) "found on air" else "not advertising") }
        } finally {
            runCatching { scanner.stopScan(cb) }
        }
    }

    private fun fail(message: String): Nothing {
        _link.value = LinkState.Failed(message)
        throw BandException(message)
    }

    /** Connect, pair if needed (one Android prompt), then find the services from a fresh cache. */
    private suspend fun connectOnce(device: BluetoothDevice, connectTimeout: Long) {
        val connected = CompletableDeferred<Unit>()
        connectWait = connected
        try {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw BandException("Bluetooth refused to connect")
            withTimeout(connectTimeout) { connected.await() }
        } finally {
            connectWait = null
        }
        logStage("linked")
        // Short connection interval while setting up: about a dozen reads and writes, each a round
        // trip of one or two intervals (30-50 ms at Android's default, the band asks for latency 4
        // on top). Back to balanced once connected; costs the band only a second or two of radio.
        gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        Log.i(TAG, "connected, bond state ${device.bondState}")
        ensureBonded(device)
        Log.i(TAG, "bonded; discovering services")
        val g = gatt ?: throw BandException("Not connected")
        // Use Android's cache first: the band announces a changed table itself (Service Changed).
        // Clearing the cache on every connect broke every connect after the first one in a band
        // boot ("This device is not a NudgeBand", 2026-12-09: the bonded band, with GATT caching,
        // and a forced rediscovery disagreed). Only clear it if the service is missing.
        // Android can answer discoverServices() at once with an empty table ("No server cache
        // available", phone log 2026-12-09) and finish the real lookup ~2 s later. So an empty
        // answer is not the end: keep waiting for the real one before trying again.
        for (attempt in 1..DISCOVERY_ATTEMPTS) {
            delay(if (attempt == 1) 300L else 1_000L * attempt)
            val services = CompletableDeferred<Unit>()
            servicesWait = services
            try {
                if (!g.discoverServices()) throw BandException("Bluetooth refused to look up services")
                withTimeout(8_000) { services.await() }
                logStage("services found")
                return
            } catch (e: NotNudgeBandException) {
                Log.w(TAG, "discovery $attempt: no NudgeBand service yet (${g.services.size} services); waiting")
                if (waitForLateServices(g)) return
                if (attempt == DISCOVERY_ATTEMPTS) throw BandException("This device is not a NudgeBand")
                Log.w(TAG, "still no NudgeBand service; clearing the cache")
                refreshCache(g)
            } finally {
                servicesWait = null
            }
        }
    }

    /** After an early empty answer, Android often finishes the real discovery a moment later. */
    private suspend fun waitForLateServices(g: BluetoothGatt): Boolean {
        val late = CompletableDeferred<Unit>()
        servicesWait = late
        val ok = withTimeoutOrNull(LATE_DISCOVERY_MS) {
            try {
                late.await()
                true
            } catch (e: NotNudgeBandException) {
                false
            }
        } == true
        return ok || g.getService(NudgeUuids.SERVICE) != null
    }

    /**
     * The band asks for encryption as soon as it connects. Wait here for that pairing (or start it)
     * so the app never writes before it's done, which is what caused a second pairing prompt.
     */
    private suspend fun ensureBonded(device: BluetoothDevice) {
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        val result = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                @Suppress("DEPRECATION")
                val d: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (d?.address != device.address) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                    BluetoothDevice.BOND_BONDED -> result.complete(true)
                    BluetoothDevice.BOND_NONE -> result.complete(false)
                }
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED,
        )
        try {
            if (device.bondState == BluetoothDevice.BOND_BONDED) return
            if (device.bondState == BluetoothDevice.BOND_NONE) device.createBond()
            val ok = withTimeout(60_000) { result.await() }
            if (!ok) throw BandException("Pairing was cancelled or failed. Tap the band again to retry.")
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    /**
     * Only a link the band drops for a key problem means the phone's bond is stale. An operation
     * that fails with "insufficient authentication/encryption" can just be racing the encryption
     * of a good bond, so removing the bond then (as 0.8 did) could break a working pairing.
     */
    private fun isAuthFailure(e: Exception): Boolean {
        val g = e as? GattStatusException ?: return false
        return g.linkLost && g.status in STALE_BOND_LINK_STATUSES
    }

    /** Hidden but long-standing API (BluetoothDevice.removeBond); false if it's not reachable. */
    private fun removeBond(device: BluetoothDevice): Boolean = runCatching {
        device.javaClass.getMethod("removeBond").invoke(device) as Boolean
    }.getOrDefault(false)

    /** Hidden API BluetoothGatt.refresh(): clears Android's cached copy of the band's services. */
    private fun refreshCache(g: BluetoothGatt) {
        runCatching { g.javaClass.getMethod("refresh").invoke(g) }
    }

    /** After services are found: bigger MTU, turn on notifications, set the clock, read state. */
    private suspend fun setUp() {
        val g = gatt ?: throw BandException("Not connected")
        mtu = runCatching { op { g.requestMtu(NudgeUuids.PREFERRED_MTU) } as Int }.getOrDefault(23)
        enableNotify(NudgeUuids.STATUS, indicate = false)
        // Read status (battery, dock) first, so it shows even if a later step fails.
        _status.value = BandStatus.decode(read(NudgeUuids.STATUS))
        enableNotify(NudgeUuids.CONTROL, indicate = true)
        enableNotify(NudgeUuids.LOG, indicate = false)
        val now = System.currentTimeMillis()
        val offset = TimeZone.getDefault().getOffset(now) / 60_000
        write(NudgeUuids.TIME, TimeSync(now / 1000, offset).encode())
        _alarm.value = AlarmConfig.decode(read(NudgeUuids.ALARM))
        _status.value = BandStatus.decode(read(NudgeUuids.STATUS)) // now with the clock set
        // A bonded band restores the motion subscription on reconnect: switch it off until the
        // Test tab asks for it (it costs battery).
        if (hasCharacteristic(NudgeUuids.MOTION)) runCatching { enableNotify(NudgeUuids.MOTION, indicate = false, on = false) }
        // Night settings: firmware 0.10+ only.
        _night.value = if (hasCharacteristic(NudgeUuids.NIGHT)) NightConfig.decode(read(NudgeUuids.NIGHT)) else null
        // One-off alarm: firmware 0.11+ only.
        _oneOff.value = if (hasCharacteristic(NudgeUuids.ONE_OFF)) OneOffAlarm.decode(read(NudgeUuids.ONE_OFF)) else null
        // Name characteristic: firmware 0.7+ only.
        _bandName.value = if (hasCharacteristic(NudgeUuids.NAME)) BandName.decode(read(NudgeUuids.NAME)) else null
    }

    override fun disconnect() {
        closeGatt()
        _link.value = LinkState.Disconnected
    }

    private fun closeGatt() {
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        _status.value = null
        _alarm.value = null
        _night.value = null
        _oneOff.value = null
        _bandName.value = null
        pendingOp?.completeExceptionally(BandException("Disconnected"))
        servicesWait?.completeExceptionally(BandException("Disconnected"))
        pendingControl?.completeExceptionally(BandException("Disconnected"))
        logDone?.completeExceptionally(BandException("Disconnected"))
    }

    override fun close() {
        stopScan()
        disconnect()
    }

    // ---- Commands ----

    override suspend fun writeAlarm(config: AlarmConfig) {
        write(NudgeUuids.ALARM, config.encode())
        // Read it back so "saved" means the band really holds it.
        val back = AlarmConfig.decode(read(NudgeUuids.ALARM))
        _alarm.value = back
        if (back != config) throw BandException("The band didn't keep the alarm. Try saving again.")
        _status.value = BandStatus.decode(read(NudgeUuids.STATUS))
    }

    override suspend fun writeNight(config: NightConfig) {
        if (!hasCharacteristic(NudgeUuids.NIGHT)) throw BandException("Update the band's firmware (0.10+) for night settings")
        write(NudgeUuids.NIGHT, config.encode())
        val back = NightConfig.decode(read(NudgeUuids.NIGHT))
        _night.value = back
        if (back != config) throw BandException("The band didn't keep the night settings. Try saving again.")
        _status.value = BandStatus.decode(read(NudgeUuids.STATUS))
    }

    override suspend fun writeOneOff(alarm: OneOffAlarm) {
        if (!hasCharacteristic(NudgeUuids.ONE_OFF)) throw BandException("Update the band's firmware (0.11+) for one-off alarms")
        write(NudgeUuids.ONE_OFF, alarm.encode())
        val back = OneOffAlarm.decode(read(NudgeUuids.ONE_OFF))
        _oneOff.value = back
        if (!back.sameAs(alarm) && !(back == OneOffAlarm.NONE && !alarm.set)) {
            throw BandException("The band didn't keep the one-off alarm. Try saving again.")
        }
        _status.value = BandStatus.decode(read(NudgeUuids.STATUS))
    }

    override suspend fun writeName(name: String) {
        if (!hasCharacteristic(NudgeUuids.NAME)) throw BandException("Update the band's firmware (0.7+) to rename it")
        write(NudgeUuids.NAME, BandName.encode(name))
        _bandName.value = name.trim()
        aliasUpdated = setAlias(name.trim())
    }

    /** True if Android's Bluetooth settings also show the new name (see [setAlias]). */
    var aliasUpdated = false
        private set

    /**
     * Android keeps its own name for a paired device and doesn't refresh it from the band. On
     * Android 12+ the app may set that name (alias); some phones only allow it for companion apps,
     * so this is best effort and the settings name otherwise updates on the next pairing.
     */
    private fun setAlias(name: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val device = gatt?.device ?: return false
        return runCatching { device.setAlias(name) == BluetoothStatusCodes.SUCCESS }.getOrDefault(false)
    }

    override suspend fun command(cmd: ControlCommand): ControlResult {
        val deferred = CompletableDeferred<ControlResponse>()
        pendingControl = deferred
        try {
            write(NudgeUuids.CONTROL, cmd.encode())
            val response = withTimeout(5_000) { deferred.await() }
            if (response.requestOpcode != cmd.opcode) throw BandException("Band answered a different command")
            return response.result
        } finally {
            pendingControl = null
        }
    }

    override suspend fun downloadLog(fromUtc: Long): SleepLog {
        val asm = LogAssembler()
        val done = CompletableDeferred<Unit>()
        assembler = asm
        logDone = done
        try {
            // fw 0.10+ (has Night settings): ask for the latest night's tuning detail too.
            val flags = if (hasCharacteristic(NudgeUuids.NIGHT)) ControlCommand.LogRead.FLAG_TUNING else 0
            val result = command(ControlCommand.LogRead(fromUtc, flags))
            if (result != ControlResult.OK) throw BandException("Band said: ${result.label}")
            // Up to 7 nights (about 14 KB): seconds at MTU 247, a minute or more at MTU 23. Wait as
            // long as packets keep coming; give up after 15 s with none.
            var seen = -1
            while (withTimeoutOrNull(15_000) { done.await() } == null) {
                if (asm.received == seen) throw BandException("Log download stalled. Tap Sync again.")
                seen = asm.received
            }
            return asm.result()
        } finally {
            assembler = null
            logDone = null
        }
    }

    // ---- GATT plumbing ----

    private fun hasCharacteristic(uuid: UUID) =
        gatt?.getService(NudgeUuids.SERVICE)?.getCharacteristic(uuid) != null

    private fun characteristic(uuid: UUID): BluetoothGattCharacteristic {
        val service = gatt?.getService(NudgeUuids.SERVICE) ?: throw BandException("Not a NudgeBand (service missing)")
        return service.getCharacteristic(uuid) ?: throw BandException("Band firmware is missing $uuid")
    }

    /** Runs one GATT operation and waits for its callback result. */
    private suspend fun op(start: () -> Boolean): Any = opLock.withLock {
        val deferred = CompletableDeferred<Any>()
        pendingOp = deferred
        try {
            if (!start()) throw BandException("Bluetooth refused the request")
            withTimeout(10_000) { deferred.await() }
        } finally {
            pendingOp = null
        }
    }

    private suspend fun read(uuid: UUID): ByteArray {
        val c = characteristic(uuid)
        return op { gatt?.readCharacteristic(c) == true } as ByteArray
    }

    @Suppress("DEPRECATION")
    private suspend fun write(uuid: UUID, value: ByteArray) {
        val c = characteristic(uuid)
        val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        op {
            val g = gatt ?: return@op false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(c, value, type) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = type
                c.value = value
                g.writeCharacteristic(c)
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun enableNotify(uuid: UUID, indicate: Boolean, on: Boolean = true) {
        val c = characteristic(uuid)
        val g = gatt ?: throw BandException("Not connected")
        g.setCharacteristicNotification(c, on)
        val d = c.getDescriptor(NudgeUuids.CCCD) ?: throw BandException("Band firmware has no CCCD on $uuid")
        val value = when {
            !on -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            indicate -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }
        op {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
            } else {
                d.value = value
                g.writeDescriptor(d)
            }
        }
    }

    private fun finishOp(status: Int, result: Any) {
        val p = pendingOp ?: return
        if (status == BluetoothGatt.GATT_SUCCESS) p.complete(result)
        else p.completeExceptionally(GattStatusException(status, gattError(status)))
    }

    private fun gattError(status: Int) = when (status) {
        0x05, 0x0F -> "Band needs pairing (insufficient security)"
        0x0D -> "Band rejected the data length"
        0x13 -> "Band rejected a value as out of range"
        else -> "Bluetooth error $status"
    }

    private fun onValue(uuid: UUID, value: ByteArray) {
        runCatching {
            when (uuid) {
                NudgeUuids.STATUS -> _status.value = BandStatus.decode(value)
                NudgeUuids.CONTROL -> pendingControl?.complete(ControlResponse.decode(value))
                NudgeUuids.MOTION -> _motion.tryEmit(MotionPacket.decode(value))
                NudgeUuids.LOG -> {
                    val asm = assembler ?: return
                    if (asm.add(value)) logDone?.complete(Unit)
                }
            }
        }.onFailure { e ->
            if (uuid == NudgeUuids.LOG) logDone?.completeExceptionally(e)
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            Log.i(TAG, "connection state $newState, status $status")
            if (g !== gatt && !(gatt == null && connectWait != null)) {
                // A client from an earlier attempt: close it so Android doesn't keep it registered.
                runCatching { g.close() }
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectWait?.complete(Unit)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                val e = GattStatusException(status, "Connection lost (status $status)", linkLost = true)
                connectWait?.completeExceptionally(e)
                servicesWait?.completeExceptionally(e)
                pendingOp?.completeExceptionally(e)
                if (_link.value is LinkState.Connected) {
                    closeGatt()
                    _link.value = LinkState.Failed("Band disconnected")
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            Log.i(TAG, "services discovered: status $status, ${g.services.size} services")
            if (g !== gatt) return
            if (status == BluetoothGatt.GATT_SUCCESS && g.getService(NudgeUuids.SERVICE) != null) {
                servicesWait?.complete(Unit)
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                servicesWait?.completeExceptionally(GattStatusException(status, "Service lookup failed (status $status)"))
            } else {
                servicesWait?.completeExceptionally(NotNudgeBandException())
            }
        }

        // The band's GATT table changed (new firmware): look the services up again.
        override fun onServiceChanged(g: BluetoothGatt) {
            if (servicesWait == null) g.discoverServices()
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = finishOp(status, mtu)

        override fun onCharacteristicRead(
            g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int,
        ) = finishOp(status, value)

        @Deprecated("Used on Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) finishOp(status, c.value ?: ByteArray(0))
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) =
            finishOp(status, Unit)

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
            finishOp(status, Unit)

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) =
            onValue(c.uuid, value)

        @Deprecated("Used on Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onValue(c.uuid, c.value ?: ByteArray(0))
        }
    }

    private class NotNudgeBandException : BandException("This device is not a NudgeBand")

    private companion object {
        const val TAG = "NudgeBand"
        const val DISCOVERY_ATTEMPTS = 3
        /** How long to wait for the real discovery after an early empty answer. */
        const val LATE_DISCOVERY_MS = 5_000L
        const val MAX_ATTEMPTS = 4
        /** A direct connect to a band seen on air a moment ago takes well under a second. */
        const val CONNECT_TIMEOUT_MS = 10_000L
        /** First direct connect to a paired band: two slow advertising rounds (3.3 s) and a margin. */
        const val DIRECT_CONNECT_TIMEOUT_MS = 7_500L
        /** Whole attempt (connect, discovery, setup), not counting a first pairing. */
        const val ATTEMPT_TIMEOUT_MS = 30_000L
        /** First pairing waits for the user to accept Android's prompt. */
        const val PAIRING_ATTEMPT_TIMEOUT_MS = 90_000L
        /** 133 generic GATT error, 0x08 supervision timeout, 0x3E connection failed to be established,
         *  0x22 LMP response timeout; 0x05 / 0x0F / 137 an operation beat the link's encryption. */
        val RETRY_STATUSES = setOf(133, 0x08, 0x3E, 0x22, 0x05, 0x0F, 137)
        /** The link dropped while connecting: 0x13 band ended it (seen on the first connect after an
         *  app reinstall, 2026-12-09), 0x16 this phone ended it, 0x00 no reason given. */
        val LINK_RETRY_STATUSES = setOf(0x13, 0x16, 0x00)
        /** Link dropped with 0x05 authentication failure, 0x06 PIN or key missing, 0x3D MIC failure. */
        val STALE_BOND_LINK_STATUSES = setOf(0x05, 0x06, 0x3D)
    }
}
