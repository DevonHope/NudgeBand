package io.github.devonhope.nudgeband.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Synthetic data only: the repo is public, so no real nights in tests. */
class SleepExportTest {
    private val epoch = 30
    private val day = 1_796_774_400L // 2026-12-09 00:00 UTC
    private val zone = ZoneId.of("America/Toronto")

    private fun night(start: Long, n: Int, gapAt: Int? = null): List<Epoch> =
        (0 until n).filter { it != gapAt }.map { Epoch(start + it * epoch, if (it % 7 == 0) LogPacket.NO_DATA else 40 + it % 50) }

    private val first = day + 4 * 3600
    private val second = first + 86_400
    private val log = SleepLog(
        epoch,
        night(first, 900, gapAt = 100) + night(second, 600),
        listOf(
            LogPacket.Event(0, first + 30, LogEventKind.NIGHT_STARTED, 3),
            LogPacket.Event(0, first + 900L * epoch + 600, LogEventKind.DISMISSED, 0), // just after night 1
            LogPacket.Event(0, second + 500L * epoch, LogEventKind.WOKE_LIGHT_SLEEP, 0),
        ),
    )

    @Test
    fun splitKeepsEveryEpochAndEvent() {
        val nights = SleepExport.splitNights(log)
        assertEquals(2, nights.size)
        assertEquals(log.epochs.size, nights.sumOf { it.epochs.size })
        assertEquals(899, nights[0].epochs.size) // one missing epoch is a short gap, not a new night
        assertEquals(listOf(LogEventKind.NIGHT_STARTED, LogEventKind.DISMISSED), nights[0].events.map { it.kind })
        assertEquals(listOf(LogEventKind.WOKE_LIGHT_SLEEP), nights[1].events.map { it.kind })
    }

    @Test
    fun csvMatchesBandDecoderRows() {
        val csv = SleepExport.csv(SleepExport.splitNights(log)[0], zone, "app").lines()
        assertTrue(csv[0].startsWith("# source=app start_utc=$first "))
        assertEquals("V,${first + 30},2026-12-08T23:00:30-05:00,night_started,3", csv[2])
        assertEquals("E,$first,2026-12-08T23:00:00-05:00,65535,", csv[4])
        assertEquals("E,${first + 30},2026-12-08T23:00:30-05:00,41,", csv[5])
    }

    @Test
    fun zipHasAllRowsNightsAndRawFiles() {
        val out = ByteArrayOutputStream()
        val raw = "E,1,2\n".toByteArray()
        SleepExport.writeZip(out, log, zone, mapOf("sleep-log.txt" to raw), mapOf("app_version" to "test"))
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                entries[e.name] = z.readBytes()
            }
        }
        assertEquals(
            setOf(
                "README.txt", "all.csv", "raw/sleep-log.txt",
                "nights/night-2026-12-08-2300-app.csv", "nights/night-2026-12-09-2300-app.csv",
            ),
            entries.keys,
        )
        val all = String(entries.getValue("all.csv")).lines()
        assertEquals(log.epochs.size, all.count { it.startsWith("E,") })
        assertEquals(log.events.size, all.count { it.startsWith("V,") })
        assertEquals(String(raw), String(entries.getValue("raw/sleep-log.txt")))
        assertTrue(String(entries.getValue("README.txt")).contains("app_version: test"))
    }

    @Test
    fun emptyHistoryStillExports() {
        val out = ByteArrayOutputStream()
        SleepExport.writeZip(out, SleepLog(epoch, emptyList(), emptyList()), zone, emptyMap(), emptyMap())
        assertTrue(out.size() > 0)
        assertEquals(emptyList(), SleepExport.splitNights(SleepLog(epoch, emptyList(), emptyList())))
    }
}
