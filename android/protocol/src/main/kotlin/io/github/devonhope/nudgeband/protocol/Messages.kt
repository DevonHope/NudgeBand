package io.github.devonhope.nudgeband.protocol

import java.time.LocalDate
import java.time.ZoneOffset

/** Time characteristic (0x0002): UTC seconds plus the phone's UTC offset. */
data class TimeSync(val utcSeconds: Long, val utcOffsetMinutes: Int) {
    fun encode(): ByteArray = ByteWriter(SIZE).u32(utcSeconds).i16(utcOffsetMinutes).u16(0).bytes

    companion object {
        const val SIZE = 8
        fun decode(b: ByteArray): TimeSync {
            requireSize(b, SIZE, "Time")
            val r = ByteReader(b)
            return TimeSync(r.u32(), r.i16())
        }
    }
}

enum class VibrationPattern(val id: Int, val label: String) {
    SOFT_RAMP(0, "Soft ramp"),
    SLOW_PULSES(1, "Slow pulses"),
    HEARTBEAT(2, "Heartbeat");

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: SOFT_RAMP
    }
}

/**
 * Alarm config characteristic (0x0003).
 * [days] uses bit 0 = Monday ... bit 6 = Sunday; 0 means one-off (next occurrence only).
 */
data class AlarmConfig(
    val enabled: Boolean = false,
    val smartWake: Boolean = true,
    val days: Int = 0b0011111,
    val hour: Int = 7,
    val minute: Int = 0,
    val windowMinutes: Int = 30,
    val intensity: Int = 150,
    val pattern: VibrationPattern = VibrationPattern.SOFT_RAMP,
    val rampSeconds: Int = 20,
    val buzzSeconds: Int = 30,
    val repeatMinutes: Int = 2,
    val maxRepeats: Int = 5,
) {
    /** Returns a list of problems; empty means the band will accept it. */
    fun validate(): List<String> = buildList {
        if (days !in 0..0x7F) add("days must be a 7-bit mask")
        if (hour !in 0..23) add("hour must be 0-23")
        if (minute !in 0..59) add("minute must be 0-59")
        if (windowMinutes !in 0..60) add("window must be 0-60 minutes")
        if (intensity !in 0..255) add("intensity must be 0-255")
        if (rampSeconds !in 0..60) add("ramp must be 0-60 s")
        if (buzzSeconds !in 5..120) add("buzz must be 5-120 s")
        if (repeatMinutes !in 0..60) add("repeat must be 0-60 minutes")
        if (maxRepeats !in 0..10) add("max repeats must be 0-10")
    }

    fun encode(): ByteArray {
        val problems = validate()
        require(problems.isEmpty()) { problems.joinToString() }
        val flags = (if (enabled) 1 else 0) or (if (smartWake) 2 else 0)
        return ByteWriter(SIZE)
            .u8(VERSION).u8(flags).u8(days).u8(hour).u8(minute).u8(windowMinutes)
            .u8(intensity).u8(pattern.id).u8(rampSeconds).u8(buzzSeconds)
            .u8(repeatMinutes).u8(maxRepeats).bytes
    }

    fun isOnDay(dayOfWeekMondayIs1: Int): Boolean =
        days == 0 || (days shr (dayOfWeekMondayIs1 - 1)) and 1 == 1

    companion object {
        const val SIZE = 12
        const val VERSION = 1

        fun decode(b: ByteArray): AlarmConfig {
            requireSize(b, SIZE, "Alarm config")
            val r = ByteReader(b)
            val version = r.u8()
            if (version != VERSION) throw ProtocolException("unknown alarm config version $version")
            val flags = r.u8()
            return AlarmConfig(
                enabled = flags and 1 != 0,
                smartWake = flags and 2 != 0,
                days = r.u8(), hour = r.u8(), minute = r.u8(), windowMinutes = r.u8(),
                intensity = r.u8(), pattern = VibrationPattern.fromId(r.u8()),
                rampSeconds = r.u8(), buzzSeconds = r.u8(),
                repeatMinutes = r.u8(), maxRepeats = r.u8(),
            )
        }
    }
}

