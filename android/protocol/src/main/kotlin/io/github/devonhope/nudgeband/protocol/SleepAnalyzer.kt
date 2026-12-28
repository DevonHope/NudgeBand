package io.github.devonhope.nudgeband.protocol

/**
 * What the app shows for one night, worked out from the band's 30 s activity values and its
 * events (docs/sleep-analysis.md). Movement only: it can tell settled sleep from restless spells
 * and from being awake, but not real sleep stages (no heart rate or brain signal).
 *
 * Times are UTC seconds; minutes are whole minutes.
 */
data class NightAnalysis(
    /** One stage per epoch of the night, same order as [SleepLog.epochs]. */
    val stages: List<SleepStage>,
    /** Typical worn, still movement level this night (mg per epoch); "moving" is 3x this. */
    val baseline: Int,
    /** First epoch the band was on the wrist (night start, or when it was put on). */
    val bandOnUtc: Long,
    /** Start of the first 20 min of sleep. */
    val onsetUtc: Long,
    /** The band's wake event, else the end of the last 20 min of sleep. */
    val finalWakeUtc: Long,
    /** The wake event that ended the night, null if the night has none (ended early). */
    val woke: LogEventKind?,
    /** Index of [onsetUtc] and one past the last epoch of the sleep period in [stages]. */
    val periodStart: Int,
    val periodEnd: Int,
    val periodMinutes: Int,
    /** Settled + restless minutes inside the sleep period. */
    val asleepMinutes: Int,
    /** Awake minutes inside the sleep period ("wake after sleep onset"). */
    val awakeMinutes: Int,
    val settledMinutes: Int,
    val restlessMinutes: Int,
    /** Times awake inside the sleep period, and how many of those lasted 5 min or more. */
    val awakenings: Int,
    val longAwakenings: Int,
    /** Asleep / worn minutes in the sleep period (0-1). */
    val efficiency: Double,
    /** Separate moves (turning over etc.) per hour of sleep period. */
    val movesPerHour: Double,
    /** Longest stretch of settled sleep. */
    val longestSettledMinutes: Int,
    /** Restless spells in the sleep period (restless epochs under 5 min apart are one spell). */
    val restlessSpells: Int,
    /** Start times of the restless spells, for cycle and timing views. */
    val restlessSpellStarts: List<Long>,
) {
    /** False when the night has no wake event (band stopped or restarted overnight). */
    val complete get() = woke != null
    /** Band on until asleep. With night start at a set time this includes time before bed. */
    val settlingMinutes get() = ((onsetUtc - bandOnUtc) / 60).toInt()
}

/**
 * The night analysis. Rules (tuned on 9 real nights from one wearer, checked on 15, 2026-12):
 *
 * - **Baseline**: median of the worn epochs. Wrist-worn, lying still reads about 400-550 mg with
 *   this band (sensor noise + breathing), off the wrist about 250-360.
 * - **Moving epoch**: at least max(300, 3 x baseline): the same bar the band uses for smart wake.
 * - **Awake**: at least half of the worn epochs in the 5 min around an epoch are moving, and the
 *   minute after 4 min or more awake. Single turn-overs stay asleep.
 * - **Restless**: 4 or more moving epochs within the 10 min around an epoch, while asleep
 *   (about a third of sleep on the tuning nights; 3 made it half). Restless epochs under 5 min
 *   apart count as one spell.
 *   Everything else asleep is **Settled**.
 * - **Off wrist**: the 10 min median is under 60 % of the night median (needs a night median of
 *   300+), or the night begins with a stretch below 90 % of the baseline before the first
 *   sustained movement within 3 h (night start fired, band not on yet; the old 80 % / restless-spell
 *   rule missed two of the 15 nights it was checked on).
 * - **Sleep period**: from the first 20 min block of sleep to the band's wake event (or the end of
 *   the last 20 min block if there is none).
 */
