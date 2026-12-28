package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SleepProfileTest {
    private val day = 1_796_774_400L // 2026-12-09 00:00 UTC
    private val epoch = SleepScorer.EPOCH_SECONDS

    /**
     * One synthetic night: in bed 22:30 (UTC, offset 0), 30 min awake, then 7 h asleep (quiet 50 mg
     * with a 5 min restless spell every 90 min), woken in light sleep at 06:00.
     */
    private fun night(k: Int): SleepLog {
        val start = day + k * 86_400L - 90 * 60
        val epochs = mutableListOf<Epoch>()
        repeat(60) { epochs += Epoch(start + it * epoch, 2000) }
        repeat(840) { i ->
            val burst = i >= 80 && (i - 80) % 180 < 10
            epochs += Epoch(start + (60 + i) * epoch, if (burst) 800 else 50)
        }
        val wake = start + 900L * epoch
        return SleepLog(epoch, epochs, listOf(LogPacket.Event(0, wake, LogEventKind.WOKE_LIGHT_SLEEP, 0)))
    }

    private fun all(n: Int): SleepLog {
        val nights = (0 until n).map { night(it) }
        return SleepLog(epoch, nights.flatMap { it.epochs }, nights.flatMap { it.events })
    }

    @Test fun oneNight() {
        val f = SleepProfile.analyse(night(0))
        assertNotNull(f)
        // 23:00 after 30 min awake, plus the minute that stays awake after a long spell.
        assertTrue(f.onsetUtc!! - (day - 60 * 60) in 0..120, "onset ${f.onsetUtc}")
        assertEquals(day + 6 * 3600, f.wakeUtc)
        assertEquals(LogEventKind.WOKE_LIGHT_SLEEP, f.woke)
        assertTrue(f.asleepMinutes!! in 418..420)
        assertTrue(f.complete)
        // 5 min of non-stop movement every 90 min counts as awake: 5 after onset.
        assertEquals(5, f.awakenings)
        assertEquals(50, f.quietMedian)
        assertTrue(f.cycleMinutes!! in 85..95, "cycle ${f.cycleMinutes}")
    }

    @Test fun profileFromThreeNights() {
        val p = SleepProfile.build(all(3), 0, day + 3 * 86_400L)
        assertEquals(3, p.nightsUsed)
        assertTrue(p.ready)
        assertTrue(p.typicalOnsetMinute!! in 23 * 60..23 * 60 + 2)
        assertEquals(6 * 60, p.typicalWakeMinute)
        assertTrue(p.typicalAsleepMinutes!! in 418..420)
        assertTrue(p.typicalSleptMinutes!! < p.typicalAsleepMinutes!!)
        assertEquals(0, p.wakeSpreadMinutes)
        assertEquals(0, p.onsetSpreadMinutes)
        assertEquals(50, p.quietBaseline)
        assertTrue(p.suggestedFloor in SleepProfile.FLOOR_MIN..SleepProfile.FLOOR_MAX)
        assertTrue(p.cycleMinutes!! in 85..95)
    }

    @Test fun notReadyWithFewNights() {
        val p = SleepProfile.build(all(2), 0, day)
        assertEquals(2, p.nightsUsed)
        assertFalse(p.ready)
        assertFalse(SleepProfile.build(SleepLog(epoch, emptyList(), emptyList()), 0, day).ready)
    }

    @Test fun bedtimeAcrossMidnight() {
        // Onset 23:00 UTC seen at offset +120 is 01:00 local; the median must not wrap to noon.
        val p = SleepProfile.build(all(3), 120, day)
        assertTrue(p.typicalOnsetMinute!! in 60..62)
        assertEquals(8 * 60, p.typicalWakeMinute)
    }

    @Test fun encodeRoundTrip() {
        val p = SleepProfile.build(all(3), 0, day)
        assertEquals(p, SleepProfile.decode(p.encode()))
        assertEquals(null, SleepProfile.decode("garbage"))
        // Version 1 files (before the new measures) still load.
        val v1 = SleepProfile.decode("version=1\nnights=3\nquiet=50\nfloor=300\n")
        assertEquals(3, v1?.nightsUsed)
        assertEquals(null, v1?.typicalSleptMinutes)
    }
}
