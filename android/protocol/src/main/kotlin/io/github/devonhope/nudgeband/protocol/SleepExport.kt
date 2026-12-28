package io.github.devonhope.nudgeband.protocol

import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Turns the phone's stored sleep history into a zip the user can save (Sleep tab > Export).
 *
 * Every stored epoch and event goes out unchanged, nothing is summarised or dropped. The night CSVs
 * use the same rows as the band flash decoder (`E,utc,local,activity,` and `V,utc,local,event,arg`),
 * so the same tools read both.
 */
object SleepExport {
    /** A gap this long between two stored epochs starts a new night file. */
    const val NIGHT_GAP_SECONDS = 2 * 3600L

    private val LOCAL = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

    /** Event names as the band decoder writes them. */
    fun eventName(kind: LogEventKind): String = when (kind) {
        LogEventKind.WINDOW_STARTED -> "window_started"
        LogEventKind.WOKE_LIGHT_SLEEP -> "woke_light"
        LogEventKind.WOKE_WINDOW_END -> "woke_window_end"
        LogEventKind.DISMISSED -> "dismissed"
        LogEventKind.DOCKED -> "docked"
        LogEventKind.UNDOCKED -> "undocked"
        LogEventKind.EXACT_ALARM -> "exact_alarm"
        LogEventKind.NIGHT_STARTED -> "night_started"
        LogEventKind.ALARM_CHANGED -> "alarm_changed"
        LogEventKind.BATTERY -> "battery"
        LogEventKind.RESTARTED -> "restarted"
        LogEventKind.UNKNOWN -> "unknown"
    }

    /**
     * Splits the history into nights at every gap of [gapSeconds] or more between stored epochs.
     * Unlike [SleepLog.nights] nothing is trimmed or dropped: every epoch lands in exactly one night,
     * and every event in the night whose time span is closest to it.
     */
    fun splitNights(log: SleepLog, gapSeconds: Long = NIGHT_GAP_SECONDS): List<SleepLog> {
        val groups = mutableListOf<MutableList<Epoch>>()
        for (e in log.epochs.sortedBy { it.utc }) {
            val last = groups.lastOrNull()?.last()
            if (last == null || e.utc - last.utc >= gapSeconds) groups += mutableListOf(e) else groups.last() += e
        }
        if (groups.isEmpty()) return emptyList()
        val events = List(groups.size) { mutableListOf<LogPacket.Event>() }
        for (ev in log.events) {
            val i = groups.indices.minBy { g ->
                val from = groups[g].first().utc
                val to = groups[g].last().utc + log.epochSeconds
                when {
                    ev.utc < from -> from - ev.utc
                    ev.utc > to -> ev.utc - to
                    else -> 0L
                }
            }
            events[i] += ev
        }
        return groups.indices.map { SleepLog(log.epochSeconds, groups[it], events[it].sortedBy { e -> e.utc }) }
    }

    private fun local(utc: Long, zone: ZoneId) = LOCAL.format(Instant.ofEpochSecond(utc).atZone(zone))

    /** One night (or the whole history) as CSV, in the band decoder's layout. */
    fun csv(log: SleepLog, zone: ZoneId, source: String): String {
        val sb = StringBuilder()
        val start = log.epochs.firstOrNull()?.utc ?: log.events.firstOrNull()?.utc ?: 0L
        sb.append("# source=$source start_utc=$start start_local=${local(start, zone)} ")
            .append("epochs=${log.epochs.size} events=${log.events.size} epoch_s=${log.epochSeconds}\n")
        sb.append("# kind,utc,local,value_or_event,arg  (E = 30 s activity; 65535 = no data/docked/buzz; V = event)\n")
        log.events.forEach { sb.append("V,${it.utc},${local(it.utc, zone)},${eventName(it.kind)},${it.argument}\n") }
        log.epochs.forEach { sb.append("E,${it.utc},${local(it.utc, zone)},${it.activity},\n") }
        return sb.toString()
    }

    fun nightFileName(night: SleepLog, zone: ZoneId): String {
        val start = night.epochs.first().utc
        return "night-${FILE_TIME.format(Instant.ofEpochSecond(start).atZone(zone))}-app.csv"
    }

    /**
     * Writes the export zip: README.txt, all.csv (every row), nights/night-*.csv, and the app's own
     * stored files unchanged under raw/ ([rawFiles]: path inside raw/ to bytes).
     */
    fun writeZip(
        out: OutputStream,
        log: SleepLog,
        zone: ZoneId,
        rawFiles: Map<String, ByteArray>,
        info: Map<String, String>,
    ) {
        val nights = splitNights(log)
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            val readme = buildString {
                append("NudgeBand sleep export. Personal data: keep it private.\n\n")
                info.forEach { (k, v) -> append("$k: $v\n") }
                append("time_zone: ${zone.id}\n")
                append("epochs: ${log.epochs.size}\nevents: ${log.events.size}\nnights: ${nights.size}\n\n")
                append("all.csv            every stored epoch and event, oldest first\n")
                append("nights/*.csv       the same rows split at gaps of ${NIGHT_GAP_SECONDS / 3600} h or more\n")
                append("raw/               the app's own files, unchanged\n\n")
                append("Rows: E,utc,local,activity,  = one ${log.epochSeconds} s epoch; activity = summed |dx|+|dy|+|dz| in mg\n")
                append("      above the band's deadband, 65535 = no data (docked, off, or a buzz epoch).\n")
                append("      V,utc,local,event,arg   = band event (window_started arg = window minutes,\n")
                append("      night_started arg = how it started).\n")
                append("Epochs are only the ones the band recorded, so a night can have gaps; use utc, not row number.\n")
            }
            put("README.txt", readme.toByteArray())
            put("all.csv", csv(log, zone, "app all").toByteArray())
            nights.forEach { put("nights/${nightFileName(it, zone)}", csv(it, zone, "app").toByteArray()) }
            rawFiles.toSortedMap().forEach { (name, bytes) -> put("raw/$name", bytes) }
        }
    }
}