/**
 * Night settings characteristic (0x0009, fw 0.10+): when the band starts tracking the night.
 * With both triggers on, whichever comes first; with neither, the 9 hours before the alarm.
 */
data class NightConfig(
    /** Start at [hour]:[minute] (local), the last one before the alarm. */
    val atTime: Boolean = false,
    val hour: Int = 22,
    val minute: Int = 0,
    /** Start [undockDelayMinutes] after the band is taken off the dock. */
    val whenUndocked: Boolean = false,
    val undockDelayMinutes: Int = 15,
    /**
     * Move to stop: 0 = off, else 30-180. While the alarm rings, moving this many seconds without a
     * break (getting up, walking) stops it. Only the pauses between buzzes count (the motor shakes
     * the sensor). Saved with the night settings because the alarm config is a fixed size.
     */
    val moveStopSeconds: Int = 0,
) {
    val automatic get() = !atTime && !whenUndocked

    fun validate(): List<String> = buildList {
        if (hour !in 0..23) add("hour must be 0-23")
        if (minute !in 0..59) add("minute must be 0-59")
        if (undockDelayMinutes !in 0..MAX_DELAY_MINUTES) add("undock delay must be 0-$MAX_DELAY_MINUTES minutes")
        if (moveStopSeconds != 0 && moveStopSeconds !in MOVE_STOP_MIN..MOVE_STOP_MAX) add("move to stop must be off or $MOVE_STOP_MIN-$MOVE_STOP_MAX s")
    }

    fun encode(): ByteArray {
        val problems = validate()
        require(problems.isEmpty()) { problems.joinToString() }
        val flags = (if (atTime) 1 else 0) or (if (whenUndocked) 2 else 0)
        return ByteWriter(SIZE).u8(VERSION).u8(flags).u8(hour).u8(minute).u8(undockDelayMinutes)
            .u8(moveStopSeconds).u8(0).u8(0).bytes
    }

    companion object {
        const val SIZE = 8
        const val VERSION = 1
        const val MAX_DELAY_MINUTES = 120
        const val AUTO_HOURS = 9
        const val MOVE_STOP_MIN = 30
        const val MOVE_STOP_MAX = 180

        fun decode(b: ByteArray): NightConfig {
            requireSize(b, SIZE, "Night settings")
            val r = ByteReader(b)
            val version = r.u8()
            if (version != VERSION) throw ProtocolException("unknown night settings version $version")
            val flags = r.u8()
            return NightConfig(
                atTime = flags and 1 != 0, hour = r.u8(), minute = r.u8(),
                whenUndocked = flags and 2 != 0, undockDelayMinutes = r.u8(),
                moveStopSeconds = r.u8(),
            )
        }
    }
}

/**
 * One-off alarm characteristic (0x000A, fw 0.11+): one alarm on a set local date. It replaces the
 * regular alarm on that date (the regular one doesn't ring that day); the regular schedule resumes
 * the day after. Ramp, buzz, repeats and window come from the regular [AlarmConfig].
 */
