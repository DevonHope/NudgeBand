package io.github.devonhope.nudgeband.protocol

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What one stored night looked like (docs/sleep-profile.md, section 3). Times are UTC seconds.
 */
data class NightFacts(
    val startUtc: Long,
    /** First moment after which 20 minutes stay below the night's light-sleep threshold. */
    val onsetUtc: Long?,
    /** The band's wake event (light sleep, alarm time or dismiss), else the last epoch. */
    val wakeUtc: Long,
    val woke: LogEventKind?,
    /** Median and 90th percentile of activity between onset and wake (mg per epoch). */
    val quietMedian: Int,
    val quiet90: Int,
    /** Share of worn epochs between onset and wake in the Restless stage (as on the night card). */
    val restlessShare: Double,
    /** Spacing of restless spells, from the activity's autocorrelation; null if unclear. */
    val cycleMinutes: Int?,
) {
    val asleepMinutes: Int? get() = onsetUtc?.let { ((wakeUtc - it) / 60).toInt() }
}

/**
 * The wearer's sleep profile, learned on the phone from every stored night (median of nights, so
 * one bad night doesn't swing it). Shown on the Sleep tab for now; the "Wake tuning" values for the
 * band (floor, quiet baseline, cycle) are worked out here so the next step can send them.
 */
