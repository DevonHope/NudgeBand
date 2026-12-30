package io.github.devonhope.nudgeband.band

import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.AlarmSchedule
import io.github.devonhope.nudgeband.protocol.BandName
import io.github.devonhope.nudgeband.protocol.BandStatus
import io.github.devonhope.nudgeband.protocol.ControlCommand
import io.github.devonhope.nudgeband.protocol.ControlResponse
import io.github.devonhope.nudgeband.protocol.ControlResult
import io.github.devonhope.nudgeband.protocol.LogAssembler
import io.github.devonhope.nudgeband.protocol.MockBand
import io.github.devonhope.nudgeband.protocol.MotionSample
import io.github.devonhope.nudgeband.protocol.NightConfig
import io.github.devonhope.nudgeband.protocol.OneOffAlarm
import io.github.devonhope.nudgeband.protocol.NudgeUuids
import io.github.devonhope.nudgeband.protocol.SleepLog
import io.github.devonhope.nudgeband.protocol.TimeSync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.TimeZone
import java.util.UUID

/**
 * Talks to [MockBand] through the same byte-level protocol as the real band, with small delays,
 * so every screen can be tried before hardware exists.
 */
class SimulatedBandConnection : BandConnection {
    val band = MockBand()

    override val isSimulated = true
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

    /** True while the simulated motor is "running". */
    val buzzing = MutableStateFlow(false)

    private var pendingControl: CompletableDeferred<ControlResponse>? = null
    private var assembler: LogAssembler? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _motion = MutableSharedFlow<List<MotionSample>>(extraBufferCapacity = 64)
    override val motion: SharedFlow<List<MotionSample>> = _motion
    override val canStreamMotion = true
    private var motionJob: Job? = null

    /** Fake wrist: gravity on z, slow sway, now and then a bigger move. */
    override suspend fun setMotionStream(on: Boolean) {
        motionJob?.cancel()
        motionJob = null
        if (!on) return
        motionJob = scope.launch {
            var t = 0.0
            while (isActive) {
                val burst = if (Random.nextInt(40) == 0) 600 else 0
                _motion.tryEmit(List(3) {
                    t += 0.08
                    MotionSample(
                        (60 * sin(t) + Random.nextInt(-burst - 15, burst + 16)).toInt(),
                        (40 * sin(t * 0.7) + Random.nextInt(-15, 16)).toInt(),
                        (1000 + Random.nextInt(-burst - 10, burst + 11)),
                    )
                })
                delay(240)
            }
        }
    }

    init {
        band.onTestAlarm = { seconds -> scope.launch { delay(seconds * 1000L); band.wakeForTest() } }
        band.mtu = NudgeUuids.PREFERRED_MTU
        band.onNotify = { uuid, value -> onNotify(uuid, value) }
        band.onBuzz = { _, _ -> buzzing.value = true }
    }

    private fun onNotify(uuid: UUID, value: ByteArray) {
        if (_link.value !is LinkState.Connected) return
        when (uuid) {
            NudgeUuids.STATUS -> _status.value = BandStatus.decode(value)
            NudgeUuids.CONTROL -> pendingControl?.complete(ControlResponse.decode(value))
            NudgeUuids.LOG -> assembler?.add(value)
        }
    }

    override fun startScan() {
        _link.value = LinkState.Scanning
        _found.value = listOf(FoundBand(band.name, SIM_ADDRESS, -48))
    }

    override fun stopScan() {
        if (_link.value == LinkState.Scanning) _link.value = LinkState.Disconnected
    }

    override suspend fun awaitOnAir(address: String) = Unit

    override suspend fun connect(band: FoundBand) {
        _link.value = LinkState.Connecting(band.name)
        delay(600)
        _link.value = LinkState.Connected(band.name, band.address)
        val now = System.currentTimeMillis()
        val offset = TimeZone.getDefault().getOffset(now) / 60_000
        this.band.write(NudgeUuids.TIME, TimeSync(now / 1000, offset).encode())
        _alarm.value = AlarmConfig.decode(this.band.read(NudgeUuids.ALARM))
        _night.value = NightConfig.decode(this.band.read(NudgeUuids.NIGHT))
        _oneOff.value = OneOffAlarm.decode(this.band.read(NudgeUuids.ONE_OFF))
        _status.value = BandStatus.decode(this.band.read(NudgeUuids.STATUS))
        _bandName.value = BandName.decode(this.band.read(NudgeUuids.NAME))
    }

    override fun disconnect() {
        motionJob?.cancel()
        motionJob = null
        _link.value = LinkState.Disconnected
        _status.value = null
        _alarm.value = null
        _night.value = null
        _oneOff.value = null
        _bandName.value = null
    }

    override suspend fun writeAlarm(config: AlarmConfig) {
        requireConnected()
        delay(200)
        val result = band.write(NudgeUuids.ALARM, config.encode())
        if (result != MockBand.Att.OK) throw BandException("Band refused the alarm (error 0x%02x)".format(result))
        _alarm.value = config
        _status.value = band.status() // like the real band: Status is read back after the write
    }

    override suspend fun writeNight(config: NightConfig) {
        requireConnected()
        delay(200)
        val result = band.write(NudgeUuids.NIGHT, config.encode())
        if (result != MockBand.Att.OK) throw BandException("Band refused the night settings (error 0x%02x)".format(result))
        _night.value = config
        _status.value = band.status()
    }

    override suspend fun writeOneOff(alarm: OneOffAlarm) {
        requireConnected()
        delay(200)
        val result = band.write(NudgeUuids.ONE_OFF, alarm.encode())
        if (result != MockBand.Att.OK) throw BandException("Band refused the one-off alarm (error 0x%02x)".format(result))
        _oneOff.value = OneOffAlarm.decode(band.read(NudgeUuids.ONE_OFF))
        _status.value = band.status()
    }

    override suspend fun writeName(name: String) {
        requireConnected()
        delay(200)
        val result = band.write(NudgeUuids.NAME, BandName.encode(name))
        if (result != MockBand.Att.OK) throw BandException("Band refused the name (error 0x%02x)".format(result))
        _bandName.value = name.trim()
    }

    override suspend fun command(cmd: ControlCommand): ControlResult {
        requireConnected()
        val deferred = CompletableDeferred<ControlResponse>()
        pendingControl = deferred
        delay(150)
        band.write(NudgeUuids.CONTROL, cmd.encode())
        val result = deferred.await().result
        pendingControl = null
        if (cmd is ControlCommand.TestBuzz && result == ControlResult.OK) {
            delay(cmd.seconds * 1000L)
            buzzing.value = false
        }
        return result
    }

    override suspend fun downloadLog(fromUtc: Long): SleepLog {
        requireConnected()
        val asm = LogAssembler()
        assembler = asm
        try {
            val result = command(ControlCommand.LogRead(fromUtc))
            if (result != ControlResult.OK) throw BandException("Band said: ${result.label}")
            delay(400)
            if (!asm.finished) throw BandException("Log transfer did not finish")
            return asm.result()
        } finally {
            assembler = null
        }
    }

    /** Simulator only: pretend you slept with the band last night. */
    fun simulateNight(): AlarmSchedule.WakeDecision = band.simulateNight()

    fun toggleDock() = band.setDocked(!band.docked)

    private fun requireConnected() {
        if (_link.value !is LinkState.Connected) throw BandException("Not connected")
    }

    override fun close() = disconnect()

    companion object {
        const val SIM_NAME = "NudgeBand-SIM1"
        const val SIM_ADDRESS = "00:00:00:00:51:41"
    }
}
