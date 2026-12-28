package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class ScorerTest {
    @Test fun thresholdIs300DuringWarmUpThenTracksMedian() {
        val quiet = List(19) { 50 }
        assertEquals(300, SleepScorer.thresholds(quiet).last())
        // Median 200 after warm-up -> 3 x 200 = 600.
        val busier = List(40) { 200 }
        assertEquals(600, SleepScorer.thresholds(busier).last())
        // No-data epochs don't count toward the median or the warm-up.
        val gaps = List(30) { if (it % 2 == 0) LogPacket.NO_DATA else 500 }
        assertEquals(300, SleepScorer.thresholds(gaps).last())
    }

    @Test fun lightNeedsFourOfLastSixInsideWindow() {
        val epochs = (0 until 100).map { Epoch(it * 30L, 40) }.toMutableList()
        val alarm = 100 * 30L
        val cfg = AlarmConfig(enabled = true, windowMinutes = 30) // window = epochs 40..99
        // Three big epochs just before the window and one inside: only 1 inside counts.
        for (i in 37..40) epochs[i] = epochs[i].copy(activity = 900)
        assertEquals(WakeReason.WINDOW_ENDED, AlarmSchedule.decideWake(epochs, alarm, cfg).reason)
        // Turning over (two in a row) is not enough.
        epochs[60] = epochs[60].copy(activity = 900)
        epochs[61] = epochs[61].copy(activity = 900)
        assertEquals(WakeReason.WINDOW_ENDED, AlarmSchedule.decideWake(epochs, alarm, cfg).reason)
        // Four of six inside the window: wake after epoch 55.
        for (i in listOf(50, 51, 53, 55)) epochs[i] = epochs[i].copy(activity = 900)
        val d = AlarmSchedule.decideWake(epochs, alarm, cfg)
        assertEquals(WakeReason.LIGHT_SLEEP, d.reason)
        assertEquals(56 * 30L, d.utc)
    }

    @Test fun windowZeroIsExact() {
        val epochs = (0 until 10).map { Epoch(it * 30L, 5000) }
        assertEquals(WakeReason.EXACT_ALARM, AlarmSchedule.decideWake(epochs, 300, AlarmConfig(windowMinutes = 0)).reason)
    }

    @Test fun oneBigEpochIsNotAwake() {
        // Worn and still ~460, one turn-over epoch: not 3 minutes of "awake".
        val a = List(60) { 460 }.toMutableList()
        a[30] = 15000
        val st = SleepScorer.stages(a)
        assertEquals(0, st.count { it == SleepStage.AWAKE })
        // Sustained movement is.
        for (i in 40..44) a[i] = 5000
        assertEquals(SleepStage.AWAKE, SleepScorer.stages(a)[44])
    }

    @Test fun lowFloorAfterTheNightIsOffWrist() {
        // First real night: ~460 worn, then ~250 once the band was off the wrist.
        val a = List(200) { 460 } + List(60) { 250 }
        val st = SleepScorer.stages(a)
        assertEquals(SleepStage.SETTLED, st[100])
        assertEquals(SleepStage.OFF_WRIST, st[240])
        assertEquals(0, st.subList(0, 185).count { it == SleepStage.OFF_WRIST })
        val s = SleepScorer.summarize(SleepLog(30, a.mapIndexed { i, v -> Epoch(i * 30L, v) }, emptyList()))
        assertEquals(true, s.offWristMinutes in 25..35)
        // A very still sleeper (floor under 300) is never marked off the wrist.
        val still = List(200) { 50 } + List(60) { 10 }
        assertEquals(0, SleepScorer.stages(still).count { it == SleepStage.OFF_WRIST })
    }
}
