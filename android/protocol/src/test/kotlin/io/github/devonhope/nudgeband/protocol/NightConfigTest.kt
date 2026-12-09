package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NightConfigTest {
    @Test fun encodesLikeTheSpec() {
        val c = NightConfig(atTime = true, hour = 22, minute = 30, whenUndocked = true, undockDelayMinutes = 15)
        assertContentEquals(byteArrayOf(1, 3, 22, 30, 15, 0, 0, 0), c.encode())
        assertEquals(c, NightConfig.decode(c.encode()))
    }

    @Test fun moveToStopIsByte5() {
        val c = NightConfig(moveStopSeconds = 60)
        assertEquals(60, c.encode()[5].toInt())
        assertEquals(c, NightConfig.decode(c.encode()))
        assertFailsWith<IllegalArgumentException> { NightConfig(moveStopSeconds = 20).encode() }
        assertEquals(MockBand.Att.VALUE_NOT_ALLOWED, MockBand().write(NudgeUuids.NIGHT, byteArrayOf(1, 0, 22, 0, 15, 10, 0, 0)))
    }

    @Test fun defaultIsAutomatic() {
        assertTrue(NightConfig().automatic)
        assertContentEquals(byteArrayOf(1, 0, 22, 0, 15, 0, 0, 0), NightConfig().encode())
    }

    @Test fun rejectsBadValues() {
        assertFailsWith<IllegalArgumentException> { NightConfig(undockDelayMinutes = 121).encode() }
        assertFailsWith<IllegalArgumentException> { NightConfig(hour = 24).encode() }
        assertFailsWith<ProtocolException> { NightConfig.decode(byteArrayOf(2, 0, 0, 0, 0, 0, 0, 0)) }
    }

    @Test fun mockBandKeepsIt() {
        val band = MockBand()
        val c = NightConfig(whenUndocked = true, undockDelayMinutes = 30)
        assertEquals(MockBand.Att.OK, band.write(NudgeUuids.NIGHT, c.encode()))
        assertEquals(c, NightConfig.decode(band.read(NudgeUuids.NIGHT)))
        assertTrue(band.status().nightSaved)
        assertEquals(MockBand.Att.INVALID_LENGTH, band.write(NudgeUuids.NIGHT, byteArrayOf(1, 0)))
        assertEquals(MockBand.Att.VALUE_NOT_ALLOWED, band.write(NudgeUuids.NIGHT, byteArrayOf(1, 4, 22, 0, 15, 0, 0, 0)))
    }

    @Test fun statusFlagsRoundTrip() {
        val s = BandStatus(nightSaved = true, nightStarted = true, state = BandState.WAITING_FOR_NIGHT)
        val back = BandStatus.decode(s.encode())
        assertTrue(back.nightSaved && back.nightStarted)
        assertEquals(BandState.WAITING_FOR_NIGHT, back.state)
        assertEquals(0xC0, s.encode()[3].toInt() and 0xC0)
    }

    @Test fun syncFollowsTheAlarmRule() {
        val a = NightConfig(atTime = true, hour = 23)
        val b = NightConfig(whenUndocked = true)
        assertEquals(NightSyncAction.UseBand(b), decideNightSync(a, false, b, true))
        assertEquals(NightSyncAction.SendToBand(a), decideNightSync(a, true, b, true))
        assertEquals(NightSyncAction.SendToBand(a), decideNightSync(a, false, NightConfig(), false))
        assertEquals(NightSyncAction.None, decideNightSync(a, true, null, true))
    }

    @Test fun nightStartedEventDecodes() {
        val e = LogPacket.Event(3, 1_700_000_000, LogEventKind.NIGHT_STARTED, 2)
        assertEquals(e, LogPacket.decode(e.encode()))
    }
}
