package io.github.devonhope.nudgeband.protocol

/** A stretch of epochs with the same stage, for drawing: [start] inclusive, [end] exclusive. */
data class StageRun(val stage: SleepStage, val start: Int, val end: Int) {
    val length get() = end - start
}

/** How a night ended, in words the Sleep page can show. */
enum class WakeKind { SMART, WINDOW_END, STOPPED, EXACT, NONE }

data class WakeSummary(
    val kind: WakeKind,
    /** When the band woke you (or you stopped it); null when the night has no wake event. */
    val utc: Long?,
    /** Minutes from the wake window opening to the wake-up, when both are known. */
    val minutesIntoWindow: Int?,
    val windowStartUtc: Long?,
)

/** One night in the "last 2 weeks" chart: when sleep began and ended, as local clock minutes. */
data class NightBar(
    /** Position of the night in the list given to [SleepView.bars]. */
    val index: Int,
    /** Days before the newest night's evening (0 = newest). */
    val daysAgo: Int,
    /** Minutes from local midnight, negative before midnight (e.g. 23:40 = -20). */
    val onsetMinute: Int,
    val wakeMinute: Int,
    val asleepMinutes: Int,
    val complete: Boolean,
)

/**
 * Shapes a night's analysis for the Sleep page (pure, so it is tested without Android).
 * Local time is passed in as a UTC offset in minutes for a given instant, so daylight saving
 * changes are handled by the caller's time zone.
 */
object SleepView {
    /** Runs of the same stage between [from] and [to]. */
    fun runs(stages: List<SleepStage>, from: Int = 0, to: Int = stages.size): List<StageRun> {
        val out = mutableListOf<StageRun>()
        var i = from.coerceAtLeast(0)
        val end = to.coerceAtMost(stages.size)
        while (i < end) {
            var j = i
            while (j < end && stages[j] == stages[i]) j++
            out += StageRun(stages[i], i, j)
            i = j
        }
        return out
    }

    fun wake(night: SleepLog, a: NightAnalysis): WakeSummary {
        val kind = when (a.woke) {
            LogEventKind.WOKE_LIGHT_SLEEP -> WakeKind.SMART
            LogEventKind.WOKE_WINDOW_END -> WakeKind.WINDOW_END
            LogEventKind.DISMISSED -> WakeKind.STOPPED
            LogEventKind.EXACT_ALARM -> WakeKind.EXACT
            else -> WakeKind.NONE
        }
        val utc = if (kind == WakeKind.NONE) null else a.finalWakeUtc
        val window = night.events.lastOrNull {
            it.kind == LogEventKind.WINDOW_STARTED && (utc == null || it.utc <= utc) && it.utc >= a.bandOnUtc
        }?.utc
        val into = if (utc != null && window != null) ((utc - window) / 60).toInt() else null
        return WakeSummary(kind, utc, into, window)
    }

    /** Minutes from local midnight, -720 (noon before) to 719 (noon after). */
    fun aroundMidnight(utc: Long, offsetMinutes: Int): Int {
        val m = Math.floorMod(utc / 60 + offsetMinutes, 1440L).toInt()
        return if (m >= 720) m - 1440 else m
    }

    /** Local calendar day number of the evening a night belongs to (noon-to-noon). */
    fun eveningDay(utc: Long, offsetMinutes: Int): Long = Math.floorDiv(utc / 60 + offsetMinutes - 720, 1440L)

    /** Bars for the nights of the last [days] evenings, newest evening = daysAgo 0. */
    fun bars(nights: List<NightAnalysis>, offsetMinutes: (Long) -> Int, days: Int = 14): List<NightBar> {
        if (nights.isEmpty()) return emptyList()
        val newest = nights.maxOf { eveningDay(it.onsetUtc, offsetMinutes(it.onsetUtc)) }
        return nights.mapIndexedNotNull { index, a ->
            val ago = (newest - eveningDay(a.onsetUtc, offsetMinutes(a.onsetUtc))).toInt()
            if (ago !in 0 until days) return@mapIndexedNotNull null
            NightBar(
                index,
                ago,
                aroundMidnight(a.onsetUtc, offsetMinutes(a.onsetUtc)),
                aroundMidnight(a.finalWakeUtc, offsetMinutes(a.finalWakeUtc)),
                a.asleepMinutes,
                a.complete,
            )
        }
    }

    /** Clock minutes (0-1439) as minutes from midnight, -720..719, for the chart's usual lines. */
    fun aroundMidnight(clockMinute: Int): Int = if (clockMinute >= 720) clockMinute - 1440 else clockMinute
}
