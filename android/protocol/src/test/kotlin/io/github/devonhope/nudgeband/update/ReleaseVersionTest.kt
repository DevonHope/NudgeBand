package io.github.devonhope.nudgeband.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseVersionTest {
    private fun v(s: String) = ReleaseVersion.parse(s)!!

    @Test fun ordersLikeSemver() {
        val sorted = listOf("0.1.0", "0.6-test", "v0.6", "0.6.1-beta.1", "0.6.1-beta.2", "0.6.1-beta.10", "0.6.1", "v1.0.0")
        val parsed = sorted.map(::v)
        for (i in 0 until parsed.size - 1) assertTrue(parsed[i] < parsed[i + 1], "${sorted[i]} < ${sorted[i + 1]}")
        assertEquals(v("0.6"), v("v0.6.0"))
        assertTrue(v("0.6.0-beta") < v("0.6.0-beta.1"))
        assertTrue(v("0.6.0-1") < v("0.6.0-alpha"))
    }

    @Test fun rejectsTagsThatAreNotVersions() {
        assertNull(ReleaseVersion.parse("nightly"))
        assertNull(ReleaseVersion.parse("v0.x"))
    }

    private fun rel(tag: String, pre: Boolean = false, draft: Boolean = false, apk: Boolean = true) =
        ReleaseInfo(tag, tag, pre, draft, "https://example.invalid/$tag", if (apk) "a.apk" else null,
            if (apk) "https://example.invalid/$tag/a.apk" else null, null)

    @Test fun picksNewestNewerReleaseWithAnApk() {
        val list = listOf(rel("v0.6-test", pre = true), rel("v0.7.0", draft = true), rel("v0.6.1-beta.1", pre = true),
            rel("v0.6.2", apk = false), rel("v0.5.0"))
        assertEquals("v0.6.1-beta.1", pickUpdate("0.1.0", list)?.tag)
        assertEquals("v0.5.0", pickUpdate("0.1.0", list, includePreReleases = false)?.tag)
        assertNull(pickUpdate("0.6.1-beta.1", list))
        assertNull(pickUpdate("0.7.0", list))
        assertNull(pickUpdate("dev", list))
    }
}
