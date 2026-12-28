package io.github.devonhope.nudgeband.update

import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.BandState
import io.github.devonhope.nudgeband.protocol.BandStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BandFirmwareTest {
    private val now = 1_767_225_600L // 2026-01-01 00:00 UTC

    private fun status(
        state: BandState = BandState.WAITING_FOR_NIGHT,
        battery: Int = 80,
        docked: Boolean = false,
        nextAlarm: Long = now + 10 * 3600,
        night: Boolean = false,
        minor: Int = 13,
    ) = BandStatus(
        state = state, batteryPercent = battery, docked = docked, timeSet = true,
        alarmArmed = nextAlarm != 0L, nextAlarmUtc = nextAlarm, nightStarted = night,
        firmwareMajor = 0, firmwareMinor = minor,
    )

    private val alarm = AlarmConfig(enabled = true, smartWake = true, windowMinutes = 30)

    @Test fun versionOrderAndParsing() {
        assertTrue(FirmwareVersion(0, 14) > FirmwareVersion(0, 13, 9))
        assertTrue(FirmwareVersion(0, 13, 1) > FirmwareVersion(0, 13, 0))
        assertEquals(FirmwareVersion(0, 13, 0), FirmwareVersion.fromAssetName("nudgeband-band-update-fw0.13.0.bin"))
        assertNull(FirmwareVersion.fromAssetName("nudgeband-app-v0.9.0.apk"))
        val hdr = ByteArray(64)
        byteArrayOf(0x3d, 0xb8.toByte(), 0xf3.toByte(), 0x96.toByte()).copyInto(hdr)
        hdr[20] = 0; hdr[21] = 13; hdr[22] = 2; hdr[23] = 1
        assertEquals(FirmwareVersion(0, 13, 0x0102), FirmwareVersion.fromImage(hdr))
        hdr[0] = 0
        assertNull(FirmwareVersion.fromImage(hdr))
        assertNull(FirmwareVersion.fromImage(ByteArray(8)))
    }

    @Test fun allowedDuringTheDay() {
        assertNull(updateBlock(status(), alarm, now))
        assertNull(updateBlock(status(state = BandState.IDLE, nextAlarm = 0), null, now))
    }

    @Test fun sameRulesAsTheBand() {
        for (s in listOf(BandState.TRACKING, BandState.IN_WINDOW, BandState.WAKING, BandState.WAITING_TO_REPEAT, BandState.DONE)) {
            assertEquals(UpdateBlock.ALARM_BUSY, updateBlock(status(state = s, docked = true), alarm, now))
        }
        assertEquals(UpdateBlock.ALARM_BUSY, updateBlock(status(night = true), alarm, now))
        // window = alarm - 30 min; blocked from 2 h before the window
        val windowStart = now + 10 * 3600 - 30 * 60
        assertNull(updateBlock(status(), alarm, windowStart - UPDATE_ALARM_MARGIN_S - 1))
        assertEquals(UpdateBlock.NEAR_ALARM, updateBlock(status(), alarm, windowStart - UPDATE_ALARM_MARGIN_S))
        assertEquals(UpdateBlock.LOW_BATTERY, updateBlock(status(battery = 29), alarm, now))
        assertEquals(UpdateBlock.LOW_BATTERY, updateBlock(status(battery = 0xFF), alarm, now))
        assertNull(updateBlock(status(battery = 5, docked = true), alarm, now))
        assertEquals(UpdateBlock.DOWNGRADE, updateBlock(status(), alarm, now, FirmwareVersion(0, 12, 9)))
        assertNull(updateBlock(status(docked = true), alarm, now, FirmwareVersion(0, 12, 9)))
        assertEquals(UpdateBlock.NO_BOOTLOADER, updateBlock(status(minor = 12), alarm, now))
    }

    @Test fun picksNewestFirmware() {
        fun rel(tag: String, fw: String?, pre: Boolean = false) = ReleaseInfo(
            tag, tag, pre, false, "https://example.invalid/$tag", null, null, null,
            fw?.let { "nudgeband-band-update-fw$it.bin" }, fw?.let { "https://example.invalid/$tag/fw.bin" }, null,
        )
        val list = listOf(rel("v1.0.0", null), rel("v0.9.2", "0.13.0"), rel("v0.9.3-beta.1", "0.14.0", pre = true))
        assertEquals(FirmwareVersion(0, 14, 0), pickFirmware(FirmwareVersion(0, 13, 0), list)?.second)
        assertEquals(null, pickFirmware(FirmwareVersion(0, 13, 0), list, includePreReleases = false))
        assertEquals("v0.9.2", pickFirmware(FirmwareVersion(0, 12, 0), list, includePreReleases = false)?.first?.tag)
        // A band on 0.13.1 reports 0.13 (Status has no revision): 0.13.1 must not be offered again.
        val same = listOf(rel("v0.10.0-beta.1", "0.13.1"))
        assertNull(pickFirmware(FirmwareVersion(0, 13, 0), same))
    }
}
