package io.github.devonhope.nudgeband

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.devonhope.nudgeband.band.BandConnection
import io.github.devonhope.nudgeband.band.BleBandConnection
import io.github.devonhope.nudgeband.band.FoundBand
import io.github.devonhope.nudgeband.band.LinkState
import io.github.devonhope.nudgeband.band.SimulatedBandConnection
import io.github.devonhope.nudgeband.data.SleepStore
import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.AlarmSyncAction
import io.github.devonhope.nudgeband.protocol.decideAlarmSync
import io.github.devonhope.nudgeband.protocol.ControlCommand
import io.github.devonhope.nudgeband.protocol.ControlResult
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.update.AppUpdater
import io.github.devonhope.nudgeband.update.ReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class BandViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("nudgeband", Context.MODE_PRIVATE)
    private val store = SleepStore(File(app.filesDir, "sleep-log.txt"))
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

    private val _history = MutableStateFlow(SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList()))
    val history: StateFlow<SleepLog> = _history

    val savedBandName: String? get() = prefs.getString(KEY_NAME, null)
    val savedBandAddress: String? get() = prefs.getString(KEY_ADDRESS, null)

    /** App updates from the project's GitHub releases. */
    val updater = AppUpdater(app)

    init {
        viewModelScope.launch { _history.value = withContext(Dispatchers.IO) { store.load() } }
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
        _connection.value.close()
        _useSimulator.value = on
        prefs.edit().putBoolean(KEY_SIMULATOR, on).apply()
        _connection.value = if (on) simulated else ble
    }

    val simulator: SimulatedBandConnection? get() = _connection.value as? SimulatedBandConnection

    fun startScan() = _connection.value.startScan()
    fun stopScan() = _connection.value.stopScan()

    fun connect(band: FoundBand) = run(null) {
        _connection.value.connect(band)
        if (!_connection.value.isSimulated) {
            prefs.edit().putString(KEY_NAME, band.name).putString(KEY_ADDRESS, band.address).apply()
        }
        _message.value = "Connected to ${band.name}" + syncAlarm()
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
            AlarmSyncAction.None -> ""
        }
    }

    fun reconnectSaved() {
        val address = savedBandAddress ?: return
        connect(FoundBand(savedBandName ?: "NudgeBand", address, 0))
    }

    fun disconnect() = _connection.value.disconnect()

    /** Renames the connected band; the band keeps the name and advertises it. */
    fun renameBand(name: String) = run(null) {
        val c = _connection.value
        c.writeName(name)
        if (!c.isSimulated) prefs.edit().putString(KEY_NAME, name.trim()).apply()
        val alias = (c as? BleBandConnection)?.aliasUpdated ?: true
        _message.value = "Band renamed to ${name.trim()}" +
            if (alias) "" else ". Android's Bluetooth settings keep the old name until the band is paired again."
    }

    /** Saves in the app, then on the band if connected; otherwise it goes on the next connect. */
    fun saveAlarm(config: AlarmConfig) = run(null) {
        storeAlarm(config, changedInApp = true)
        val c = _connection.value
        if (c.link.value !is LinkState.Connected) {
            _message.value = "Alarm saved. It goes to the band next time it connects."
            return@run
        }
        c.writeAlarm(config)
        storeAlarm(config, changedInApp = false)
        _message.value = "Alarm saved on the band"
    }

    fun testBuzz(intensity: Int) = command(ControlCommand.TestBuzz(intensity, 2), "Buzzing for 2 seconds")
    fun identify() = command(ControlCommand.Identify, "Band LED blinking")
    fun dismiss() = command(ControlCommand.Dismiss, "Alarm dismissed")

    private fun command(cmd: ControlCommand, ok: String) = run(ok) {
        val result = _connection.value.command(cmd)
        if (result != ControlResult.OK) throw IllegalStateException("Band said: ${result.label}")
    }

    fun syncLog() = run(null) {
        val log = _connection.value.downloadLog(0)
        val merged = withContext(Dispatchers.IO) { store.merge(log) }
        _history.value = merged
        _message.value = "Downloaded ${log.epochs.size} epochs (${log.epochs.size / 120} h)"
    }

    fun simulateNight() = run(null) {
        val sim = simulator ?: return@run
        val wake = sim.simulateNight()
        _message.value = "Simulated a night: woke for \"${wake.reason.label}\". Tap Sync to download it."
    }

    fun clearHistory() = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.clear() }
        _history.value = SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList())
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
        private const val KEY_SIMULATOR = "use_simulator"
        private const val KEY_NAME = "band_name"
        private const val KEY_ADDRESS = "band_address"
        private const val KEY_ALARM = "alarm"
        private const val KEY_ALARM_PENDING = "alarm_changed_in_app"
    }
}