data class SleepProfile(
    val nightsUsed: Int,
    /** Local clock minutes after midnight (0-1439). */
    val typicalOnsetMinute: Int?,
    val typicalWakeMinute: Int?,
    val typicalAsleepMinutes: Int?,
    /** How much bedtime moves night to night (standard deviation, minutes). */
    val onsetSpreadMinutes: Int?,
    val quietBaseline: Int,
    /** Suggested light-sleep floor: about 5 % of quiet-sleep epochs above it, 150-1000 mg. */
    val suggestedFloor: Int,
    val cycleMinutes: Int?,
    val restlessShare: Double,
    val builtAtUtc: Long,
) {
    /** True once there are enough nights to trust it. */
    val ready get() = nightsUsed >= MIN_NIGHTS

    /** Plain `key=value` lines, for the app's file. */
    fun encode(): String = buildString {
        fun put(k: String, v: Any?) = append("$k=${v ?: ""}\n")
        put("version", 1)
        put("nights", nightsUsed)
        put("onset", typicalOnsetMinute)
        put("wake", typicalWakeMinute)
        put("asleep", typicalAsleepMinutes)
        put("spread", onsetSpreadMinutes)
        put("quiet", quietBaseline)
        put("floor", suggestedFloor)
        put("cycle", cycleMinutes)
        put("restless", restlessShare)
        put("built", builtAtUtc)
    }

    companion object {
        const val MIN_NIGHTS = 3
        const val MAX_NIGHTS = 14
        const val FLOOR_MIN = 150
        const val FLOOR_MAX = 1000
        private const val ONSET_QUIET_EPOCHS = 40 // 20 min
        private const val CYCLE_MIN_LAG = 120 // 60 min of 30 s epochs
        private const val CYCLE_MAX_LAG = 240 // 120 min
        private const val SMOOTH = 10 // 5 min moving average

        private val WAKE_EVENTS = setOf(
            LogEventKind.WOKE_LIGHT_SLEEP, LogEventKind.WOKE_WINDOW_END,
            LogEventKind.DISMISSED, LogEventKind.EXACT_ALARM,
        )

        fun decode(text: String): SleepProfile? = runCatching {
            val m = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            if (m["version"] != "1") return null
            fun int(k: String) = m[k]?.takeIf { it.isNotEmpty() }?.toInt()
            SleepProfile(
                nightsUsed = int("nights") ?: 0,
                typicalOnsetMinute = int("onset"),
                typicalWakeMinute = int("wake"),
                typicalAsleepMinutes = int("asleep"),
                onsetSpreadMinutes = int("spread"),
                quietBaseline = int("quiet") ?: 0,
                suggestedFloor = int("floor") ?: SleepScorer.MIN_THRESHOLD_MG,
                cycleMinutes = int("cycle"),
                restlessShare = m["restless"]?.toDoubleOrNull() ?: 0.0,
                builtAtUtc = m["built"]?.toLongOrNull() ?: 0,
            )
        }.getOrNull()

        /** Facts for one night (one entry of [SleepLog.nights]). */
        fun analyse(night: SleepLog): NightFacts? {
            val epochs = night.epochs
            if (epochs.isEmpty()) return null
            val activity = epochs.map { it.activity }
            val stages = SleepScorer.stages(activity)

            val wakeEvent = night.events.firstOrNull { it.kind in WAKE_EVENTS && it.utc >= epochs.first().utc }
            val wakeUtc = wakeEvent?.utc ?: (epochs.last().utc + night.epochSeconds)
            val wakeIndex = epochs.indexOfLast { it.utc < wakeUtc }.coerceAtLeast(0)

            // Onset: first epoch from which the next 20 min (data epochs only) stay below the
            // night's bar. The bar comes from the whole night's median (the band's running one
            // is still high while you lie awake at the start).
            val data = activity.filter { it != LogPacket.NO_DATA }.sorted()
            val bar = maxOf(SleepScorer.MIN_THRESHOLD_MG, SleepScorer.MEDIAN_FACTOR * percentile(data, 50))
            var onsetIndex: Int? = null
            for (i in 0..wakeIndex) {
                var quiet = 0
                var j = i
                while (j <= wakeIndex && quiet < ONSET_QUIET_EPOCHS) {
                    val a = activity[j]
                    if (a != LogPacket.NO_DATA) {
                        if (a >= bar) break
                        quiet++
                    }
                    j++
                }
                if (quiet >= ONSET_QUIET_EPOCHS) {
                    onsetIndex = i
                    break
                }
            }

            val from = onsetIndex ?: 0
            // Worn epochs only; "restless" is the same Restless stage the night card shows.
            val asleep = (from..wakeIndex).filter { stages[it] != SleepStage.NO_DATA && stages[it] != SleepStage.OFF_WRIST }
            val values = asleep.map { activity[it] }.sorted()
            val restless = asleep.count { stages[it] == SleepStage.LIGHT }
            return NightFacts(
                startUtc = epochs.first().utc,
                onsetUtc = onsetIndex?.let { epochs[it].utc },
                wakeUtc = wakeUtc,
                woke = wakeEvent?.kind,
                quietMedian = percentile(values, 50),
                quiet90 = percentile(values, 90),
                restlessShare = if (asleep.isEmpty()) 0.0 else restless.toDouble() / asleep.size,
                cycleMinutes = onsetIndex?.let { cycle(activity.subList(it, wakeIndex + 1), night.epochSeconds) },
            )
        }

        /**
         * Builds the profile from every stored epoch and event: the last [MAX_NIGHTS] nights.
         * [offsetMinutes] is the phone's time zone, for the clock times.
         */
        fun build(log: SleepLog, offsetMinutes: Int, nowUtc: Long): SleepProfile {
            val facts = log.nights().takeLast(MAX_NIGHTS).mapNotNull { analyse(it) }
            fun clock(utc: Long) = Math.floorMod(utc / 60 + offsetMinutes, 1440L).toInt()
            // Bedtimes straddle midnight: measure them from noon so 23:30 and 00:30 are close.
            val onsetsFromNoon = facts.mapNotNull { f -> f.onsetUtc?.let { Math.floorMod(clock(it) - 720, 1440) } }
            val quietValues = facts.map { it.quietMedian }
            val floor90 = facts.map { it.quiet90 }
            return SleepProfile(
                nightsUsed = facts.size,
                typicalOnsetMinute = median(onsetsFromNoon)?.let { Math.floorMod(it + 720, 1440) },
                typicalWakeMinute = median(facts.map { clock(it.wakeUtc) }),
                typicalAsleepMinutes = median(facts.mapNotNull { it.asleepMinutes }),
                onsetSpreadMinutes = spread(onsetsFromNoon),
                quietBaseline = median(quietValues) ?: 0,
                // A floor most quiet epochs stay under: 1.2 x the typical 90th percentile of quiet sleep.
                suggestedFloor = ((median(floor90) ?: SleepScorer.MIN_THRESHOLD_MG) * 1.2).roundToInt()
                    .coerceIn(FLOOR_MIN, FLOOR_MAX),
                cycleMinutes = median(facts.mapNotNull { it.cycleMinutes }),
                restlessShare = if (facts.isEmpty()) 0.0 else facts.map { it.restlessShare }.sorted()[facts.size / 2],
                builtAtUtc = nowUtc,
            )
        }

        /** Lag (minutes) of the strongest autocorrelation of smoothed activity at 60-120 min. */
        internal fun cycle(activity: List<Int>, epochSeconds: Int): Int? {
            val clean = activity.map { if (it == LogPacket.NO_DATA) 0.0 else it.toDouble() }
            if (clean.size < 2 * CYCLE_MAX_LAG) return null
            val smooth = clean.indices.map { i ->
                val lo = maxOf(0, i - SMOOTH / 2)
                val hi = minOf(clean.size, i + SMOOTH / 2 + 1)
                clean.subList(lo, hi).average()
            }
            val mean = smooth.average()
            val dev = smooth.map { it - mean }
            val variance = dev.sumOf { it * it }
            if (variance <= 0.0) return null
            var bestLag = -1
            var best = 0.2 // weaker than this: no clear rhythm
            for (lag in CYCLE_MIN_LAG..CYCLE_MAX_LAG) {
                var s = 0.0
                for (i in 0 until dev.size - lag) s += dev[i] * dev[i + lag]
                val r = s / variance
                if (r > best) {
                    best = r
                    bestLag = lag
                }
            }
            return if (bestLag < 0) null else bestLag * epochSeconds / 60
        }

        private fun percentile(sorted: List<Int>, p: Int): Int =
            if (sorted.isEmpty()) 0 else sorted[((sorted.size - 1) * p / 100.0).roundToInt()]

        private fun median(v: List<Int>): Int? {
            if (v.isEmpty()) return null
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }

        private fun spread(v: List<Int>): Int? {
            if (v.size < 2) return null
            val mean = v.average()
            return sqrt(v.sumOf { (it - mean) * (it - mean) } / v.size).roundToInt()
        }
    }
}
