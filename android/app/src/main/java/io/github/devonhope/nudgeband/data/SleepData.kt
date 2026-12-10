package io.github.devonhope.nudgeband.data

import android.content.Context
import android.util.Log
import io.github.devonhope.nudgeband.band.BandConnection
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.SleepProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.TimeZone

/**
 * Every night the app has downloaded, and the sleep profile learned from them. One copy for the
 * whole app process, so the open app and a background download (woken by the band's "new night"
 * advertising flag) share it. Nothing leaves the phone.
 */
class SleepData private constructor(context: Context) {
    private val store = SleepStore(File(context.filesDir, "sleep-log.txt"))
    private val profileFile = File(context.filesDir, "sleep-profile.txt")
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
        val log = connection.downloadLog(0)
        return lock.withLock {
            loadLocked()
            val before = _history.value.epochs.size
            val merged = store.merge(log)
            _history.value = merged
            rebuild(merged)
            (merged.epochs.size - before).also { Log.i(TAG, "night sync: ${log.epochs.size} epochs from the band, $it new") }
        }
    }

    suspend fun clear() = lock.withLock {
        store.clear()
        profileFile.delete()
        _history.value = SleepLog(SleepStore.EPOCH_SECONDS, emptyList(), emptyList())
        _profile.value = null
        loaded = true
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

        @Volatile
        private var instance: SleepData? = null

        fun get(context: Context): SleepData =
            instance ?: synchronized(this) { instance ?: SleepData(context.applicationContext).also { instance = it } }
    }
}
