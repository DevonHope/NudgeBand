package io.github.devonhope.nudgeband.protocol

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Works out alarm times from an [AlarmConfig], in the band's local time (UTC + offset). */
object AlarmSchedule {
    /** UTC seconds of the next alarm time strictly after [nowUtc], or null if the alarm is off. */
    fun nextAlarmUtc(config: AlarmConfig, nowUtc: Long, offsetMinutes: Int): Long? {
        if (!config.enabled) return null
        val offset = ZoneOffset.ofTotalSeconds(offsetMinutes * 60)
        val now = LocalDateTime.ofInstant(Instant.ofEpochSecond(nowUtc), offset)
        for (dayAhead in 0..7) {
            val day = now.toLocalDate().plusDays(dayAhead.toLong())
            val candidate = day.atTime(config.hour, config.minute)
            if (candidate.isAfter(now) && config.isOnDay(day.dayOfWeek.value)) {
                return candidate.toEpochSecond(offset)
            }
        }
        return null
    }

    data class Plan(val utc: Long, val oneOff: Boolean)

    /**
     * The firmware's choice of the next alarm (fw 0.11, alarm_plan_next): the regular alarm skips
     * the one-off's date and the rest of the day of [doneUtc] (the last alarm that woke you); the
     * one-off rings if set, not done, and after now and [doneUtc]. Earliest wins; null = none.
     */
    fun planNext(config: AlarmConfig, oneOff: OneOffAlarm?, nowUtc: Long, offsetMinutes: Int, doneUtc: Long = 0): Plan? {
        val offset = ZoneOffset.ofTotalSeconds(offsetMinutes * 60)
        val from = LocalDateTime.ofInstant(Instant.ofEpochSecond(maxOf(nowUtc, doneUtc)), offset)
        val skipOneOff = oneOff?.takeIf { it.set }?.date
        val skipDone = if (doneUtc > 0) LocalDateTime.ofInstant(Instant.ofEpochSecond(doneUtc), offset).toLocalDate() else null
        var regular: Long? = null
        if (config.enabled) {
            for (dayAhead in 0..9) {
                val day = from.toLocalDate().plusDays(dayAhead.toLong())
                val candidate = day.atTime(config.hour, config.minute)
                if (!candidate.isAfter(from) || day == skipOneOff || day == skipDone) continue
                if (!config.isOnDay(day.dayOfWeek.value)) continue
                regular = candidate.toEpochSecond(offset)
                break
            }
        }
        val one = oneOff?.takeIf { it.set && !it.done }?.utc(offsetMinutes)?.takeIf { it > nowUtc && it > doneUtc }
        return when {
            one != null && (regular == null || one <= regular) -> Plan(one, true)
            regular != null -> Plan(regular, false)
            else -> null
        }
    }

    /** UTC seconds of the most recent alarm time at or before [nowUtc] (ignores the days mask). */
    fun previousAlarmUtc(config: AlarmConfig, nowUtc: Long, offsetMinutes: Int): Long {
        val offset = ZoneOffset.ofTotalSeconds(offsetMinutes * 60)
        val now = LocalDateTime.ofInstant(Instant.ofEpochSecond(nowUtc), offset)
        var candidate = now.toLocalDate().atTime(config.hour, config.minute)
        if (candidate.isAfter(now)) candidate = candidate.minusDays(1)
        return candidate.toEpochSecond(offset)
    }

    data class WakeDecision(val utc: Long, val reason: WakeReason)

    /**
     * Decides when the band would have woken you, given a night of epochs and the alarm time,
     * using the firmware's rule: the first epoch in the window where 4 of the last 6 window epochs
     * reach the night's threshold; otherwise the alarm time.
     */
    fun decideWake(epochs: List<Epoch>, alarmUtc: Long, config: AlarmConfig): WakeDecision {
        if (!config.smartWake || config.windowMinutes == 0) return WakeDecision(alarmUtc, WakeReason.EXACT_ALARM)
        val windowStart = alarmUtc - config.windowMinutes * 60L
        val activity = epochs.map { it.activity }
        val thresholds = SleepScorer.thresholds(activity)
        val firstInWindow = epochs.indexOfFirst { it.utc >= windowStart }
        if (firstInWindow < 0) return WakeDecision(alarmUtc, WakeReason.WINDOW_ENDED)
        for (i in firstInWindow until epochs.size) {
            if (epochs[i].utc >= alarmUtc) break
            if (SleepScorer.isLight(activity, i, thresholds[i], firstAllowed = firstInWindow)) {
                return WakeDecision(epochs[i].utc + SleepScorer.EPOCH_SECONDS, WakeReason.LIGHT_SLEEP)
            }
        }
        return WakeDecision(alarmUtc, WakeReason.WINDOW_ENDED)
    }
}
