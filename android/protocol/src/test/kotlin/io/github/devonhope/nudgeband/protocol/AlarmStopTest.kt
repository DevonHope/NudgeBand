package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AlarmStopTest {
    // 2026-12-09 is a Wednesday. Alarm 07:45 UTC every day, 30 min window, buzz 30 s, 5 repeats every 2 min.
    private val alarm = AlarmConfig(enabled = true, days = 0x7F, hour = 7, minute = 45)
    private val day = 1_796_774_400L // 2026-12-09 00:00 UTC
    private val at745 = day + 7 * 3600 + 45 * 60

    @Test fun offeredInTheWindowAndWhileRinging() {
        assertEquals(at745, AlarmStop.scheduledAlarm(alarm, at745 - 20 * 60, 0))
        assertEquals(at745, AlarmStop.scheduledAlarm(alarm, at745 + 60, 0))
        assertEquals(at745, AlarmStop.scheduledAlarm(alarm, at745 + AlarmStop.ringingSeconds(alarm), 0))
    }

    @Test fun notOfferedOutsideIt() {
        assertNull(AlarmStop.scheduledAlarm(alarm, at745 - 40 * 60, 0))
        assertNull(AlarmStop.scheduledAlarm(alarm, at745 + AlarmStop.ringingSeconds(alarm) + 1, 0))
        assertNull(AlarmStop.scheduledAlarm(alarm.copy(enabled = false), at745, 0))
        assertNull(AlarmStop.scheduledAlarm(null, at745, 0))
    }

    @Test fun ringingTimeCountsRepeats() {
        assertEquals(30L + 5 * (120 + 30), AlarmStop.ringingSeconds(alarm))
        assertEquals(30L, AlarmStop.ringingSeconds(alarm.copy(repeatMinutes = 0)))
    }

    @Test fun connectedBandStatusDecides() {
        val ringing = BandStatus(state = BandState.WAKING, lastWakeUtc = at745 - 300)
        assertTrue(AlarmStop.shouldOffer(ringing, alarm, at745 - 290, 0, 0))
        val tracking = BandStatus(state = BandState.TRACKING, nextAlarmUtc = at745)
        assertFalse(AlarmStop.shouldOffer(tracking, alarm, at745 - 10 * 60, 0, 0))
        val window = BandStatus(state = BandState.IN_WINDOW, nextAlarmUtc = at745)
        assertTrue(AlarmStop.shouldOffer(window, alarm, at745 - 10 * 60, 0, 0))
    }

    @Test fun onePopupPerAlarm() {
        assertFalse(AlarmStop.shouldOffer(null, alarm, at745 + 60, 0, stoppedAlarmUtc = at745))
        assertTrue(AlarmStop.shouldOffer(null, alarm, at745 + 60, 0, stoppedAlarmUtc = at745 - 86400))
    }

    @Test fun bandDoneMeansThisAlarmIsFinished() {
        // Band says DONE while connected: the app remembers this alarm, so a later link drop
        // doesn't bring the popup back from the schedule.
        val done = BandStatus(state = BandState.DONE)
        val finished = AlarmStop.finishedAlarm(done, alarm, at745 + 200, 0)
        assertEquals(at745, finished)
        assertFalse(AlarmStop.shouldOffer(null, alarm, at745 + 300, 0, stoppedAlarmUtc = finished!!))
        // Paused between buzzes is still active, and nothing is finished.
        val paused = BandStatus(state = BandState.WAITING_TO_REPEAT, lastWakeUtc = at745)
        assertNull(AlarmStop.finishedAlarm(paused, alarm, at745 + 60, 0))
        assertTrue(AlarmStop.shouldOffer(paused, alarm, at745 + 60, 0, 0))
        assertNull(AlarmStop.finishedAlarm(null, alarm, at745 + 60, 0))
    }
}
