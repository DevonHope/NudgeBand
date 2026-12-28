package io.github.devonhope.nudgeband.data

import android.content.Context
import android.util.Log
import io.github.devonhope.nudgeband.band.BandConnection
import io.github.devonhope.nudgeband.protocol.LogPacket
import io.github.devonhope.nudgeband.protocol.SleepExport
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.SleepProfile
import io.github.devonhope.nudgeband.protocol.TuningNight
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.OutputStream
import java.time.ZoneId
import java.util.TimeZone

/**
 * Every night the app has downloaded, and the sleep profile learned from them. One copy for the
 * whole app process, so the open app and a background download (woken by the band's "new night"
 * advertising flag) share it. Nothing leaves the phone.
 *
 * The simulated band has its own copy (files starting "sim-"), so made-up nights never mix with
 * real ones or reach the real profile (device test 2026-12-10).
 */
class SleepData private constructor(context: Context, val simulated: Boolean) {
    private val prefix = if (simulated) "sim-" else ""
    private val store = SleepStore(File(context.filesDir, "${prefix}sleep-log.txt"))
    private val profileFile = File(context.filesDir, "${prefix}sleep-profile.txt")
    private val tuningDir = File(context.filesDir, "${prefix}tuning")
    private val lock = Mutex()

    private val _history = MutableStateFlow(SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList()))
    val history: StateFlow<SleepLog> = _history
    private val _profile = MutableStateFlow<SleepProfile?>(null)
    val profile: StateFlow<SleepProfile?> = _profile
    private var loaded = false

    /** Reads the stored nights and profile (call off the main thread). */
    suspend fun load() = lock.withLock { loadLocked() }

    private fun loadLocked() {
        if (loaded) return
        _history.value = store.load()
        _profile.value = runCatching { profileFile.readText() }.getOrNull()?.let { SleepProfile.decode(it) }
            ?: rebuild(_history.value)
        loaded = true
    }

    /**
     * Downloads every night the band holds, adds the new ones to the phone's copy and rebuilds the
     * profile. Returns how many epochs were new. Call off the main thread.
     */
    suspend fun downloadFrom(connection: BandConnection): Int {
        check(connection.isSimulated == simulated) { "nights from this band belong in the other store" }
        val log = connection.downloadLog(0)
        return lock.withLock {
            loadLocked()
            val before = _history.value.epochs.size
            log.tuning?.let { saveTuning(it, log) }
            val merged = store.merge(log)
            _history.value = merged
            rebuild(merged)
            (merged.epochs.size - before).also { Log.i(TAG, "night sync: ${log.epochs.size} epochs from the band, $it new") }
        }
    }

    /**
     * Writes every stored epoch and event, plus the app's own stored files unchanged, as a zip
     * (see [SleepExport]). Read-only: nothing stored is changed. Call off the main thread.
     */
    suspend fun exportTo(out: OutputStream, info: Map<String, String>): Int = lock.withLock {
        loadLocked()
        val log = _history.value
        val raw = linkedMapOf<String, ByteArray>()
        listOf(store.file, profileFile).filter { it.isFile }.forEach { raw[it.name] = it.readBytes() }
        tuningDir.listFiles()?.filter { it.isFile }?.forEach { raw["tuning/${it.name}"] = it.readBytes() }
        SleepExport.writeZip(out, log, ZoneId.systemDefault(), raw, info + ("store" to if (simulated) "simulated band" else "real band"))
        SleepExport.splitNights(log).size
    }

    suspend fun clear() = lock.withLock {
        store.clear()
        profileFile.delete()
        _history.value = SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList())
        _profile.value = null
        loaded = true
    }

    /**
     * The latest night's tuning detail, one CSV per night in files/tuning/ (last 30 kept), for
     * tuning the smart wake and off-wrist detection: utc, activity, active steps, largest step (mg),
     * temperature (C, empty when not read).
     */
    private fun saveTuning(t: TuningNight, log: SleepLog) {
        runCatching {
            val activity = log.epochs.associate { it.utc to it.activity }
            val name = "night-${t.config.startUtc}.csv"
            tuningDir.mkdirs()
            File(tuningDir, name).bufferedWriter().use { w ->
                val c = t.config
                w.write("# odr_hz=${c.odrX10 / 10.0},range_g=${c.rangeG},mode=${c.mode},deadband_mg=${c.deadbandMg},temp_every=${c.tempEvery}\n")
                w.write("utc,activity,active,max_step_mg,temp_c\n")
                t.epochs.forEach { (utc, e) ->
                    val a = activity[utc]?.let { if (it == LogPacket.NO_DATA) "" else it.toString() } ?: ""
                    w.write("$utc,$a,${e.active},${e.maxStepMg},${e.tempC ?: ""}\n")
                }
            }
            tuningDir.listFiles()?.sortedBy { it.name }?.dropLast(MAX_TUNING_FILES)?.forEach { it.delete() }
        }.onFailure { Log.w(TAG, "tuning data not saved: ${it.message}") }
    }

    private fun rebuild(log: SleepLog): SleepProfile? {
        if (log.epochs.isEmpty()) return null
        val now = System.currentTimeMillis()
        val p = SleepProfile.build(log, TimeZone.getDefault().getOffset(now) / 60_000, now / 1000)
        runCatching {
            val tmp = File(profileFile.parentFile, profileFile.name + ".tmp")
            tmp.writeText(p.encode())
            if (!tmp.renameTo(profileFile)) {
                profileFile.delete()
                tmp.renameTo(profileFile)
            }
        }.onFailure { Log.w(TAG, "profile not saved: ${it.message}") }
        _profile.value = p
        return p
    }

    companion object {
        private const val TAG = "NudgeBand"
        private const val MAX_TUNING_FILES = 30

        private val instances = arrayOfNulls<SleepData>(2)

        /** The real band's nights, or the simulator's ([simulated]). */
        @Synchronized
        fun get(context: Context, simulated: Boolean = false): SleepData {
            val i = if (simulated) 1 else 0
            return instances[i] ?: SleepData(context.applicationContext, simulated).also { instances[i] = it }
        }

        /** The store that nights downloaded from [connection] belong in. */
        fun forConnection(context: Context, connection: BandConnection): SleepData = get(context, connection.isSimulated)
    }
}
