package io.github.devonhope.nudgeband

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.devonhope.nudgeband.band.BandConnection
import io.github.devonhope.nudgeband.band.BleBandConnection
import io.github.devonhope.nudgeband.band.FoundBand
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.band.SimulatedBandConnection
import io.github.devonhope.nudgeband.data.SleepData
import io.github.devonhope.nudgeband.data.SleepStore
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.AlarmStop
import io.github.devonhope.nudgeband.protocol.AlarmSyncAction
import io.github.devonhope.nudgeband.protocol.decideAlarmSync
import io.github.devonhope.nudgeband.protocol.ControlCommand
import io.github.devonhope.nudgeband.protocol.ControlResult
import io.github.devonhope.nudgeband.protocol.MotionSample
import io.github.devonhope.nudgeband.protocol.NightConfig
import io.github.devonhope.nudgeband.protocol.NightSyncAction
import io.github.devonhope.nudgeband.protocol.OneOffAlarm
import io.github.devonhope.nudgeband.protocol.OneOffSyncAction
import io.github.devonhope.nudgeband.protocol.decideOneOffSync
import io.github.devonhope.nudgeband.protocol.decideNightSync
import io.github.devonhope.nudgeband.protocol.BandState
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.SleepProfile
import io.github.devonhope.nudgeband.sync.TimeSyncScan
import io.github.devonhope.nudgeband.ui.formatMinutes
import io.github.devonhope.nudgeband.ui.formatTime
import io.github.devonhope.nudgeband.band.BandException
import io.github.devonhope.nudgeband.band.BandNotFoundException
import io.github.devonhope.nudgeband.update.AppUpdater
import io.github.devonhope.nudgeband.update.BandUpdater
import io.github.devonhope.nudgeband.update.FirmwareVersion
import io.github.devonhope.nudgeband.update.ReleaseInfo
import io.github.devonhope.nudgeband.update.pickFirmware
import io.github.devonhope.nudgeband.update.updateBlock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

class BandViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("nudgeband", Context.MODE_PRIVATE)
    /** Stored nights and profile of the band in use (real, or the simulator's own copy). */
    private val sleepData: SleepData get() = SleepData.forConnection(getApplication(), _connection.value)
    private val simulated = SimulatedBandConnection()
    private val ble by lazy { BleBandConnection(app) }

    private val _useSimulator = MutableStateFlow(prefs.getBoolean(KEY_SIMULATOR, true))
    val useSimulator: StateFlow<Boolean> = _useSimulator

    private val _connection = MutableStateFlow<BandConnection>(if (_useSimulator.value) simulated else ble)
    val connection: StateFlow<BandConnection> = _connection

    /** One-line messages for a snackbar. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    @OptIn(ExperimentalCoroutinesApi::class)
    val history: StateFlow<SleepLog> = _connection
        .flatMapLatest { SleepData.forConnection(app, it).history }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList()))
    /** Learned from every stored night (null until there is one). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val profile: StateFlow<SleepProfile?> = _connection
        .flatMapLatest { SleepData.forConnection(app, it).profile }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val savedBandName: String? get() = prefs.getString(KEY_NAME, null)
    val savedBandAddress: String? get() = prefs.getString(KEY_ADDRESS, null)

    /** App updates from the project's GitHub releases. */
    val updater = AppUpdater(app)

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                SleepData.get(app, simulated = false).load()
                SleepData.get(app, simulated = true).load()
            }
        }
        // The band saves a night 1 h after the alarm (leaves DONE): fetch it while connected.
        viewModelScope.launch {
            _connection.collectLatest { c ->
                var last: BandState? = null
                c.status.collect { st ->
                    val now = st?.state
                    if (last == BandState.DONE && now != null && now != BandState.DONE) autoSyncLog()
                    last = now
                }
            }
        }
        viewModelScope.launch { updater.autoCheck() }
    }

    fun checkForUpdates() {
        viewModelScope.launch { updater.check() }
    }

    fun downloadUpdate(release: ReleaseInfo) {
        viewModelScope.launch { updater.download(release) }
    }

    fun setUseSimulator(on: Boolean) {
        if (on == _useSimulator.value) return
        stopMotion()
        if (on) TimeSyncScan.unregister(getApplication())
        _connection.value.close()
        _useSimulator.value = on
        prefs.edit().putBoolean(KEY_SIMULATOR, on).apply()
        _connection.value = if (on) simulated else ble
        if (!on) startAutoReconnect()
    }

    val simulator: SimulatedBandConnection? get() = _connection.value as? SimulatedBandConnection

    fun startScan() = _connection.value.startScan()
    fun stopScan() = _connection.value.stopScan()

    fun connect(band: FoundBand) {
        userDisconnected = false
        stopAutoReconnect()
        run(null) { connectAndSync(band) }
    }

    private suspend fun connectAndSync(band: FoundBand) {
        val started = android.os.SystemClock.elapsedRealtime()
        _connection.value.connect(band)
        val took = (android.os.SystemClock.elapsedRealtime() - started) / 100 / 10.0
        if (!_connection.value.isSimulated) {
            // Every scan start counts against Android's 5 per 30 s: re-register only for a new band
            // (the app already does it each time it comes on screen).
            val newBand = band.address != savedBandAddress
            prefs.edit().putString(KEY_NAME, band.name).putString(KEY_ADDRESS, band.address).apply()
            if (newBand) TimeSyncScan.register(getApplication(), band.address)
        }
        _message.value = "Connected to ${band.name} in $took s" + syncAlarm() + syncNight() + syncOneOff()
        autoSyncLog()
    }

    private var logSyncJob: Job? = null

    /**
     * Quietly downloads the band's saved nights (on every connect, and when the band saves a new
     * one) so the phone keeps every night and the profile stays current without tapping Sync.
     */
    private fun autoSyncLog() {
        if (logSyncJob?.isActive == true || _stopping.value) return
        logSyncJob = viewModelScope.launch {
            delay(1_500) // let the connect's own reads and writes finish
            val c = _connection.value
            if (c.link.value !is LinkState.Connected || _stopping.value) return@launch
            runCatching { withContext(Dispatchers.IO) { SleepData.forConnection(getApplication(), c).downloadFrom(c) } }
                .onSuccess { new -> if (new > 0) _message.value = "Saved ${formatHours(new)} of sleep from the band" }
                .onFailure { Log.w(TAG, "automatic night sync failed: ${it.message}") }
        }
    }

    private fun formatHours(epochs: Int): String = formatMinutes(epochs * SleepStore.EPOCH_SECONDS / 60)

    // ---- Auto-reconnect to the saved band ----

    /** Set by Disconnect; cleared by a connect the user starts. No auto-reconnect while set. */
    private var userDisconnected = false
    private var foreground = false
    private var autoJob: Job? = null

    private val _autoReconnecting = MutableStateFlow(false)
    /** True while the app is quietly trying to reach the saved band. */
    val autoReconnecting: StateFlow<Boolean> = _autoReconnecting

    /** App opened or came back to the screen: reconnect to the saved band if we can. */
    fun onAppForeground(hasPermissions: Boolean) {
        foreground = true
        TimeSyncScan.appInForeground = true
        if (!hasPermissions) return
        if (!_useSimulator.value) savedBandAddress?.let { TimeSyncScan.register(getApplication(), it) }
        if (bleLinkWatch == null) {
            bleLinkWatch = viewModelScope.launch {
                ble.link.collect { TimeSyncScan.appConnected = it is LinkState.Connected }
            }
        }
        if (linkWatch == null) {
            // The band dropped while the app is open: start trying again in the background.
            linkWatch = viewModelScope.launch {
                _connection.collectLatest { c ->
                    c.link.collect { link -> if (link is LinkState.Failed && foreground) startAutoReconnect() }
                }
            }
        }
        startAutoReconnect()
    }
    private var linkWatch: Job? = null
    private var bleLinkWatch: Job? = null

    /** When the band last had its clock set by the background sync (0 = never). */
    fun lastBackgroundTimeSync(): Long = TimeSyncScan.lastSyncMs(getApplication())

    fun onAppBackground() {
        foreground = false
        TimeSyncScan.appInForeground = false
        stopAutoReconnect()
    }

    private fun startAutoReconnect() {
        val c = _connection.value
        val address = savedBandAddress
        if (c.isSimulated || address == null || userDisconnected || !foreground || bandUpdating) return
        if (System.currentTimeMillis() < installingUntilMs) return
        if (autoJob?.isActive == true) return
        if (c.link.value is LinkState.Connected || c.link.value is LinkState.Connecting || c.link.value == LinkState.Scanning) return
        autoJob = viewModelScope.launch {
            _autoReconnecting.value = true
            try {
                var wait = 3_000L
                while (isActive && foreground && !userDisconnected && !bandUpdating) {
                    val link = _connection.value.link.value
                    if (link is LinkState.Connected) break
                    if (link !is LinkState.Connecting && link != LinkState.Scanning) {
                        Log.i(TAG, "auto-reconnect to saved band")
                        val result = runCatching { connectAndSync(FoundBand(savedBandName ?: "NudgeBand", address, 0)) }
                            .onFailure { Log.w(TAG, "auto-reconnect failed: ${it.message}") }
                        if (result.isSuccess) break
                        // Not advertising: wait for its next advertisement (one scan, no timer)
                        // and connect at once, instead of looking again in 3, 6, ... 30 s.
                        if (result.exceptionOrNull() is BandNotFoundException) {
                            val seen = runCatching { _connection.value.awaitOnAir(address) }
                                .onFailure { if (it is CancellationException) throw it }
                                .isSuccess
                            if (seen) { wait = 3_000L; continue }
                        }
                    }
                    delay(wait)
                    wait = (wait * 2).coerceAtMost(30_000L) // 3, 6, 12, 24, 30 s...
                }
            } finally {
                _autoReconnecting.value = false
            }
        }
    }

    private fun stopAutoReconnect() {
        autoJob?.cancel()
        autoJob = null
    }

    /** The app's copy of the alarm (kept across restarts); null until one was saved or synced. */
    private val _savedAlarm = MutableStateFlow(loadSavedAlarm())
    val savedAlarm: StateFlow<AlarmConfig?> = _savedAlarm

    private fun loadSavedAlarm(): AlarmConfig? = prefs.getString(KEY_ALARM, null)?.let { hex ->
        runCatching { AlarmConfig.decode(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }.getOrNull()
    }

    private fun storeAlarm(config: AlarmConfig, changedInApp: Boolean) {
        val hex = config.encode().joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_ALARM, hex).putBoolean(KEY_ALARM_PENDING, changedInApp).apply()
        _savedAlarm.value = config
    }

    /**
     * On connect: the band's alarm wins, unless the user changed it in the app since the last sync
     * or the band only has its default (see decideAlarmSync). Returns a note for the message.
     */
    private suspend fun syncAlarm(): String {
        val c = _connection.value
        val action = decideAlarmSync(
            app = _savedAlarm.value,
            appChangedSinceSync = prefs.getBoolean(KEY_ALARM_PENDING, false),
            band = c.alarm.value,
            bandHasSavedAlarm = c.status.value?.alarmSaved ?: true,
        )
        return when (action) {
            is AlarmSyncAction.UseBand -> {
                val changed = _savedAlarm.value != null && _savedAlarm.value != action.alarm
                storeAlarm(action.alarm, changedInApp = false)
                if (changed) ". Using the alarm set on the band." else ""
            }
            is AlarmSyncAction.SendToBand -> try {
                c.writeAlarm(action.alarm)
                storeAlarm(action.alarm, changedInApp = false)
                ". Sent your alarm to the band."
            } catch (e: Exception) {
                ". Couldn't send your alarm: ${e.message ?: e.javaClass.simpleName}"
            }
            is AlarmSyncAction.Ask -> {
                // Leave the band as it is until the user picks (the dialog in MainActivity).
                _alarmConflict.value = AlarmConflict(app = action.app, band = action.band)
                ""
            }
            AlarmSyncAction.None -> ""
        }
    }

    /** The app's unsent alarm and the band's differ; the user picks one (null = no question). */
    data class AlarmConflict(val app: AlarmConfig, val band: AlarmConfig)
    private val _alarmConflict = MutableStateFlow<AlarmConflict?>(null)
    val alarmConflict: StateFlow<AlarmConflict?> = _alarmConflict

    /** Answer to [alarmConflict]: send the app's alarm to the band, or keep the band's. */
    fun resolveAlarmConflict(useApp: Boolean) = run(null) {
        val conflict = _alarmConflict.value ?: return@run
        _alarmConflict.value = null
        val c = _connection.value
        if (!useApp) {
            storeAlarm(conflict.band, changedInApp = false)
            _message.value = "Keeping the alarm set on the band"
            return@run
        }
        if (c.link.value !is LinkState.Connected) {
            _message.value = "Not connected: your alarm goes to the band next time it connects"
            _alarmConflict.value = conflict
            return@run
        }
        c.writeAlarm(conflict.app)
        storeAlarm(conflict.app, changedInApp = false)
        _message.value = "Sent your alarm to the band"
    }

    // ---- One-off alarm (firmware 0.11+) ----

    /** The app's copy of the one-off alarm; null until one was set or synced. */
    private val _savedOneOff = MutableStateFlow(loadSavedOneOff())
    val savedOneOff: StateFlow<OneOffAlarm?> = _savedOneOff

    private fun loadSavedOneOff(): OneOffAlarm? = prefs.getString(KEY_ONEOFF, null)?.let { hex ->
        runCatching { OneOffAlarm.decode(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }.getOrNull()
    }

    private fun storeOneOff(alarm: OneOffAlarm, changedInApp: Boolean) {
        val bytes = alarm.encode()
        if (alarm.done) bytes[1] = (bytes[1].toInt() or OneOffAlarm.FLAG_DONE).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_ONEOFF, hex).putBoolean(KEY_ONEOFF_PENDING, changedInApp).apply()
        _savedOneOff.value = alarm
    }

    private fun offsetMinutesNow(): Int = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000

    /** On connect: the band's one-off wins unless one was set or cancelled in the app since (decideOneOffSync). */
    private suspend fun syncOneOff(): String {
        val c = _connection.value
        val action = decideOneOffSync(
            app = _savedOneOff.value,
            appChangedSinceSync = prefs.getBoolean(KEY_ONEOFF_PENDING, false),
            band = c.oneOff.value,
            nowUtc = System.currentTimeMillis() / 1000,
            offsetMinutes = offsetMinutesNow(),
        )
        return when (action) {
            is OneOffSyncAction.UseBand -> {
                storeOneOff(action.oneOff, changedInApp = false)
                ""
            }
            is OneOffSyncAction.SendToBand -> try {
                c.writeOneOff(action.oneOff)
                storeOneOff(c.oneOff.value ?: action.oneOff, changedInApp = false)
                if (action.oneOff.set) ". Sent your one-off alarm to the band." else ". Cancelled the one-off alarm on the band."
            } catch (e: Exception) {
                ". Couldn't send your one-off alarm: ${e.message ?: e.javaClass.simpleName}"
            }
            OneOffSyncAction.None -> ""
        }
    }

    /** Sets (or with [OneOffAlarm.NONE], cancels) the one-off alarm: in the app, and on the band if connected. */
    fun saveOneOff(alarm: OneOffAlarm) = run(null) {
        storeOneOff(alarm, changedInApp = true)
        val c = _connection.value
        if (c.link.value !is LinkState.Connected) {
            _message.value = if (alarm.set) "One-off alarm saved. It goes to the band next time it connects."
            else "One-off alarm cancelled. The band hears about it next time it connects."
            return@run
        }
        if (c.oneOff.value == null) {
            _message.value = "One-off alarms need band firmware 0.11 or newer"
            return@run
        }
        c.writeOneOff(alarm)
        storeOneOff(c.oneOff.value ?: alarm, changedInApp = false)
        _message.value = if (alarm.set) "One-off alarm set on the band" else "One-off alarm cancelled"
    }

    /** The app's copy of the night settings; null until saved or synced. */
    private val _savedNight = MutableStateFlow(loadSavedNight())
    val savedNight: StateFlow<NightConfig?> = _savedNight

    private fun loadSavedNight(): NightConfig? = prefs.getString(KEY_NIGHT, null)?.let { hex ->
        runCatching { NightConfig.decode(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }.getOrNull()
    }

    private fun storeNight(config: NightConfig, changedInApp: Boolean) {
        val hex = config.encode().joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_NIGHT, hex).putBoolean(KEY_NIGHT_PENDING, changedInApp).apply()
        _savedNight.value = config
    }

    /** Same rule as the alarm (decideNightSync). Bands before firmware 0.10 have no night settings. */
    private suspend fun syncNight(): String {
        val c = _connection.value
        val action = decideNightSync(
            app = _savedNight.value,
            appChangedSinceSync = prefs.getBoolean(KEY_NIGHT_PENDING, false),
            band = c.night.value,
            bandHasSavedNight = c.status.value?.nightSaved ?: true,
        )
        return when (action) {
            is NightSyncAction.UseBand -> {
                storeNight(action.night, changedInApp = false)
                ""
            }
            is NightSyncAction.SendToBand -> try {
                c.writeNight(action.night)
                storeNight(action.night, changedInApp = false)
                ""
            } catch (e: Exception) {
                ". Couldn't send your night settings: ${e.message ?: e.javaClass.simpleName}"
            }
            NightSyncAction.None -> ""
        }
    }

    fun reconnectSaved() {
        val address = savedBandAddress ?: return
        connect(FoundBand(savedBandName ?: "NudgeBand", address, 0))
    }

    /**
     * Installs a downloaded app update. Lets go of the band cleanly first: Android kills the app
     * to replace it, and a link (or a pending connect) left behind by the killed app can stall the
     * first connect of the new one (v0.13.1-beta.1 update, 2026-12-28: "Connecting..." for 50 s+,
     * fixed by a force-stop). Auto-reconnect waits 2 minutes, so Android's install prompt
     * (which pauses the app) doesn't bring the link back.
     */
    fun installAppUpdate(apk: java.io.File) {
        installingUntilMs = System.currentTimeMillis() + 120_000
        stopAutoReconnect()
        if (!_connection.value.isSimulated) _connection.value.disconnect()
        if (!updater.install(apk)) { // sent to Android's "install unknown apps" setting instead
            installingUntilMs = 0
            startAutoReconnect()
        }
    }
    @Volatile private var installingUntilMs = 0L

    fun disconnect() {
        userDisconnected = true
        stopAutoReconnect()
        _connection.value.disconnect()
    }

    /** Renames the connected band; the band keeps the name and advertises it. */
    fun renameBand(name: String) = run(null) {
        val c = _connection.value
        c.writeName(name)
        if (!c.isSimulated) prefs.edit().putString(KEY_NAME, name.trim()).apply()
        val alias = (c as? BleBandConnection)?.aliasUpdated ?: true
        _message.value = "Band renamed to ${name.trim()}" +
            if (alias) "" else ". Android's Bluetooth settings keep the old name until the band is paired again."
    }

    /**
     * Saves the alarm and the night settings in the app, then on the band if connected; otherwise
     * they go on the next connect. [night] is skipped on a band without night settings (fw < 0.10).
     */
    fun saveAlarm(config: AlarmConfig, night: NightConfig? = null) = run(null) {
        storeAlarm(config, changedInApp = true)
        if (night != null) storeNight(night, changedInApp = true)
        val c = _connection.value
        if (c.link.value !is LinkState.Connected) {
            _message.value = "Alarm saved. It goes to the band next time it connects."
            return@run
        }
        val before = c.alarm.value
        c.writeAlarm(config)
        storeAlarm(config, changedInApp = false)
        var note = oneOffForLaterToday(c, before, config)
        if (night != null) {
            if (c.night.value == null) {
                note = ". Night settings need band firmware 0.10 or newer."
            } else {
                if (c.night.value != night) c.writeNight(night)
                storeNight(night, changedInApp = false)
            }
        }
        _message.value = "Saved on the band$note"
    }

    /**
     * After a wake (band DONE) the band won't ring the regular alarm again that day. When the
     * user moves the regular time to later today, ask (don't assume) whether it should also ring
     * today; only "yes" writes a one-off, dated today, so it is gone tomorrow either way.
     */
    data class RingTodayQuestion(val hour: Int, val minute: Int, val smartWake: Boolean)

    private val _ringToday = MutableStateFlow<RingTodayQuestion?>(null)
    val ringToday: StateFlow<RingTodayQuestion?> = _ringToday

    private fun oneOffForLaterToday(c: BandConnection, before: AlarmConfig?, config: AlarmConfig): String {
        val bandOneOff = c.oneOff.value ?: return ""
        val status = c.status.value ?: return ""
        if (!config.enabled) return ""
        if (before != null && before.hour == config.hour && before.minute == config.minute) return ""
        val now = System.currentTimeMillis() / 1000
        val offset = offsetMinutesNow()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val one = OneOffAlarm(set = true, date = today, hour = config.hour, minute = config.minute, smartWake = config.smartWake)
        if (!config.isOnDay(today.dayOfWeek.value) || !one.pending(now, offset)) return ""
        // Did the band skip today? State 6 "done" only lasts until 1 h after the alarm, so also
        // read the band's own plan (Status is read back right after the alarm write): a next
        // alarm later than today's new time means it already woke the wearer today. Also works
        // after the app was reinstalled and knows nothing about this morning.
        val todayUtc = today.atTime(config.hour, config.minute).atZone(zone).toEpochSecond()
        val skipped = status.state == BandState.DONE ||
            (status.nextAlarmUtc != 0L && status.nextAlarmUtc > todayUtc + 60)
        if (!skipped) return ""
        if (bandOneOff.pending(now, offset)) return ". It rings from the next day on (a one-off alarm is already set)."
        _ringToday.value = RingTodayQuestion(config.hour, config.minute, config.smartWake)
        return ". It rings from the next day on."
    }

    /** Answer to [ringToday]: yes sets a one-off for today at that time. */
    fun answerRingToday(yes: Boolean) {
        val q = _ringToday.value ?: return
        _ringToday.value = null
        if (!yes) return
        run(null) {
            val c = _connection.value
            val one = OneOffAlarm(
                set = true, date = LocalDate.now(ZoneId.systemDefault()),
                hour = q.hour, minute = q.minute, smartWake = q.smartWake,
            )
            c.writeOneOff(one)
            storeOneOff(c.oneOff.value ?: one, changedInApp = false)
            _message.value = "It also rings today at ${formatTime(q.hour, q.minute)} (one-off)."
        }
    }

    fun testBuzz(intensity: Int) = command(ControlCommand.TestBuzz(intensity, 2), "Buzzing for 2 seconds")
    fun identify() = command(ControlCommand.Identify, "Band LED blinking")
    fun dismiss() = command(ControlCommand.Dismiss, "Alarm dismissed")

    // ---- "Stop alarm" popup ----

    private val _stoppedAlarm = MutableStateFlow(prefs.getLong(KEY_STOPPED_ALARM, 0L))
    /** The alarm (UTC) the user already stopped or waved away; no popup for it again. */
    val stoppedAlarm: StateFlow<Long> = _stoppedAlarm
    private val _stopping = MutableStateFlow(false)
    /** True while the app is trying to stop the alarm. */
    val stopping: StateFlow<Boolean> = _stopping
    private var stopJob: Job? = null

    /** The alarm the popup is for right now (UTC), or null for no popup. */
    fun alarmToStop(nowMs: Long = System.currentTimeMillis()): Long? {
        val c = _connection.value
        val status = if (c.link.value is LinkState.Connected) c.status.value else null
        val offset = TimeZone.getDefault().getOffset(nowMs) / 60_000
        val alarm = c.alarm.value ?: _savedAlarm.value
        AlarmStop.finishedAlarm(status, alarm, nowMs / 1000, offset)?.let { done ->
            if (done != _stoppedAlarm.value) hideStopPopup(done)
        }
        val key = AlarmStop.alarmKey(status, alarm, nowMs / 1000, offset)
        return key?.takeIf { it != _stoppedAlarm.value || _stopping.value }
    }

    /** "Not now": hide the popup for this alarm (the band keeps going). */
    fun hideStopPopup(alarmUtc: Long) {
        prefs.edit().putLong(KEY_STOPPED_ALARM, alarmUtc).apply()
        _stoppedAlarm.value = alarmUtc
    }

    /**
     * "Stop alarm": send Dismiss until the band confirms it stopped (Status leaves the window /
     * ringing states), connecting first if needed. Keeps trying for [STOP_TRY_MS].
     */
    fun stopAlarm(alarmUtc: Long) {
        if (stopJob?.isActive == true) return
        stopJob = viewModelScope.launch {
            _stopping.value = true
            stopAutoReconnect() // this loop does its own, faster, connects
            val until = System.currentTimeMillis() + STOP_TRY_MS
            var stopped = false
            var tries = 0
            try {
                while (isActive && System.currentTimeMillis() < until) {
                    val c = _connection.value
                    if (c.link.value !is LinkState.Connected) {
                        val address = savedBandAddress
                        if (c.isSimulated || address == null) break
                        runCatching { connectAndSync(FoundBand(savedBandName ?: "NudgeBand", address, 0)) }
                            .onFailure { Log.w(TAG, "stop alarm: connect failed: ${it.message}") }
                        if (_connection.value.link.value !is LinkState.Connected) { delay(1_000); continue }
                    }
                    tries++
                    val result = runCatching { _connection.value.command(ControlCommand.Dismiss) }
                        .onFailure { Log.w(TAG, "stop alarm: dismiss failed: ${it.message}") }
                        .getOrNull()
                    if (result == ControlResult.OK) {
                        delay(800) // let the band's Status notification arrive
                        val st = _connection.value.status.value
                        if (st == null || !AlarmStop.isActive(st.state)) { stopped = true; break }
                    }
                    delay(1_500)
                }
            } finally {
                _stopping.value = false
                if (stopped) {
                    hideStopPopup(alarmUtc)
                    _message.value = "Alarm stopped"
                } else if (isActive) {
                    _message.value = "Couldn't stop the alarm from the phone ($tries tries). Keep the app open near the band and tap Stop again."
                }
                if (foreground) startAutoReconnect()
            }
        }
    }

    private fun command(cmd: ControlCommand, ok: String) = run(ok) {
        val result = _connection.value.command(cmd)
        if (result != ControlResult.OK) throw IllegalStateException("Band said: ${result.label}")
    }

    // ---- Debug & Test tab ----

    private val _motionSamples = MutableStateFlow<List<MotionSample>>(emptyList())
    /** The last [MOTION_KEEP] accelerometer samples (about 20 s at 12.5 Hz). */
    val motionSamples: StateFlow<List<MotionSample>> = _motionSamples
    private val _motionOn = MutableStateFlow(false)
    val motionOn: StateFlow<Boolean> = _motionOn
    private var motionJob: Job? = null

    /** Live accelerometer: on only while the Test tab shows it, because it costs band battery. */
    fun startMotion() {
        if (motionJob != null) return
        val c = _connection.value
        _motionSamples.value = emptyList()
        motionJob = viewModelScope.launch {
            launch {
                c.motion.collect { batch ->
                    _motionSamples.value = (_motionSamples.value + batch).takeLast(MOTION_KEEP)
                }
            }
            try {
                c.setMotionStream(true)
                _motionOn.value = true
            } catch (e: Exception) {
                _message.value = e.message ?: "Couldn't start live motion"
                stopMotion()
            }
        }
    }

    fun stopMotion() {
        val job = motionJob ?: return
        motionJob = null
        _motionOn.value = false
        job.cancel()
        val c = _connection.value
        if (c.link.value is LinkState.Connected) viewModelScope.launch { runCatching { c.setMotionStream(false) } }
    }

    /** Runs the real alarm (ramp, buzz, repeats) after [delaySeconds]. Dismiss stops it. */
    fun testAlarm(delaySeconds: Int) = command(
        ControlCommand.TestAlarm(delaySeconds),
        if (delaySeconds == 0) "Test alarm starting" else "Test alarm in $delaySeconds s",
    )

    fun syncLog() = run(null) {
        logSyncJob?.join() // an automatic sync may be running
        val c = _connection.value
        val new = withContext(Dispatchers.IO) { SleepData.forConnection(getApplication(), c).downloadFrom(c) }
        _message.value = if (new > 0) "Saved ${formatHours(new)} of new sleep" else "Up to date: no new nights on the band"
    }

    fun simulateNight() = run(null) {
        val sim = simulator ?: return@run
        val wake = sim.simulateNight()
        _message.value = "Simulated a night: woke for \"${wake.reason.label}\". Tap Sync to download it."
    }

    /** Saves every stored night to [uri] (a file the user picked with the system's Save dialog). */
    fun exportSleep(uri: Uri) = run(null) {
        val app = getApplication<Application>()
        val info = mapOf(
            "app_version" to BuildConfig.VERSION_NAME,
            "exported_utc" to (System.currentTimeMillis() / 1000).toString(),
        )
        val nights = withContext(Dispatchers.IO) {
            val out = app.contentResolver.openOutputStream(uri, "w") ?: error("Couldn't open the export file")
            out.use { sleepData.exportTo(it, info) }
        }
        _message.value = "Exported $nights ${if (nights == 1) "night" else "nights"}"
    }

    fun clearHistory() = viewModelScope.launch {
        withContext(Dispatchers.IO) { sleepData.clear() }
    }

    // ---- Band firmware over Bluetooth (docs/firmware-updates.md) ----

    sealed interface BandFirmware {
        data object Idle : BandFirmware
        data object Checking : BandFirmware
        data class UpToDate(val band: FirmwareVersion) : BandFirmware
        data class Available(val release: ReleaseInfo, val version: FirmwareVersion) : BandFirmware
        data class Working(val stage: String, val percent: Int?) : BandFirmware
        data class Done(val version: FirmwareVersion) : BandFirmware
        data class Failed(val message: String) : BandFirmware
    }

    private val bandUpdater by lazy { BandUpdater(app) }
    private val _bandFirmware = MutableStateFlow<BandFirmware>(BandFirmware.Idle)
    val bandFirmware: StateFlow<BandFirmware> = _bandFirmware
    @Volatile private var bandUpdating = false

    private fun nowUtc() = System.currentTimeMillis() / 1000

    /** Is there newer band firmware in the project's releases? */
    fun checkBandFirmware() = viewModelScope.launch {
        if (bandUpdating) return@launch
        val st = _connection.value.status.value ?: run {
            _bandFirmware.value = BandFirmware.Failed("Connect to the band first.")
            return@launch
        }
        _bandFirmware.value = BandFirmware.Checking
        val band = FirmwareVersion.of(st)
        _bandFirmware.value = try {
            val pick = pickFirmware(band, updater.releases(), updater.includePreReleases)
            if (pick != null) BandFirmware.Available(pick.first, pick.second) else BandFirmware.UpToDate(band)
        } catch (e: Exception) {
            BandFirmware.Failed("Couldn't check: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun updateBandFromRelease(release: ReleaseInfo) = bandUpdateJob {
        _bandFirmware.value = BandFirmware.Working("Downloading", null)
        updater.downloadFirmware(release)
    }

    /** A signed .bin picked by the user (test builds from a manual Firmware workflow run). */
    fun updateBandFromFile(uri: Uri) = bandUpdateJob {
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > AppUpdater.MAX_FIRMWARE_BYTES) throw BandException("That file is too large for the band.")
                bytes
            } ?: throw BandException("Couldn't open that file.")
        }
    }

    private fun bandUpdateJob(image: suspend () -> ByteArray) = viewModelScope.launch {
        if (bandUpdating) return@launch
        try {
            runBandUpdate(image())
        } catch (e: Exception) {
            Log.w(TAG, "band update failed", e)
            _bandFirmware.value = BandFirmware.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Upload, trial restart, reconnect, check, confirm. The band keeps its alarm, pairing and
     * nights (they're outside the firmware slots); its clock is carried over the restart, and the
     * reconnect sets it again anyway. If the new firmware doesn't come back healthy it isn't
     * confirmed, and the band is restarted into the old one.
     */
    private suspend fun runBandUpdate(image: ByteArray) {
        val c = _connection.value
        if (c.isSimulated) throw BandException("Turn off the simulated band to update a real one.")
        val address = savedBandAddress ?: throw BandException("Connect to the band first.")
        val before = c.status.value ?: throw BandException("Connect to the band first.")
        val target = FirmwareVersion.fromImage(image)
            ?: throw BandException("That isn't band firmware. Use the .bin file from a release.")
        updateBlock(before, c.alarm.value ?: savedAlarm.value, nowUtc(), target)?.let { throw BandException(it.message) }
        val name = savedBandName ?: "NudgeBand"

        bandUpdating = true
        TimeSyncScan.bandUpdating = true
        stopAutoReconnect()
        stopMotion()
        c.disconnect() // the update library opens its own connection
        try {
            try {
                bandUpdater.upload(address, image) { p -> _bandFirmware.value = BandFirmware.Working(p.stage, p.percent) }
            } catch (e: Exception) {
                if (BandUpdater.refusedByBand(e)) {
                    throw BandException("The band refused the update: it's near the alarm, tracking the night, or its battery is low. Nothing changed.")
                }
                throw BandException("Update stopped: ${e.message ?: e.javaClass.simpleName}. The band keeps its current firmware.")
            }

            _bandFirmware.value = BandFirmware.Working("Waiting for the band to restart", null)
            delay(BandUpdater.SWAP_TIME_MS.toLong())
            var back = false
            for (attempt in 1..RECONNECT_TRIES) {
                back = runCatching { connectAndSync(FoundBand(name, address, 0)) }
                    .onFailure { Log.w(TAG, "reconnect after update ($attempt): ${it.message}") }
                    .isSuccess
                if (back) break
                delay(RECONNECT_GAP_MS)
            }
            val after = _connection.value.status.value
            if (!back || after == null) {
                throw BandException(
                    "The band hasn't come back yet. Bring it close to the phone and open the app; " +
                        "if the new firmware is stuck, the band puts the old one back at its next restart.",
                )
            }
            val running = FirmwareVersion.of(after)
            if (running.major != target.major || running.minor != target.minor) {
                throw BandException("The band went back to $running: the new firmware didn't start properly. Nothing is lost.")
            }
            if (!bandUpdater.runningTrial(address)) {
                throw BandException("The band didn't start the new firmware (it kept $running). Nothing is lost.")
            }
            val healthy = after.timeSet && (!before.alarmSaved || after.alarmSaved)
            if (!healthy) {
                _bandFirmware.value = BandFirmware.Working("Putting the old firmware back", null)
                runCatching { bandUpdater.revert(address) }
                throw BandException("The new firmware came back without its clock or alarm, so it was not kept. Reconnect and check the alarm.")
            }
            _bandFirmware.value = BandFirmware.Working("Keeping the new firmware", null)
            bandUpdater.confirm(address)
            _bandFirmware.value = BandFirmware.Done(target)
        } finally {
            bandUpdating = false
            TimeSyncScan.bandUpdating = false
            if (_connection.value.link.value !is LinkState.Connected) startAutoReconnect()
        }
    }

    fun messageShown() {
        _message.value = null
    }

    private fun run(ok: String?, block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true
        try {
            block()
            if (ok != null) _message.value = ok
        } catch (e: Exception) {
            _message.value = e.message ?: e.javaClass.simpleName
        } finally {
            _busy.value = false
        }
    }

    override fun onCleared() {
        simulated.close()
        if (!_useSimulator.value) ble.close()
    }

    companion object {
        private const val TAG = "NudgeBand"
        private const val MOTION_KEEP = 250
        private const val KEY_SIMULATOR = "use_simulator"
        private const val KEY_NAME = "band_name"
        private const val KEY_ADDRESS = "band_address"
        private const val KEY_ALARM = "alarm"
        private const val KEY_ALARM_PENDING = "alarm_changed_in_app"
        private const val KEY_NIGHT = "night"
        private const val KEY_NIGHT_PENDING = "night_changed_in_app"
        private const val KEY_ONEOFF = "one_off"
        private const val KEY_ONEOFF_PENDING = "one_off_changed_in_app"
        private const val KEY_STOPPED_ALARM = "stopped_alarm_utc"
        private const val STOP_TRY_MS = 3 * 60_000L
        private const val RECONNECT_TRIES = 8
        private const val RECONNECT_GAP_MS = 10_000L
    }
}
