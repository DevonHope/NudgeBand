package io.github.devonhope.nudgeband.protocol

import java.util.UUID
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * A simulated NudgeBand that follows docs/ble-protocol.md, so the app can be built and tried
 * before real hardware exists. It answers reads and writes the way the firmware should, and sends
 * notifications through [onNotify].
 */
class MockBand(
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    val firmwareMajor: Int = 0,
    val firmwareMinor: Int = 1,
    private val random: Random = Random(42),
) {
    /** ATT error codes the band can return on a write. */
    object Att {
        const val OK = 0
        const val WRITE_NOT_PERMITTED = 0x03
        const val INVALID_LENGTH = 0x0D
        const val VALUE_NOT_ALLOWED = 0x13
    }

    /** Called for every notification or indication: characteristic, value. */
    var onNotify: (UUID, ByteArray) -> Unit = { _, _ -> }

    /** Optional hook so the app can show that the motor is running. */
    var onBuzz: (intensity: Int, seconds: Int) -> Unit = { _, _ -> }

    /** Hook for TEST_ALARM: the host waits [delaySeconds] and then calls [wakeForTest]. */
    var onTestAlarm: (delaySeconds: Int) -> Unit = { _ -> }

    var mtu: Int = 23
    var batteryPercent: Int = 84
        private set
    var docked = false
        private set

    private var time: TimeSync? = null
    private var alarm = AlarmConfig()
    var name = "NudgeBand-SIM"
        private set
    /** Like the firmware's flash copy: set once the app has written an alarm. */
    var alarmSaved = false
        private set
    var night = NightConfig()
        private set
    /** One-off alarm (fw 0.11+). */
    var oneOff = OneOffAlarm.NONE
        private set
    /** Last alarm that woke you (or was dismissed in its window), 0 = none. */
    private var doneUtc = 0L
    /** Set once the app has written night settings (fw 0.10+). */
    var nightSaved = false
        private set
    private var state = BandState.IDLE
    private var lastWakeReason = WakeReason.NONE
    /** The simulated motor always works. */
    private var motorCheck = MotorCheck.UNKNOWN
    private var lastWakeUtc = 0L
    private val epochs = mutableListOf<Epoch>()
    private val events = mutableListOf<LogPacket.Event>()

    private val offsetMinutes get() = time?.utcOffsetMinutes ?: 0

    fun status(): BandStatus = BandStatus(
        state = state,
        batteryPercent = batteryPercent,
        docked = docked,
        charging = docked && batteryPercent < 100,
        timeSet = time != null,
        alarmArmed = time != null && AlarmSchedule.planNext(alarm, oneOff, clock(), offsetMinutes, doneUtc) != null,
        logHasData = epochs.isNotEmpty(),
        alarmSaved = alarmSaved,
        nightSaved = nightSaved,
        nextAlarmUtc = if (time == null) 0 else AlarmSchedule.planNext(alarm, oneOff, clock(), offsetMinutes, doneUtc)?.utc ?: 0,
        firmwareMajor = firmwareMajor,
        firmwareMinor = firmwareMinor,
        lastWakeReason = lastWakeReason,
        motorCheck = motorCheck,
        lastWakeUtc = lastWakeUtc,
        storedEpochs = epochs.size,
    )

    fun read(uuid: UUID): ByteArray = when (uuid) {
        NudgeUuids.TIME -> (time ?: TimeSync(0, 0)).encode()
        NudgeUuids.ALARM -> alarm.encode()
        NudgeUuids.NIGHT -> night.encode()
        NudgeUuids.ONE_OFF -> oneOff.encode().also { if (oneOff.done) it[1] = (it[1].toInt() or OneOffAlarm.FLAG_DONE).toByte() }
        NudgeUuids.STATUS -> status().encode()
        NudgeUuids.NAME -> BandName.encode(name)
        NudgeUuids.BATTERY_LEVEL -> byteArrayOf(batteryPercent.toByte())
        NudgeUuids.FIRMWARE_REVISION -> "$firmwareMajor.$firmwareMinor-sim".toByteArray()
        else -> throw IllegalArgumentException("not readable: $uuid")
    }

    /** Returns an ATT result code; [Att.OK] on success. */
    fun write(uuid: UUID, value: ByteArray): Int = when (uuid) {
        NudgeUuids.TIME -> {
            if (value.size != TimeSync.SIZE) Att.INVALID_LENGTH
            else {
                time = TimeSync.decode(value)
                notifyStatus(); Att.OK
            }
        }
        NudgeUuids.ALARM -> {
            if (value.size != AlarmConfig.SIZE) Att.INVALID_LENGTH
            else {
                val cfg = runCatching { AlarmConfig.decode(value) }.getOrNull()
                if (cfg == null || cfg.validate().isNotEmpty()) Att.VALUE_NOT_ALLOWED
                else {
                    if (cfg != alarm) events += LogPacket.Event(0, clock(), LogEventKind.ALARM_CHANGED, 1)
                    alarm = cfg
                    alarmSaved = true
                    notifyStatus(); Att.OK
                }
            }
        }
        NudgeUuids.NIGHT -> {
            if (value.size != NightConfig.SIZE) Att.INVALID_LENGTH
            else {
                val cfg = runCatching { NightConfig.decode(value) }.getOrNull()
                // Like the firmware: unknown flag bits or out-of-range values are refused.
                if (cfg == null || cfg.validate().isNotEmpty() || value[1].toInt() and 0xFC != 0 || value[6].toInt() != 0 || value[7].toInt() != 0) Att.VALUE_NOT_ALLOWED
                else {
                    night = cfg
                    nightSaved = true
                    notifyStatus(); Att.OK
                }
            }
        }
        NudgeUuids.ONE_OFF -> {
            if (value.size != OneOffAlarm.SIZE) Att.INVALID_LENGTH
            else {
                val cfg = runCatching { OneOffAlarm.decode(value) }.getOrNull()
                // Like the firmware: DONE or unknown flag bits are refused.
                if (cfg == null || cfg.validate().isNotEmpty() || value[1].toInt() and 0xFC != 0) Att.VALUE_NOT_ALLOWED
                else {
                    val now = clock()
                    if (cfg != oneOff) events += LogPacket.Event(0, now, LogEventKind.ALARM_CHANGED, if (cfg.set) 2 else 3)
                    oneOff = cfg
                    notifyStatus(); Att.OK
                }
            }
        }
        NudgeUuids.NAME -> {
            val n = BandName.decode(value)
            if (value.size > BandName.MAX_BYTES) Att.INVALID_LENGTH
            else if (BandName.problem(n) != null || n != n.trim()) Att.VALUE_NOT_ALLOWED
            else { name = n; Att.OK }
        }
        NudgeUuids.CONTROL -> {
            val cmd = runCatching { ControlCommand.decode(value) }.getOrNull()
            if (cmd == null) {
                val op = value.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                indicate(ControlResponse(op, ControlResult.UNSUPPORTED))
            } else handle(cmd)
            Att.OK
        }
        else -> Att.WRITE_NOT_PERMITTED
    }

    private fun handle(cmd: ControlCommand) {
        when (cmd) {
            is ControlCommand.TestBuzz -> {
                if (cmd.seconds !in 1..10 || cmd.intensity !in 0..255) {
                    indicate(ControlResponse(cmd.opcode, ControlResult.INVALID_PARAMETER)); return
                }
                indicate(ControlResponse(cmd.opcode, ControlResult.OK))
                motorCheck = MotorCheck.FELT
                onBuzz(cmd.intensity, cmd.seconds)
            }
            ControlCommand.StopBuzz, ControlCommand.Identify -> indicate(ControlResponse(cmd.opcode, ControlResult.OK))
            is ControlCommand.TestAlarm -> {
                if (state == BandState.WAKING || state == BandState.WAITING_TO_REPEAT) {
                    indicate(ControlResponse(cmd.opcode, ControlResult.BUSY)); return
                }
                indicate(ControlResponse(cmd.opcode, ControlResult.OK))
                onTestAlarm(cmd.delaySeconds)
            }
            ControlCommand.Dismiss -> {
                if (state == BandState.WAKING || state == BandState.WAITING_TO_REPEAT) {
                    events += LogPacket.Event(0, clock(), LogEventKind.DISMISSED)
                    if (lastWakeReason != WakeReason.TEST_BUZZ) markDone(lastWakeUtc)
                    state = BandState.DONE
                    notifyStatus()
                }
                indicate(ControlResponse(cmd.opcode, ControlResult.OK))
            }
            ControlCommand.LogClear -> {
                epochs.clear(); events.clear()
                indicate(ControlResponse(cmd.opcode, ControlResult.OK))
                notifyStatus()
            }
            is ControlCommand.LogRead -> {
                if (time == null) {
                    indicate(ControlResponse(cmd.opcode, ControlResult.NOT_READY)); return
                }
                indicate(ControlResponse(cmd.opcode, ControlResult.OK))
                val log = SleepLog(
                    SleepScorer.EPOCH_SECONDS,
                    epochs.filter { it.utc >= cmd.fromUtc },
                    events.filter { it.utc >= cmd.fromUtc },
                )
                encodeLog(log, mtu).forEach { onNotify(NudgeUuids.LOG, it) }
            }
        }
    }

    /** Runs the alarm wake-up now, as the firmware's TEST_ALARM does after its delay. */
    fun wakeForTest() {
        if (state == BandState.WAKING || state == BandState.WAITING_TO_REPEAT) return
        state = BandState.WAKING
        lastWakeReason = WakeReason.TEST_BUZZ
        lastWakeUtc = clock()
        notifyStatus()
        motorCheck = MotorCheck.FELT
        onBuzz(alarm.intensity, alarm.buzzSeconds)
    }

    /** The alarm at [utc] is used up: no other regular alarm that day, and a one-off is DONE. */
    fun markDone(utc: Long) {
        doneUtc = max(doneUtc, utc)
        if (oneOff.set && oneOff.utc(offsetMinutes)?.let { kotlin.math.abs(it - utc) <= 3600 } == true) oneOff = oneOff.copy(done = true)
    }

    private fun indicate(r: ControlResponse) = onNotify(NudgeUuids.CONTROL, r.encode())
    private fun notifyStatus() = onNotify(NudgeUuids.STATUS, status().encode())

    fun setDocked(value: Boolean) {
        if (value == docked) return
        docked = value
        events += LogPacket.Event(0, clock(), if (value) LogEventKind.DOCKED else LogEventKind.UNDOCKED)
        notifyStatus()
    }

    private var nightsSimulated = 0

    /**
     * Pretends the band was worn last night: fills the log with a made-up night that ends at the
     * most recent alarm time, and runs the smart-wake rule over it, as the firmware would. Each
     * further call adds the night before the earliest one so far, so a few taps give a few nights.
     */
    fun simulateNight(hours: Double = 7.5): AlarmSchedule.WakeDecision {
        val alarmUtc = AlarmSchedule.previousAlarmUtc(alarm, clock() - nightsSimulated * 86_400L, offsetMinutes)
        nightsSimulated++
        val epochSeconds = SleepScorer.EPOCH_SECONDS
        val start = alarmUtc - (hours * 3600).toLong()
        val night = mutableListOf<Epoch>()
        var t = start
        // Phase offset so different nights differ.
        val phase = random.nextDouble(0.0, 2 * PI)
        while (t < alarmUtc + 15 * 60) {
            night += Epoch(t, fakeActivity((t - start) / 60.0, phase))
            t += epochSeconds
        }
        val decision = AlarmSchedule.decideWake(night, alarmUtc, alarm)
        // After waking you get up: a few minutes of big movement, then the band is taken off.
        val kept = night.filter { it.utc < decision.utc }.toMutableList()
        var after = decision.utc - (decision.utc - start) % epochSeconds
        repeat(6) {
            kept += Epoch(after, 4000 + random.nextInt(4000)); after += epochSeconds
        }
        epochs.removeAll { it.utc >= start && it.utc < alarmUtc + 15 * 60 }
        epochs += kept
        val windowStart = alarmUtc - alarm.windowMinutes * 60L
        events += LogPacket.Event(0, windowStart, LogEventKind.WINDOW_STARTED)
        events += LogPacket.Event(
            0, decision.utc,
            when (decision.reason) {
                WakeReason.LIGHT_SLEEP -> LogEventKind.WOKE_LIGHT_SLEEP
                WakeReason.EXACT_ALARM -> LogEventKind.EXACT_ALARM
                else -> LogEventKind.WOKE_WINDOW_END
            },
        )
        events += LogPacket.Event(0, decision.utc + 60, LogEventKind.DISMISSED)
        lastWakeReason = decision.reason
        lastWakeUtc = decision.utc
        // Like the band after a real wake: that alarm is used up, so the regular alarm doesn't
        // ring again that day (only the latest night counts; older ones keep the later mark).
        markDone(decision.utc)
        batteryPercent = max(2, batteryPercent - 2)
        notifyStatus()
        return decision
    }

    /** Roughly 90-minute sleep cycles: still in deep sleep, restless in light sleep. */
    private fun fakeActivity(minutes: Double, phase: Double): Int {
        val cycle = sin(2 * PI * minutes / 90.0 + phase) // -1 deep ... +1 light
        val base = if (cycle > 0.3) 150 + 500 * cycle else 20 + 40 * (cycle + 1)
        val spikeChance = if (cycle > 0.3) 0.12 else 0.01
        val spike = if (random.nextDouble() < spikeChance) 1200 + random.nextInt(2000) else 0
        val settling = if (minutes < 15) 2500 * (1 - minutes / 15) else 0.0
        return (base + spike + settling + random.nextInt(30)).toInt().coerceIn(0, 65534)
    }
}
