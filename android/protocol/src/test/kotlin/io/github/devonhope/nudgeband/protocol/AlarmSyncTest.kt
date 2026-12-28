package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class AlarmSyncTest {
    private val six = AlarmConfig(enabled = true, hour = 6, minute = 30)
    private val seven = AlarmConfig(enabled = true, hour = 7, minute = 0)

    @Test fun bandWinsWhenItHasASavedAlarm() {
        assertEquals(AlarmSyncAction.UseBand(seven), decideAlarmSync(six, false, seven, true))
    }

    @Test fun unsentAlarmFromTheAppAsksFirst() {
        // 2026-12-11: a stale pending 07:45 silently replaced the band's alarm. Now the user picks.
        assertEquals(AlarmSyncAction.Ask(six, seven), decideAlarmSync(six, true, seven, true))
    }

    @Test fun bandWithOnlyItsDefaultGetsTheAppsCopy() {
        assertEquals(AlarmSyncAction.SendToBand(six), decideAlarmSync(six, false, AlarmConfig(), false))
    }

    @Test fun sameAlarmNeedsNoWrite() {
        assertEquals(AlarmSyncAction.UseBand(six), decideAlarmSync(six, true, six, false))
    }

    @Test fun firstConnectAdoptsTheBand() {
        assertEquals(AlarmSyncAction.UseBand(seven), decideAlarmSync(null, false, seven, true))
        assertEquals(AlarmSyncAction.UseBand(AlarmConfig()), decideAlarmSync(null, false, AlarmConfig(), false))
    }

    @Test fun unreadableBandDoesNothing() {
        assertEquals(AlarmSyncAction.None, decideAlarmSync(six, true, null, true))
    }

    @Test fun statusFlagRoundTrips() {
        val s = BandStatus(alarmSaved = true)
        assertEquals(true, BandStatus.decode(s.encode()).alarmSaved)
        assertEquals(0x20, s.encode()[3].toInt() and 0x20)
    }

    @Test fun mockBandSetsTheFlagOnWrite() {
        val b = MockBand()
        assertEquals(false, BandStatus.decode(b.read(NudgeUuids.STATUS)).alarmSaved)
        b.write(NudgeUuids.ALARM, six.encode())
        assertEquals(true, BandStatus.decode(b.read(NudgeUuids.STATUS)).alarmSaved)
    }
}