object SleepAnalyzer {
    const val MOVE_FACTOR = 3
    const val MOVE_FLOOR_MG = 300
    private const val WAKE_HALF = 5 // 5 min window: i-5 .. i+4
    private const val WAKE_MIN_DATA = 4
    private const val HANGOVER_AFTER = 8 // 4 min awake ...
    private const val HANGOVER = 2 // ... keeps the next minute awake
    private const val RESTLESS_HALF = 10 // 10 min window: i-10 .. i+10
    private const val RESTLESS_MOVES = 4
    private const val SPELL_GAP = 10 // restless epochs under 5 min apart are one spell
    const val MIN_BLOCK = 40 // 20 min
    private const val OFF_HALF = 10
    private const val OFF_PERCENT = 60
    private const val LEAD_PERCENT = 90
    private const val LEAD_MAX = 360 // only in the first 3 h
    const val OFF_WRIST_MIN_FLOOR = 300
    private const val LONG_AWAKE = 10 // 5 min

    private val WAKE_EVENTS = setOf(
        LogEventKind.WOKE_LIGHT_SLEEP, LogEventKind.WOKE_WINDOW_END,
        LogEventKind.DISMISSED, LogEventKind.EXACT_ALARM,
    )

    /** Stages only, for any list of activity values (no events, so no sleep period). */
    fun stages(activity: List<Int>): List<SleepStage> = Scored.of(activity).stages()

    /** Full analysis of one night (one entry of [SleepLog.nights]); null if it has no 20 min of sleep. */
    fun analyse(night: SleepLog): NightAnalysis? {
        val epochs = night.epochs
        val ep = night.epochSeconds
        val s = Scored.of(epochs.map { it.activity })
        if (s.n == 0) return null
        val n = s.n
        val stages = s.stages()

        val wakeEvent = night.events.firstOrNull { it.kind in WAKE_EVENTS && it.utc >= epochs.first().utc }
        val stop = wakeEvent?.let { w -> epochs.indexOfFirst { it.utc >= w.utc }.let { if (it < 0) n else it } } ?: n

        // Sleep blocks of 20 min or more; no-data epochs (a buzz) don't break a block.
        val blocks = mutableListOf<IntRange>()
        var i = 0
        while (i < stop) {
            if (s.asleep[i]) {
                var j = i
                while (j < stop && (s.asleep[j] || !s.data[j])) j++
                if (j - i >= MIN_BLOCK) blocks += i until j
                i = j
            } else {
                i++
            }
        }
        if (blocks.isEmpty()) return null
        val on = blocks.first().first
        val end = if (wakeEvent != null) stop else blocks.last().last + 1
        val period = on until end

        var awakenings = 0
        var longAwake = 0
        i = on
        while (i < end) {
            if (s.awake[i]) {
                var j = i
                while (j < end && s.awake[j]) j++
                awakenings++
                if (j - i >= LONG_AWAKE) longAwake++
                i = j
            } else {
                i++
            }
        }
        val moves = period.count { s.moving[it] && (it == 0 || !s.moving[it - 1]) && !s.awake[it] }
        var longest = 0
        var run = 0
        for (k in period) {
            when {
                stages[k] == SleepStage.SETTLED -> { run++; longest = maxOf(longest, run) }
                s.data[k] -> run = 0
            }
        }
        val spellStarts = mutableListOf<Int>()
        var lastRestless = Int.MIN_VALUE / 2
        for (k in period) {
            if (stages[k] != SleepStage.RESTLESS) continue
            if (k - lastRestless > SPELL_GAP) spellStarts += k
            lastRestless = k
        }
        fun minutes(count: Int) = count * ep / 60
        val asleep = period.count { s.asleep[it] }
        val worn = period.count { s.worn[it] }
        val periodMinutes = minutes(end - on)
        return NightAnalysis(
            stages = stages,
            baseline = s.baseline,
            bandOnUtc = epochs[(0 until n).firstOrNull { s.worn[it] } ?: on].utc,
            onsetUtc = epochs[on].utc,
            finalWakeUtc = wakeEvent?.utc ?: (epochs[end - 1].utc + ep),
            woke = wakeEvent?.kind,
            periodStart = on,
            periodEnd = end,
            periodMinutes = periodMinutes,
            asleepMinutes = minutes(asleep),
            awakeMinutes = minutes(period.count { s.awake[it] }),
            settledMinutes = minutes(period.count { stages[it] == SleepStage.SETTLED }),
            restlessMinutes = minutes(period.count { stages[it] == SleepStage.RESTLESS }),
            awakenings = awakenings,
            longAwakenings = longAwake,
            efficiency = if (worn == 0) 0.0 else asleep.toDouble() / worn,
            movesPerHour = if (periodMinutes == 0) 0.0 else moves * 60.0 / periodMinutes,
            longestSettledMinutes = minutes(longest),
            restlessSpells = spellStarts.size,
            restlessSpellStarts = spellStarts.map { epochs[it].utc },
        )
    }

