package io.github.devonhope.nudgeband.protocol

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OneOffAlarmTest {
    private val fri = LocalDate.of(2026, 12, 11)
    private fun utc(d: LocalDate, h: Int, m: Int, offset: Int = 0) =
        d.atTime(h, m).toEpochSecond(ZoneOffset.ofTotalSeconds(offset * 60))
    private val weekdays0745 = AlarmConfig(enabled = true, days = 0b0011111, hour = 7, minute = 45)
    private val oneOff0515 = OneOffAlarm(set = true, date = fri, hour = 5, minute = 15)

    @Test fun encodesLikeTheFirmware() {
        val b = oneOff0515.encode()
        assertEquals(OneOffAlarm.SIZE, b.size)
        assertEquals(listOf(1, 3, 0xEA, 0x07, 12, 11, 5, 15), b.map { it.toInt() and 0xFF })
        assertEquals(oneOff0515, OneOffAlarm.decode(b))
        // Cancel: flags 0.
        assertEquals(0, OneOffAlarm.NONE.encode()[1].toInt())
        assertEquals(OneOffAlarm.NONE, OneOffAlarm.decode(OneOffAlarm.NONE.encode()))
    }

    @Test fun doneFlagIsReadButNeverWritten() {
        val b = oneOff0515.encode()
        b[1] = (b[1].toInt() or OneOffAlarm.FLAG_DONE).toByte()
        val read = OneOffAlarm.decode(b)
        assertTrue(read.done)
        assertTrue(read.sameAs(oneOff0515))
        assertEquals(3, read.encode()[1].toInt())
    }

    @Test fun mockBandRefusesDoneAndBadDates() {
        val band = MockBand()
        val b = oneOff0515.encode()
        b[1] = 7
        assertEquals(MockBand.Att.VALUE_NOT_ALLOWED, band.write(NudgeUuids.ONE_OFF, b))
        val bad = oneOff0515.encode()
        bad[5] = 32
        assertEquals(MockBand.Att.VALUE_NOT_ALLOWED, band.write(NudgeUuids.ONE_OFF, bad))
        assertEquals(MockBand.Att.OK, band.write(NudgeUuids.ONE_OFF, oneOff0515.encode()))
        assertEquals(oneOff0515, OneOffAlarm.decode(band.read(NudgeUuids.ONE_OFF)))
    }

    /** 2026-12-11: one-off 05:15 replaces that Friday's 07:45; Monday's 07:45 is next after it. */
    @Test fun oneOffReplacesThatDaysRegularAlarm() {
        val thuNight = utc(fri, 0, 0) - 2 * 3600
        assertEquals(AlarmSchedule.Plan(utc(fri, 5, 15), true), AlarmSchedule.planNext(weekdays0745, oneOff0515, thuNight, 0))
        val done = oneOff0515.copy(done = true)
        val mon = utc(fri.plusDays(3), 7, 45)
        assertEquals(AlarmSchedule.Plan(mon, false), AlarmSchedule.planNext(weekdays0745, done, utc(fri, 6, 15), 0, utc(fri, 5, 15)))
        // Even without the done time.
        assertEquals(AlarmSchedule.Plan(mon, false), AlarmSchedule.planNext(weekdays0745, done, utc(fri, 6, 15), 0))
    }

    @Test fun noSecondRegularAlarmTheSameDay() {
        val wokeAt = utc(fri, 7, 45)
        val later = weekdays0745.copy(hour = 8, minute = 30)
        assertEquals(utc(fri.plusDays(3), 8, 30), AlarmSchedule.planNext(later, null, wokeAt + 300, 0, wokeAt)?.utc)
        val nap = OneOffAlarm(set = true, date = fri, hour = 14, minute = 0)
        assertEquals(AlarmSchedule.Plan(utc(fri, 14, 0), true), AlarmSchedule.planNext(weekdays0745, nap, wokeAt + 3600, 0, wokeAt))
    }

    @Test fun regularAlarmOffStillRingsTheOneOff() {
        val off = weekdays0745.copy(enabled = false)
        assertEquals(utc(fri, 5, 15, -300), AlarmSchedule.planNext(off, oneOff0515, utc(fri, 0, 0), -300)?.utc)
        assertNull(AlarmSchedule.planNext(off, oneOff0515.copy(done = true), utc(fri, 12, 0), -300))
    }

    @Test fun oneOffSyncRules() {
        val now = utc(fri, 0, 0) - 3600
        // Band wins without an app change.
        assertEquals(OneOffSyncAction.UseBand(OneOffAlarm.NONE), decideOneOffSync(oneOff0515, false, OneOffAlarm.NONE, now, 0))
        // Set offline and still ahead: sent.
        assertEquals(OneOffSyncAction.SendToBand(oneOff0515), decideOneOffSync(oneOff0515, true, OneOffAlarm.NONE, now, 0))
        // Set offline but already passed: dropped, band kept.
        assertEquals(OneOffSyncAction.UseBand(OneOffAlarm.NONE), decideOneOffSync(oneOff0515, true, OneOffAlarm.NONE, utc(fri, 6, 0), 0))
        // Cancelled offline: sent.
        assertEquals(OneOffSyncAction.SendToBand(OneOffAlarm.NONE), decideOneOffSync(OneOffAlarm.NONE, true, oneOff0515, now, 0))
        // Same alarm, band marked it done: keep the band's.
        val done = oneOff0515.copy(done = true)
        assertEquals(OneOffSyncAction.UseBand(done), decideOneOffSync(oneOff0515, true, done, now, 0))
        // Old firmware.
        assertEquals(OneOffSyncAction.None, decideOneOffSync(oneOff0515, true, null, now, 0))
    }

    @Test fun pending() {
        assertTrue(oneOff0515.pending(utc(fri, 5, 0), 0))
        assertFalse(oneOff0515.pending(utc(fri, 5, 15), 0))
        assertFalse(oneOff0515.copy(done = true).pending(utc(fri, 5, 0), 0))
        assertFalse(OneOffAlarm.NONE.pending(0, 0))
    }
}