data class OneOffAlarm(
    val set: Boolean = false,
    val date: LocalDate = LocalDate.of(MIN_YEAR, 1, 1),
    val hour: Int = 0,
    val minute: Int = 0,
    val smartWake: Boolean = true,
    /** Set by the band once it has rung (or was dismissed in its window). The app never writes it. */
    val done: Boolean = false,
) {
    fun validate(): List<String> = buildList {
        if (!set) return@buildList
        if (date.year !in MIN_YEAR..MAX_YEAR) add("year must be $MIN_YEAR-$MAX_YEAR")
        if (hour !in 0..23) add("hour must be 0-23")
        if (minute !in 0..59) add("minute must be 0-59")
    }

    /** What the app writes: DONE is cleared (a new write is a new alarm). Not set = cancel. */
    fun encode(): ByteArray {
        val problems = validate()
        require(problems.isEmpty()) { problems.joinToString() }
        if (!set) return ByteWriter(SIZE).u8(VERSION).u8(0).u16(MIN_YEAR).u8(1).u8(1).u8(0).u8(0).bytes
        val flags = FLAG_SET or (if (smartWake) FLAG_SMART else 0)
        return ByteWriter(SIZE).u8(VERSION).u8(flags).u16(date.year).u8(date.monthValue)
            .u8(date.dayOfMonth).u8(hour).u8(minute).bytes
    }

    /** UTC seconds of the alarm at this UTC offset, or null if none is set. */
    fun utc(offsetMinutes: Int): Long? =
        if (!set) null else date.atTime(hour, minute).toEpochSecond(ZoneOffset.ofTotalSeconds(offsetMinutes * 60))

    /** Still to ring: set, not done, and in the future. */
    fun pending(nowUtc: Long, offsetMinutes: Int): Boolean =
        set && !done && (utc(offsetMinutes) ?: 0) > nowUtc

    /** The two are the same alarm the user asked for (ignores the band's DONE flag). */
    fun sameAs(other: OneOffAlarm?): Boolean =
        other != null && copy(done = false) == other.copy(done = false)

    companion object {
        const val SIZE = 8
        const val VERSION = 1
        const val FLAG_SET = 0x01
        const val FLAG_SMART = 0x02
        const val FLAG_DONE = 0x04
        const val MIN_YEAR = 2024
        const val MAX_YEAR = 2099
        val NONE = OneOffAlarm()

        fun decode(b: ByteArray): OneOffAlarm {
            requireSize(b, SIZE, "One-off alarm")
            val r = ByteReader(b)
            val version = r.u8()
            if (version != VERSION) throw ProtocolException("unknown one-off alarm version $version")
            val flags = r.u8()
            val year = r.u16()
            val month = r.u8()
            val day = r.u8()
            val hour = r.u8()
            val minute = r.u8()
            if (flags and FLAG_SET == 0) return NONE
            val date = runCatching { LocalDate.of(year, month, day) }.getOrNull()
                ?: throw ProtocolException("bad one-off date $year-$month-$day")
            return OneOffAlarm(
                set = true, date = date, hour = hour, minute = minute,
                smartWake = flags and FLAG_SMART != 0, done = flags and FLAG_DONE != 0,
            )
        }
    }
}

enum class BandState(val code: Int, val label: String) {
    IDLE(0, "Idle"),
    TRACKING(1, "Tracking sleep"),
    IN_WINDOW(2, "In wake window"),
    WAKING(3, "Waking you"),
    WAITING_TO_REPEAT(4, "Waiting to buzz again"),
    WAITING_FOR_NIGHT(5, "Waiting for the night to start"),
    /** Alarm stopped for today; the band re-arms 1 h after the alarm time (fw 0.10+). */
    DONE(6, "Alarm done for today");

    companion object {
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c } ?: IDLE
    }
}

enum class WakeReason(val code: Int, val label: String) {
    NONE(0, "None"),
    LIGHT_SLEEP(1, "Light sleep"),
    WINDOW_ENDED(2, "Window ended"),
    TEST_BUZZ(3, "Test"),
    EXACT_ALARM(4, "Exact alarm");

    companion object {
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c } ?: NONE
    }
}

/** Motor self-check: did the band's motion sensor feel its last buzz? (Status byte 11) */
enum class MotorCheck(val code: Int, val label: String) {
    UNKNOWN(0, "Not checked yet"),
    FELT(1, "Working (the sensor felt it)"),
    NOT_FELT(2, "Not felt: check the motor");

    companion object {
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c } ?: UNKNOWN
    }
}

