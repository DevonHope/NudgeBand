package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class DebugTest {
    @Test fun motionPacketRoundTrips() {
        val s = listOf(MotionSample(12, -980, 40), MotionSample(-2000, 2000, 0), MotionSample(0, 0, 1000))
        val b = MotionPacket.encode(s)
        assertEquals(19, b.size) // fits the default MTU (20 bytes of payload)
        assertEquals(s, MotionPacket.decode(b))
        assertEquals(1000.0, MotionSample(0, 0, 1000).magnitude)
    }

    @Test fun testAlarmCommandRoundTrips() {
        val c = ControlCommand.TestAlarm(15)
        assertEquals(listOf(0x07, 15), c.encode().map { it.toInt() and 0xFF })
        assertEquals(c, ControlCommand.decode(c.encode()))
    }

    @Test fun mockBandRunsTheTestAlarm() {
        val b = MockBand()
        var delay = -1
        var buzzed = false
        b.onTestAlarm = { delay = it }
        b.onBuzz = { _, _ -> buzzed = true }
        b.write(NudgeUuids.CONTROL, ControlCommand.TestAlarm(5).encode())
        assertEquals(5, delay)
        b.wakeForTest()
        val st = BandStatus.decode(b.read(NudgeUuids.STATUS))
        assertEquals(BandState.WAKING, st.state)
        assertEquals(WakeReason.TEST_BUZZ, st.lastWakeReason)
        assertEquals(true, buzzed)
    }

    @Test
    fun motorCheckRoundTrip() {
        for (m in MotorCheck.entries) {
            assertEquals(m, BandStatus.decode(BandStatus(motorCheck = m).encode()).motorCheck)
        }
        val b = BandStatus().encode()
        b[11] = 9
        assertEquals(MotorCheck.UNKNOWN, BandStatus.decode(b).motorCheck)
    }
}
