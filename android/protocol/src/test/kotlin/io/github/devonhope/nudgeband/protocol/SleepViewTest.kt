package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Made-up nights only (real nights are personal data). */
class SleepViewTest {
    private val t0 = 1_800_000_000L

    @Test fun runsMergeEqualStages() {
        val s = SleepStage.SETTLED
        val r = SleepStage.RESTLESS
        val runs = SleepView.runs(listOf(s, s, r, r, r, s, SleepStage.AWAKE))
        assertEquals(
            listOf(StageRun(s, 0, 2), StageRun(r, 2, 5), StageRun(s, 5, 6), StageRun(SleepStage.AWAKE, 6, 7)),
            runs,
        )
        assertEquals(listOf(StageRun(r, 3, 5)), SleepView.runs(listOf(s, s, r, r, r, s), 3, 5))
    }

    @Test fun aroundMidnightIsNegativeBeforeMidnight() {
        // t0 is 2027-01-15 08:00 UTC; at UTC-5 that is 03:00.
        assertEquals(180, SleepView.aroundMidnight(t0, -300))
        assertEquals(-60, SleepView.aroundMidnight(t0 - 4 * 3600, -300)) // 23:00
        assertEquals(-60, SleepView.aroundMidnight(1380))
        assertEquals(450, SleepView.aroundMidnight(450))
    }

    private fun night(startUtc: Long, events: List<Pair<Int, LogEventKind>>): SleepLog {
        val a = MutableList(960) { i -> if (i < 40 || i % 45 == 0) 9000 else 480 }
        return SleepLog(
            30,
            a.mapIndexed { i, v -> Epoch(startUtc + i * 30L, v) },
            events.map { (i, k) -> LogPacket.Event(0, startUtc + i * 30L, k, 0) },
        )
    }

    @Test fun smartWakeCountsMinutesIntoWindow() {
        val n = night(t0, listOf(900 to LogEventKind.WINDOW_STARTED, 920 to LogEventKind.WOKE_LIGHT_SLEEP))
        val a = SleepAnalyzer.analyse(n)!!
        val w = SleepView.wake(n, a)
        assertEquals(WakeKind.SMART, w.kind)
        assertEquals(10, w.minutesIntoWindow)
        assertEquals(t0 + 920 * 30, w.utc)
    }

    @Test fun nightWithoutWakeEventIsNone() {
        val n = night(t0, emptyList())
        val w = SleepView.wake(n, SleepAnalyzer.analyse(n)!!)
        assertEquals(WakeKind.NONE, w.kind)
        assertNull(w.utc)
        assertNull(w.minutesIntoWindow)
    }

    @Test fun barsPlaceNightsByEvening() {
        val offset = { _: Long -> -300 }
        // Nights starting 22:00 local on three evenings, the middle one missing.
        val start = t0 + 19 * 3600 // 22:00 at UTC-5
        val nights = listOf(0, 2, 3).map { d ->
            SleepAnalyzer.analyse(night(start + d * 86_400L, listOf(950 to LogEventKind.WOKE_WINDOW_END)))!!
        }
        val bars = SleepView.bars(nights, offset)
        assertEquals(listOf(3, 1, 0), bars.map { it.daysAgo })
        assertEquals(listOf(0, 1, 2), bars.map { it.index })
        bars.forEach {
            assertEquals(true, it.onsetMinute < 0, "onset before midnight")
            assertEquals(true, it.wakeMinute in 300..420, "wake in the morning")
        }
        // Older than the chart: dropped.
        assertEquals(1, SleepView.bars(nights, offset, days = 1).size)
    }
}
