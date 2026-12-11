package io.github.devonhope.nudgeband.protocol

import java.time.Instant
import java.time.ZoneOffset

/**
 * When the app offers "Stop alarm" (a popup on any tab): while the band's alarm is in its wake
 * window or ringing. Connected, the band's Status says so. Not connected (yet), the app goes by
 * the alarm it saved, so the popup is there the moment the app opens, before the band answers.
 */
object AlarmStop {
    /** Band states where Dismiss stops or skips the alarm. */
    fun isActive(state: BandState): Boolean =
        state == BandState.IN_WINDOW || state == BandState.WAKING || state == BandState.WAITING_TO_REPEAT

    /** Longest the band keeps buzzing for one alarm if nobody dismisses it (first buzz + repeats). */
    fun ringingSeconds(a: AlarmConfig): Long =
        a.buzzSeconds + (if (a.repeatMinutes == 0) 0L else a.maxRepeats.toLong() * (a.repeatMinutes * 60L + a.buzzSeconds))

    /**
     * The alarm (UTC) that may be in its window or ringing at [nowUtc] by the schedule alone, or
     * null. Used to key the popup (one per alarm) and while the band isn't connected.
     */
    fun scheduledAlarm(a: AlarmConfig?, nowUtc: Long, offsetMinutes: Int): Long? {
        if (a == null || !a.enabled) return null
        val window = if (a.smartWake) a.windowMinutes * 60L else 0L
        AlarmSchedule.nextAlarmUtc(a, nowUtc, offsetMinutes)?.let { next ->
            if (window > 0 && nowUtc >= next - window) return next
        }
        val prev = AlarmSchedule.previousAlarmUtc(a, nowUtc, offsetMinutes)
        val day = Instant.ofEpochSecond(prev).atOffset(ZoneOffset.ofTotalSeconds(offsetMinutes * 60)).dayOfWeek.value
        // A smart wake can start buzzing up to the whole window early.
        if (a.isOnDay(day) && nowUtc <= prev + ringingSeconds(a)) return prev
        return null
    }

    /**
     * Should the app show "Stop alarm"? [status] is null while not connected. [stoppedAlarmUtc]
     * is the alarm the user already stopped or waved away (no second popup for it).
     */
    fun shouldOffer(status: BandStatus?, alarm: AlarmConfig?, nowUtc: Long, offsetMinutes: Int, stoppedAlarmUtc: Long): Boolean {
        val key = alarmKey(status, alarm, nowUtc, offsetMinutes) ?: return false
        return key != stoppedAlarmUtc
    }

    /**
     * The alarm (UTC) the band has finished with, or null. When the connected band says DONE
     * (stopped, or rang out), the app remembers the scheduled alarm as stopped, so a link drop
     * later doesn't bring the popup back from the schedule alone (device test 2026-12-09).
     */
    fun finishedAlarm(status: BandStatus?, alarm: AlarmConfig?, nowUtc: Long, offsetMinutes: Int): Long? {
        if (status?.state != BandState.DONE) return null
        return scheduledAlarm(alarm, nowUtc, offsetMinutes)
    }

    /** Which alarm a popup is for (UTC), or null if nothing is in its window or ringing. */
    fun alarmKey(status: BandStatus?, alarm: AlarmConfig?, nowUtc: Long, offsetMinutes: Int): Long? {
        if (status != null) {
            if (!isActive(status.state)) return null
            return when (status.state) {
                BandState.IN_WINDOW -> status.nextAlarmUtc
                else -> scheduledAlarm(alarm, nowUtc, offsetMinutes) ?: status.lastWakeUtc
            }
        }
        return scheduledAlarm(alarm, nowUtc, offsetMinutes)
    }
}