/** Status characteristic (0x0004). */
data class BandStatus(
    val state: BandState = BandState.IDLE,
    val batteryPercent: Int = 0,
    val docked: Boolean = false,
    val charging: Boolean = false,
    val timeSet: Boolean = false,
    val alarmArmed: Boolean = false,
    val logHasData: Boolean = false,
    /** The band's alarm was set by the app (kept in flash), not its default. Firmware 0.7+. */
    val alarmSaved: Boolean = false,
    /** Night settings were set by the app (kept in flash). Firmware 0.10+. */
    val nightSaved: Boolean = false,
    /** Tonight's tracking has started. Firmware 0.10+. */
    val nightStarted: Boolean = false,
    val nextAlarmUtc: Long = 0,
    val firmwareMajor: Int = 0,
    val firmwareMinor: Int = 0,
    val lastWakeReason: WakeReason = WakeReason.NONE,
    val lastWakeUtc: Long = 0,
    val storedEpochs: Int = 0,
    /** Did the motion sensor feel the last buzz? Older firmware always sends 0 (unknown). */
    val motorCheck: MotorCheck = MotorCheck.UNKNOWN,
) {
    val firmwareVersion get() = "$firmwareMajor.$firmwareMinor"

    /** True when the band has a battery reading (it sends 0xFF until its first one). */
    val batteryKnown get() = batteryPercent in 0..100

    /** Battery level for display: "84 %", or "not measured yet" (never "255 %"). */
    val batteryLabel get() = if (batteryKnown) "$batteryPercent %" else "not measured yet"

    fun encode(): ByteArray {
        val flags = (if (docked) 1 else 0) or (if (charging) 2 else 0) or
            (if (timeSet) 4 else 0) or (if (alarmArmed) 8 else 0) or (if (logHasData) 16 else 0) or
            (if (alarmSaved) 32 else 0) or (if (nightSaved) 64 else 0) or (if (nightStarted) 128 else 0)
        return ByteWriter(SIZE)
            .u8(VERSION).u8(state.code).u8(batteryPercent).u8(flags)
            .u32(nextAlarmUtc).u8(firmwareMajor).u8(firmwareMinor)
            .u8(lastWakeReason.code).u8(motorCheck.code).u32(lastWakeUtc).u16(storedEpochs).bytes
    }

    companion object {
        const val SIZE = 18
        const val VERSION = 1

        fun decode(b: ByteArray): BandStatus {
            requireSize(b, SIZE, "Status")
            val r = ByteReader(b)
            val version = r.u8()
            if (version != VERSION) throw ProtocolException("unknown status version $version")
            val state = BandState.fromCode(r.u8())
            val battery = r.u8()
            val flags = r.u8()
            val next = r.u32()
            val major = r.u8()
            val minor = r.u8()
            val reason = WakeReason.fromCode(r.u8())
            val motor = MotorCheck.fromCode(r.u8())
            return BandStatus(
                state = state, batteryPercent = battery,
                docked = flags and 1 != 0, charging = flags and 2 != 0,
                timeSet = flags and 4 != 0, alarmArmed = flags and 8 != 0,
                logHasData = flags and 16 != 0, alarmSaved = flags and 32 != 0,
                nightSaved = flags and 64 != 0, nightStarted = flags and 128 != 0,
                nextAlarmUtc = next, firmwareMajor = major, firmwareMinor = minor,
                lastWakeReason = reason, lastWakeUtc = r.u32(), storedEpochs = r.u16(),
                motorCheck = motor,
            )
        }
    }
}

/** Commands written to the control point (0x0005). */
sealed class ControlCommand(val opcode: Int) {
    data class TestBuzz(val intensity: Int, val seconds: Int) : ControlCommand(OP_TEST_BUZZ)
    data object StopBuzz : ControlCommand(OP_STOP_BUZZ)
    /** [flags] (fw 0.10+ only; 0 sends the old 5-byte form): bit 0 = also the latest night's tuning detail. */
    data class LogRead(val fromUtc: Long = 0, val flags: Int = 0) : ControlCommand(OP_LOG_READ) {
        companion object {
            const val FLAG_TUNING = 0x01
        }
    }
    data object LogClear : ControlCommand(OP_LOG_CLEAR)
    data object Dismiss : ControlCommand(OP_DISMISS)
    data object Identify : ControlCommand(OP_IDENTIFY)
    /** Debug (fw 0.9+): run the full alarm wake-up (ramp, buzz, repeats) after [delaySeconds]. */
    data class TestAlarm(val delaySeconds: Int) : ControlCommand(OP_TEST_ALARM)

