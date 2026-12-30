package io.github.devonhope.nudgeband.band

import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.BandStatus
import io.github.devonhope.nudgeband.protocol.ControlCommand
import io.github.devonhope.nudgeband.protocol.ControlResult
import io.github.devonhope.nudgeband.protocol.MotionSample
import io.github.devonhope.nudgeband.protocol.NightConfig
import io.github.devonhope.nudgeband.protocol.OneOffAlarm
import io.github.devonhope.nudgeband.protocol.SleepLog
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface LinkState {
    data object Disconnected : LinkState
    data object Scanning : LinkState
    data class Connecting(val name: String) : LinkState
    data class Connected(val name: String, val address: String) : LinkState
    data class Failed(val message: String) : LinkState
}

data class FoundBand(val name: String, val address: String, val rssi: Int)

/**
 * One way of talking to a band: over Bluetooth ([BleBandConnection]) or to the simulated band
 * ([SimulatedBandConnection]). Both follow docs/ble-protocol.md.
 */
interface BandConnection {
    val isSimulated: Boolean
    val link: StateFlow<LinkState>
    val found: StateFlow<List<FoundBand>>
    val status: StateFlow<BandStatus?>
    val alarm: StateFlow<AlarmConfig?>
    /** When the band starts tracking the night (firmware 0.10+); null if it has no such setting. */
    val night: StateFlow<NightConfig?>
    /** The band's one-off alarm (firmware 0.11+; [OneOffAlarm.NONE] if none); null if unsupported. */
    val oneOff: StateFlow<OneOffAlarm?>
    /** The band's own name (firmware 0.7+); null if it has none to read. */
    val bandName: StateFlow<String?>

    fun startScan()
    fun stopScan()

    /** Connects, sets the band's clock, and reads its alarm and status. */
    suspend fun connect(band: FoundBand)
    fun disconnect()

    /**
     * Returns once the band at [address] can be reached: it advertises, or the phone already has a
     * link to it. Waits as long as it takes (cancel to stop). Used after [BandNotFoundException].
     */
    suspend fun awaitOnAir(address: String)

    suspend fun writeAlarm(config: AlarmConfig)
    /** Night start settings (firmware 0.10+), kept in the band's flash. */
    suspend fun writeNight(config: NightConfig)
    /** One-off alarm (firmware 0.11+); [OneOffAlarm.NONE] cancels it. */
    suspend fun writeOneOff(alarm: OneOffAlarm)
    /** Renames the band (kept in its flash; advertised after it disconnects). */
    suspend fun writeName(name: String)
    suspend fun command(cmd: ControlCommand): ControlResult

    /** Live accelerometer samples while [setMotionStream] is on (debug, fw 0.9+). */
    val motion: SharedFlow<List<MotionSample>>

    /** True if the connected band can stream motion (fw 0.9+). */
    val canStreamMotion: Boolean

    suspend fun setMotionStream(on: Boolean)

    /** Asks for the movement log from [fromUtc] (0 = everything) and waits for all of it. */
    suspend fun downloadLog(fromUtc: Long = 0): SleepLog

    fun close()
}

open class BandException(message: String) : Exception(message)

/** The band isn't advertising (asleep, out of range, or switched off). */
class BandNotFoundException(message: String) : BandException(message)

/** A Bluetooth failure with Android's GATT / HCI status code (133 = generic GATT error). */
class GattStatusException(val status: Int, message: String, val linkLost: Boolean = false) : BandException(message)
