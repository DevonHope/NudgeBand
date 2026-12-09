package io.github.devonhope.nudgeband.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BandNameTest {
    @Test fun rules() {
        assertNull(BandName.problem("Bedroom band"))
        assertNull(BandName.problem("  trimmed  "))
        assertNull(BandName.problem("12345678901234567890"))
        assertNotNull(BandName.problem("123456789012345678901"))
        assertNotNull(BandName.problem("   "))
        assertNotNull(BandName.problem("a\nb"))
        assertNotNull(BandName.problem("\u00e9".repeat(11))) // 22 bytes in UTF-8
        assertFailsWith<IllegalArgumentException> { BandName.encode("") }
        assertEquals("Bande \u00e9t\u00e9", BandName.decode(BandName.encode(" Bande \u00e9t\u00e9 ")))
    }

    @Test fun mockBandRenames() {
        val b = MockBand()
        assertEquals(MockBand.Att.OK, b.write(NudgeUuids.NAME, BandName.encode("Kitchen")))
        assertEquals("Kitchen", BandName.decode(b.read(NudgeUuids.NAME)))
        assertEquals(MockBand.Att.VALUE_NOT_ALLOWED, b.write(NudgeUuids.NAME, ByteArray(0)))
    }
}
