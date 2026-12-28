package io.github.devonhope.nudgeband.protocol

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What one stored night looked like (docs/sleep-analysis.md). Times are UTC seconds.
 */
data class NightFacts(
    val startUtc: Long,
    /** Start of the first 20 min of sleep. */
    val onsetUtc: Long?,
    /** The band's wake event (light sleep, alarm time or dismiss), else the end of the last sleep. */
    val wakeUtc: Long,
    val woke: LogEventKind?,
    /** Median and 90th percentile of activity while asleep (mg per epoch). */
    val quietMedian: Int,
    val quiet90: Int,
    /** Share of sleep in the Restless stage (as on the night card). */
    val restlessShare: Double,
    /** Spacing of restless spells, from the movement's autocorrelation; null if unclear. */
    val cycleMinutes: Int?,
    /** Minutes asleep (settled + restless) in the sleep period; null if no sleep was found. */
    val sleptMinutes: Int? = null,
    val awakeMinutes: Int = 0,
    val awakenings: Int = 0,
    val efficiency: Double = 0.0,
    val movesPerHour: Double = 0.0,
    val longestSettledMinutes: Int = 0,
    /** False when the night has no wake event (band stopped overnight): its wake time is not used. */
    val complete: Boolean = true,
) {
    /** Onset to final wake (the sleep period). */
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
    /** Typical minutes actually asleep (sleep period minus time awake in it). */
    val typicalSleptMinutes: Int? = null,
    /** How much the wake time moves night to night (standard deviation, minutes). */
    val wakeSpreadMinutes: Int? = null,
    val typicalAwakeMinutes: Int? = null,
    val typicalAwakenings: Int? = null,
    /** Median sleep efficiency (asleep / worn in the sleep period), 0-1. */
    val efficiency: Double? = null,
    val movesPerHour: Double? = null,
) {
    /** True once there are enough nights to trust it. */
    val ready get() = nightsUsed >= MIN_NIGHTS

    /** Plain `key=value` lines, for the app's file. */
    fun encode(): String = buildString {
        fun put(k: String, v: Any?) = append("$k=${v ?: ""}\n")
        put("version", 2)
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
        put("slept", typicalSleptMinutes)
        put("wakespread", wakeSpreadMinutes)
        put("awake", typicalAwakeMinutes)
        put("awakenings", typicalAwakenings)
        put("efficiency", efficiency)
        put("moves", movesPerHour)
    }

    companion object {
        const val MIN_NIGHTS = 3
        const val MAX_NIGHTS = 14
        const val FLOOR_MIN = 150
        const val FLOOR_MAX = 1000
        private const val CYCLE_MIN_LAG = 120 // 60 min of 30 s epochs
        private const val CYCLE_MAX_LAG = 240 // 120 min
        private const val SMOOTH = 10 // 5 min moving average

        fun decode(text: String): SleepProfile? = runCatching {
            val m = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            if (m["version"] != "1" && m["version"] != "2") return null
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
                typicalSleptMinutes = int("slept"),
                wakeSpreadMinutes = int("wakespread"),
                typicalAwakeMinutes = int("awake"),
                typicalAwakenings = int("awakenings"),
                efficiency = m["efficiency"]?.toDoubleOrNull(),
                movesPerHour = m["moves"]?.toDoubleOrNull(),
            )
        }.getOrNull()

        /** Facts for one night (one entry of [SleepLog.nights]), from [SleepAnalyzer]. */
        fun analyse(night: SleepLog): NightFacts? {
            val epochs = night.epochs
            if (epochs.isEmpty()) return null
            val a = SleepAnalyzer.analyse(night) ?: return null
            val period = a.periodStart until a.periodEnd
            val asleep = period.filter { a.stages[it] == SleepStage.SETTLED || a.stages[it] == SleepStage.RESTLESS }
            val values = asleep.map { epochs[it].activity }.sorted()
            return NightFacts(
                startUtc = epochs.first().utc,
                onsetUtc = a.onsetUtc,
                wakeUtc = a.finalWakeUtc,
                woke = a.woke,
                quietMedian = percentile(values, 50),
                quiet90 = percentile(values, 90),
                restlessShare = if (asleep.isEmpty()) 0.0 else a.restlessMinutes.toDouble() / (a.settledMinutes + a.restlessMinutes).coerceAtLeast(1),
                cycleMinutes = cycle(period.map { a.stages[it] == SleepStage.RESTLESS || a.stages[it] == SleepStage.AWAKE }, night.epochSeconds),
                sleptMinutes = a.asleepMinutes,
                awakeMinutes = a.awakeMinutes,
                awakenings = a.awakenings,
                efficiency = a.efficiency,
                movesPerHour = a.movesPerHour,
                longestSettledMinutes = a.longestSettledMinutes,
                complete = a.complete,
            )
        }

        /**
         * Builds the profile from every stored epoch and event: the last [MAX_NIGHTS] nights.
         * [offsetMinutes] is the phone's time zone, for the clock times.
         */
        fun build(log: SleepLog, offsetMinutes: Int, nowUtc: Long): SleepProfile {
            val facts = log.nights().takeLast(MAX_NIGHTS).mapNotNull { analyse(it) }
            // A night that stopped early (no wake event) still counts for movement, not for times.
            val whole = facts.filter { it.complete }
            fun clock(utc: Long) = Math.floorMod(utc / 60 + offsetMinutes, 1440L).toInt()
            // Bedtimes straddle midnight: measure them from noon so 23:30 and 00:30 are close.
            val onsetsFromNoon = facts.mapNotNull { f -> f.onsetUtc?.let { Math.floorMod(clock(it) - 720, 1440) } }
            val quietValues = facts.map { it.quietMedian }
            val floor90 = facts.map { it.quiet90 }
            return SleepProfile(
                nightsUsed = facts.size,
                typicalOnsetMinute = median(onsetsFromNoon)?.let { Math.floorMod(it + 720, 1440) },
                typicalWakeMinute = median(whole.map { clock(it.wakeUtc) }),
                typicalAsleepMinutes = median(whole.mapNotNull { it.asleepMinutes }),
                onsetSpreadMinutes = spread(onsetsFromNoon),
                quietBaseline = median(quietValues) ?: 0,
                // A floor most quiet epochs stay under: 1.2 x the typical 90th percentile of quiet sleep.
                suggestedFloor = ((median(floor90) ?: SleepScorer.MIN_THRESHOLD_MG) * 1.2).roundToInt()
                    .coerceIn(FLOOR_MIN, FLOOR_MAX),
                cycleMinutes = median(facts.mapNotNull { it.cycleMinutes }),
                restlessShare = if (facts.isEmpty()) 0.0 else facts.map { it.restlessShare }.sorted()[facts.size / 2],
                builtAtUtc = nowUtc,
                typicalSleptMinutes = median(whole.mapNotNull { it.sleptMinutes }),
                wakeSpreadMinutes = spread(whole.map { clock(it.wakeUtc) }),
                typicalAwakeMinutes = median(whole.map { it.awakeMinutes }),
                typicalAwakenings = median(whole.map { it.awakenings }),
                efficiency = whole.map { it.efficiency }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] },
                movesPerHour = facts.map { it.movesPerHour }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] },
            )
        }

        /**
         * Lag (minutes, 60-120) of the strongest autocorrelation of the restless/awake signal,
         * smoothed over 5 min. Null when the rhythm is weak (r < 0.2), which is common: wrist
         * movement only loosely follows sleep cycles.
         */
        internal fun cycle(restless: List<Boolean>, epochSeconds: Int): Int? {
            val clean = restless.map { if (it) 1.0 else 0.0 }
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