    /** Per-epoch flags shared by [stages] and [analyse]. */
    internal class Scored(
        val n: Int,
        val data: BooleanArray,
        val off: BooleanArray,
        val worn: BooleanArray,
        val moving: BooleanArray,
        val awake: BooleanArray,
        val asleep: BooleanArray,
        val restless: BooleanArray,
        val baseline: Int,
    ) {
        fun stages(): List<SleepStage> = (0 until n).map {
            when {
                !data[it] -> SleepStage.NO_DATA
                off[it] -> SleepStage.OFF_WRIST
                awake[it] -> SleepStage.AWAKE
                restless[it] -> SleepStage.RESTLESS
                else -> SleepStage.SETTLED
            }
        }

        companion object {
            fun of(a: List<Int>): Scored {
                val n = a.size
                val data = BooleanArray(n) { a[it] != LogPacket.NO_DATA }
                val nightMedian = median(a.filter { it != LogPacket.NO_DATA })
                val off = BooleanArray(n)
                if (nightMedian >= OFF_WRIST_MIN_FLOOR) {
                    for (i in 0 until n) {
                        if (!data[i]) continue
                        val around = (maxOf(0, i - OFF_HALF)..minOf(n - 1, i + OFF_HALF)).filter { data[it] }.map { a[it] }
                        off[i] = around.size > OFF_HALF && median(around) * 100 < nightMedian * OFF_PERCENT
                    }
                }
                val worn = BooleanArray(n) { data[it] && !off[it] }
                val baseline = median((0 until n).filter { worn[it] }.map { a[it] }).takeIf { it > 0 } ?: nightMedian
                val bar = maxOf(MOVE_FLOOR_MG, MOVE_FACTOR * baseline)
                val moving = BooleanArray(n) { worn[it] && a[it] >= bar }
                fun movesAround(i: Int) = (maxOf(0, i - RESTLESS_HALF)..minOf(n - 1, i + RESTLESS_HALF)).count { moving[it] }

                fun sustained(i: Int): Boolean {
                    val r = maxOf(0, i - WAKE_HALF) until minOf(n, i + WAKE_HALF)
                    val d = r.count { worn[it] }
                    return d >= WAKE_MIN_DATA && 2 * r.count { moving[it] } >= d
                }

                // Band not on yet: the night starts flat and the first sustained movement (putting
                // the band on, getting into bed) comes later. A low stretch before it is off wrist.
                // (Was "before the first restless spell, under 80 %": missed two lead-ins at 85-87 %.)
                if (baseline >= OFF_WRIST_MIN_FLOOR) {
                    val firstAwake = (0 until n).firstOrNull { worn[it] && sustained(it) } ?: n
                    // The band went on at the first move of that stretch.
                    val first = (maxOf(0, firstAwake - WAKE_HALF) until n).firstOrNull { moving[it] } ?: n
                    val lead = (0 until first).filter { worn[it] }.map { a[it] }
                    if (first in MIN_BLOCK..LEAD_MAX && lead.isNotEmpty() && median(lead) * 100 < baseline * LEAD_PERCENT) {
                        for (i in 0 until first) if (worn[i]) { off[i] = true; worn[i] = false }
                    }
                }

                val awake = BooleanArray(n)
                for (i in 0 until n) {
                    awake[i] = worn[i] && sustained(i)
                }
                // After 4 min or more awake, the next minute stays awake.
                var run = 0
                var i = 0
                while (i < n) {
                    if (awake[i]) {
                        run++
                        i++
                        continue
                    }
                    if (run >= HANGOVER_AFTER) {
                        for (j in i until minOf(n, i + HANGOVER)) if (worn[j]) awake[j] = true
                        i += HANGOVER
                    } else {
                        i++
                    }
                    run = 0
                }
                val asleep = BooleanArray(n) { worn[it] && !awake[it] }
                val restless = BooleanArray(n) { asleep[it] && movesAround(it) >= RESTLESS_MOVES }
                return Scored(n, data, off, worn, moving, awake, asleep, restless, baseline)
            }
        }
    }

    internal fun median(v: List<Int>): Int {
        if (v.isEmpty()) return 0
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
