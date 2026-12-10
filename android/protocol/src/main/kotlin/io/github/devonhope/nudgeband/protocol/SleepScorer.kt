package io.github.devonhope.nudgeband.protocol

enum class SleepStage(val label: String) {
    NO_DATA("No data"), DEEP("Still"), LIGHT("Restless"), AWAKE("Awake"),
    /** App display only, rough: the movement floor dropped well below the night's (band taken off). */
    OFF_WRIST("Off wrist"),
}

/**
 * Mirror of the firmware's smart-wake rule (docs/ble-protocol.md, "Smart-wake rule";
 * firmware/src/smartwake.c). Keep the two in step.
 */
object SleepScorer {
    const val EPOCH_SECONDS = 30
    const val MIN_THRESHOLD_MG = 300
    const val MEDIAN_FACTOR = 3
    const val WARMUP_EPOCHS = 20
    /** 4 of the last 6 epochs (fw 0.10; was 2 of 3, which fired on turning over in the first real night). */
    const val LOOKBACK_EPOCHS = 6
    const val LIGHT_HITS = 4

    /** Display only: the band does not use "awake". */
    const val AWAKE_AVERAGE_MG = 3000
    /** Awake = the median of the last 5 epochs is 3000 or more: sustained movement. (Was the average
     * of 3, which one big turn-over epoch spread over 3 epochs: 1 h 37 "awake" in the first real night.) */
    private const val AWAKE_SPAN = 5

    /**
     * Off wrist (display only, until the band's temperature can confirm it): the median of the
     * 21 epochs around an epoch is under 60 % of the night's median. First real night: worn and
     * still about 460, off the wrist about 250. Only used when the night's median is at least
     * [OFF_WRIST_MIN_FLOOR], so a very still sleeper isn't marked off.
     */
    private const val OFF_WRIST_SPAN = 10 // each side
    private const val OFF_WRIST_PERCENT = 60
    const val OFF_WRIST_MIN_FLOOR = 300

    /**
     * Light-sleep threshold for each epoch, from the night so far (epochs up to and including it).
     * Index i of the result is the threshold in force at epoch i.
     */
    fun thresholds(activity: List<Int>): List<Int> {
        val seen = ArrayList<Int>(activity.size)
        return activity.map { a ->
            if (a != LogPacket.NO_DATA) insertSorted(seen, a)
            if (seen.size < WARMUP_EPOCHS) MIN_THRESHOLD_MG
            else maxOf(MIN_THRESHOLD_MG, MEDIAN_FACTOR * median(seen))
        }
    }

    private fun insertSorted(list: ArrayList<Int>, v: Int) {
        var i = list.binarySearch(v)
        if (i < 0) i = -i - 1
        list.add(i, v)
    }

    private fun median(sorted: List<Int>): Int {
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
    }

    /** True if at least 4 of the last 6 epochs (from [firstAllowed] onward) reach [threshold]. */
    fun isLight(activity: List<Int>, index: Int, threshold: Int, firstAllowed: Int = 0): Boolean {
        val from = maxOf(firstAllowed, index - LOOKBACK_EPOCHS + 1)
        val hits = (from..index).count { activity[it] != LogPacket.NO_DATA && activity[it] >= threshold }
        return hits >= LIGHT_HITS
    }

    /** True for epochs that look off the wrist (see [OFF_WRIST_PERCENT]). */
    fun offWrist(activity: List<Int>): List<Boolean> {
        val data = activity.filter { it != LogPacket.NO_DATA }.sorted()
        if (data.isEmpty()) return activity.map { false }
        val nightMedian = median(data)
        if (nightMedian < OFF_WRIST_MIN_FLOOR) return activity.map { false }
        val bar = nightMedian * OFF_WRIST_PERCENT / 100
        return activity.indices.map { i ->
            val around = (maxOf(0, i - OFF_WRIST_SPAN)..minOf(activity.size - 1, i + OFF_WRIST_SPAN))
                .map { activity[it] }.filter { it != LogPacket.NO_DATA }.sorted()
            activity[i] != LogPacket.NO_DATA && around.size > OFF_WRIST_SPAN && median(around) < bar
        }
    }

    fun stages(activity: List<Int>): List<SleepStage> {
        val th = thresholds(activity)
        val off = offWrist(activity)
        return activity.indices.map { i ->
            if (activity[i] == LogPacket.NO_DATA) return@map SleepStage.NO_DATA
            if (off[i]) return@map SleepStage.OFF_WRIST
            val recent = (maxOf(0, i - LOOKBACK_EPOCHS + 1)..i).map { activity[it] }.filter { it != LogPacket.NO_DATA }
            when {
                recent.size >= AWAKE_SPAN && median(recent.takeLast(AWAKE_SPAN).sorted()) >= AWAKE_AVERAGE_MG -> SleepStage.AWAKE
                isLight(activity, i, th[i]) -> SleepStage.LIGHT
                else -> SleepStage.DEEP
            }
        }
    }

    data class Summary(
        val startUtc: Long,
        val endUtc: Long,
        val deepMinutes: Int,
        val lightMinutes: Int,
        val awakeMinutes: Int,
        val noDataMinutes: Int,
        val offWristMinutes: Int = 0,
    ) {
        val totalMinutes get() = ((endUtc - startUtc) / 60).toInt()
    }

    fun summarize(night: SleepLog): Summary {
        val stages = stages(night.epochs.map { it.activity })
        fun minutes(s: SleepStage) = stages.count { it == s } * night.epochSeconds / 60
        return Summary(
            startUtc = night.epochs.firstOrNull()?.utc ?: 0,
            endUtc = (night.epochs.lastOrNull()?.utc ?: 0) + night.epochSeconds,
            deepMinutes = minutes(SleepStage.DEEP),
            lightMinutes = minutes(SleepStage.LIGHT),
            awakeMinutes = minutes(SleepStage.AWAKE),
            noDataMinutes = minutes(SleepStage.NO_DATA),
            offWristMinutes = minutes(SleepStage.OFF_WRIST),
        )
    }
}
