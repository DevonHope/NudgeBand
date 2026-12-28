package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Synthetic nights shaped like the real ones (worn and still ~480 mg, off the wrist ~330,
 * turn-overs 5,000-40,000). No real nights in the repo: they are personal data.
 */
class SleepAnalyzerTest {
    private val ep = 30L
    private val t0 = 1_800_000_000L

    private fun log(a: List<Int>, vararg events: Pair<Int, LogEventKind>) = SleepLog(
        30,
        a.mapIndexed { i, v -> Epoch(t0 + i * ep, v) },
        events.map { (i, k) -> LogPacket.Event(0, t0 + i * ep, k, 0) },
    )

    /** 30 min awake, 7 h asleep with a turn-over every 20 min and a restless spell every 90 min. */
    private fun night(lead: List<Int> = emptyList()): MutableList<Int> {
        val a = lead.toMutableList()
        repeat(60) { a += if (it % 2 == 0) 9000 else 2500 }
        repeat(840) { i ->
            a += when {
                i % 180 in 120..139 && i % 4 == 0 -> 12000 // restless spell: a move every 2 min for 10 min
                i % 40 == 20 -> 20000 // single turn-over
                else -> 450 + (i * 37) % 60
            }
        }
        return a
    }

    @Test fun stagesOfATypicalNight() {
        val a = night()
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.WOKE_LIGHT_SLEEP))
        assertNotNull(r)
        assertTrue(r.baseline in 450..510, "baseline ${r.baseline}")
        assertTrue(r.periodStart in 60..63, "onset index ${r.periodStart}")
        assertEquals(SleepStage.AWAKE, r.stages[10])
        // A single turn-over far from a spell stays settled sleep.
        assertEquals(SleepStage.SETTLED, r.stages[60 + 20 + 5])
        assertEquals(SleepStage.SETTLED, r.stages[60 + 20])
        // The spells are restless, not awake.
        assertEquals(SleepStage.RESTLESS, r.stages[60 + 130])
        assertEquals(0, r.awakenings)
        assertEquals(0, r.awakeMinutes)
        assertTrue(r.restlessSpells in 4..5, "spells ${r.restlessSpells}")
        assertTrue(r.restlessMinutes in 25..45, "restless ${r.restlessMinutes}")
        assertTrue(r.longestSettledMinutes >= 30)
        assertTrue(r.efficiency > 0.99)
        assertTrue(r.complete)
        assertEquals(LogEventKind.WOKE_LIGHT_SLEEP, r.woke)
    }

    @Test fun sustainedMovementInTheNightIsAnAwakening() {
        val a = night()
        for (i in 400..411) a[i] = 8000 // 6 min of non-stop movement
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.DISMISSED))!!
        assertEquals(1, r.awakenings)
        assertEquals(1, r.longAwakenings)
        assertTrue(r.awakeMinutes in 6..9, "awake ${r.awakeMinutes}")
        assertTrue(r.periodMinutes - (r.asleepMinutes + r.awakeMinutes) in 0..1)
    }

    @Test fun bandNotOnYetAtNightStart() {
        // Night start fired at a set time, band lying still on the nightstand for an hour.
        val a = night(lead = List(120) { 330 + it % 20 })
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.WOKE_WINDOW_END))!!
        assertEquals(SleepStage.OFF_WRIST, r.stages[50])
        assertTrue(r.periodStart >= 180, "onset index ${r.periodStart}")
        assertEquals(t0 + 120 * ep, r.bandOnUtc)
        assertTrue(r.settlingMinutes in 30..32)
    }

    @Test fun bandNotOnYetEvenWhenNearlyAsHighAsSleep() {
        // Two real lead-ins sat at 85-87 % of the sleeping level, with a stray bump, for 1.5 h.
        val lead = List(180) { if (it == 90) 6000 else 415 + it % 20 }
        val a = night(lead = lead)
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.WOKE_LIGHT_SLEEP))!!
        assertEquals(SleepStage.OFF_WRIST, r.stages[30])
        assertEquals(SleepStage.OFF_WRIST, r.stages[170])
        assertEquals(t0 + 180 * ep, r.bandOnUtc)
        assertTrue(r.periodStart >= 240, "onset index ${r.periodStart}")
    }

    @Test fun lateFirstMovementIsNotALeadIn() {
        // 3 h+ of quiet before any sustained movement: treated as sleep, not a band on the table.
        val lead = List(400) { if (it % 40 == 20) 20000 else 420 + it % 20 }
        val a = night(lead = lead)
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.WOKE_LIGHT_SLEEP))!!
        assertEquals(t0, r.bandOnUtc)
    }

    @Test fun stillWearerIsNeverOffWrist() {
        // A night median under 300 never triggers the off-wrist rules.
        val a = List(200) { 50 } + List(200) { 10 }
        assertFalse(SleepAnalyzer.stages(a).any { it == SleepStage.OFF_WRIST })
    }

    @Test fun nightWithoutWakeEventIsIncomplete() {
        val a = night().subList(0, 600)
        val r = SleepAnalyzer.analyse(log(a))!!
        assertFalse(r.complete)
        assertNull(r.woke)
        assertTrue(r.finalWakeUtc <= t0 + 600 * ep)
    }

    @Test fun noSleepNoAnalysis() {
        val a = List(200) { if (it % 2 == 0) 9000 else 400 }
        assertNull(SleepAnalyzer.analyse(log(a)))
    }

    @Test fun noDataEpochsDoNotBreakSleep() {
        val a = night()
        for (i in 300..303) a[i] = LogPacket.NO_DATA // buzz test
        val r = SleepAnalyzer.analyse(log(a, a.size - 1 to LogEventKind.WOKE_LIGHT_SLEEP))!!
        assertEquals(SleepStage.NO_DATA, r.stages[301])
        assertTrue(r.periodStart in 60..63)
    }
}
