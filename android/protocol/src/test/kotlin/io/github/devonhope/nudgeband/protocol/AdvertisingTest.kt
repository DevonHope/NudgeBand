package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdvertisingTest {
    @Test
    fun timeSyncFlag() {
        assertTrue(Advertising.wantsTimeSync(byteArrayOf(0x4E, 0x01)))
        assertTrue(Advertising.wantsTimeSync(byteArrayOf(0x4E, 0x03)))
        assertFalse(Advertising.wantsTimeSync(byteArrayOf(0x4E, 0x00)))
        assertFalse(Advertising.wantsTimeSync(byteArrayOf(0x4F, 0x01)))
        assertFalse(Advertising.wantsTimeSync(byteArrayOf(0x4E)))
        assertFalse(Advertising.wantsTimeSync(null))
    }

    @Test
    fun filterMatchesTheFlag() {
        val data = byteArrayOf(0x4E, 0x01)
        val masked = data.indices.all { i ->
            (data[i].toInt() and Advertising.TIME_SYNC_FILTER_MASK[i].toInt()) ==
                (Advertising.TIME_SYNC_FILTER_DATA[i].toInt() and Advertising.TIME_SYNC_FILTER_MASK[i].toInt())
        }
        assertTrue(masked)
    }
}