    fun encode(): ByteArray = when (this) {
        is TestBuzz -> ByteWriter(3).u8(opcode).u8(intensity).u8(seconds).bytes
        is LogRead -> if (flags == 0) ByteWriter(5).u8(opcode).u32(fromUtc).bytes
        else ByteWriter(6).u8(opcode).u32(fromUtc).u8(flags).bytes
        is TestAlarm -> ByteWriter(2).u8(opcode).u8(delaySeconds).bytes
        else -> byteArrayOf(opcode.toByte())
    }

    companion object {
        const val OP_TEST_BUZZ = 0x01
        const val OP_STOP_BUZZ = 0x02
        const val OP_LOG_READ = 0x03
        const val OP_LOG_CLEAR = 0x04
        const val OP_DISMISS = 0x05
        const val OP_IDENTIFY = 0x06
        const val OP_TEST_ALARM = 0x07

        fun decode(b: ByteArray): ControlCommand {
            requireSize(b, 1, "Control command")
            val r = ByteReader(b)
            return when (val op = r.u8()) {
                OP_TEST_BUZZ -> TestBuzz(r.u8(), r.u8())
                OP_STOP_BUZZ -> StopBuzz
                OP_LOG_READ -> LogRead(r.u32(), if (r.remaining >= 1) r.u8() else 0)
                OP_LOG_CLEAR -> LogClear
                OP_DISMISS -> Dismiss
                OP_IDENTIFY -> Identify
                OP_TEST_ALARM -> TestAlarm(r.u8())
                else -> throw ProtocolException("unknown opcode $op")
            }
        }
    }
}

enum class ControlResult(val code: Int, val label: String) {
    OK(0, "OK"),
    UNSUPPORTED(1, "Not supported by this firmware"),
    INVALID_PARAMETER(2, "Invalid parameter"),
    BUSY(3, "Band is busy"),
    NOT_READY(4, "Band is not ready");

    companion object {
        fun fromCode(c: Int) = entries.firstOrNull { it.code == c } ?: UNSUPPORTED
    }
}

/** Indication sent back on the control point: 0x80, request opcode, result. */
data class ControlResponse(val requestOpcode: Int, val result: ControlResult) {
    fun encode(): ByteArray = byteArrayOf(0x80.toByte(), requestOpcode.toByte(), result.code.toByte())

    companion object {
        fun decode(b: ByteArray): ControlResponse {
            requireSize(b, 3, "Control response")
            val r = ByteReader(b)
            val marker = r.u8()
            if (marker != 0x80) throw ProtocolException("not a control response (0x${marker.toString(16)})")
            return ControlResponse(r.u8(), ControlResult.fromCode(r.u8()))
        }
    }
}

/** One accelerometer sample in mg. */
data class MotionSample(val x: Int, val y: Int, val z: Int) {
    /** Length of the vector in mg (about 1000 at rest: gravity). */
    val magnitude: Double get() = kotlin.math.sqrt((x * x + y * y + z * z).toDouble())
}

/** Motion characteristic (0x0008, fw 0.9+): u8 count, then count x (i16 x, y, z) in mg. */
object MotionPacket {
    const val MAX_SAMPLES = 3

    fun encode(samples: List<MotionSample>): ByteArray {
        require(samples.size in 1..MAX_SAMPLES)
        val w = ByteWriter(1 + samples.size * 6).u8(samples.size)
        samples.forEach { w.i16(it.x).i16(it.y).i16(it.z) }
        return w.bytes
    }

    fun decode(b: ByteArray): List<MotionSample> {
        requireSize(b, 1, "Motion")
        val r = ByteReader(b)
        val n = r.u8()
        requireSize(b, 1 + n * 6, "Motion")
        return List(n) { MotionSample(r.i16(), r.i16(), r.i16()) }
    }
}
