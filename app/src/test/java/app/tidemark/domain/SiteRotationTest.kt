package app.tidemark.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteRotationTest {

    private val sites = listOf(
        RotationSite(1, 0, true),
        RotationSite(2, 1, false),
        RotationSite(3, 2, true),
        RotationSite(4, 3, true),
        RotationSite(9, 4, true, isUnknown = true),
    )

    @Test
    fun `ordered mode moves to the next enabled site and skips disabled ones`() {
        assertEquals(3L, SiteRotation.next(sites, lastSiteId = 1, emptyMap(), RotationMode.ORDERED))
        assertEquals(4L, SiteRotation.next(sites, lastSiteId = 3, emptyMap(), RotationMode.ORDERED))
    }

    @Test
    fun `ordered mode wraps around and never suggests the unknown placeholder`() {
        assertEquals(1L, SiteRotation.next(sites, lastSiteId = 4, emptyMap(), RotationMode.ORDERED))
        assertEquals(1L, SiteRotation.next(sites, lastSiteId = 9, emptyMap(), RotationMode.ORDERED))
    }

    @Test
    fun `ordered mode starts at the first enabled site when nothing was used`() {
        assertEquals(1L, SiteRotation.next(sites, lastSiteId = null, emptyMap(), RotationMode.ORDERED))
        // A last site that no longer exists is treated the same way.
        assertEquals(1L, SiteRotation.next(sites, lastSiteId = 99, emptyMap(), RotationMode.ORDERED))
    }

    @Test
    fun `ordered mode copes when the last used site is now disabled`() {
        assertEquals(3L, SiteRotation.next(sites, lastSiteId = 2, emptyMap(), RotationMode.ORDERED))
    }

    @Test
    fun `least recent mode prefers never-used sites then the oldest`() {
        val used = mapOf(1L to 500L, 3L to 100L)
        // Site 4 has never been used, so it comes first.
        assertEquals(4L, SiteRotation.next(sites, lastSiteId = 1, used, RotationMode.LEAST_RECENT))
        val allUsed = mapOf(1L to 500L, 3L to 100L, 4L to 900L)
        assertEquals(3L, SiteRotation.next(sites, lastSiteId = 4, allUsed, RotationMode.LEAST_RECENT))
    }

    @Test
    fun `least recent mode ignores disabled and unknown sites`() {
        val used = mapOf(1L to 500L, 3L to 400L, 4L to 300L)
        val next = SiteRotation.next(sites, lastSiteId = 1, used, RotationMode.LEAST_RECENT)
        assertEquals(4L, next)
    }

    @Test
    fun `no enabled sites means no recommendation`() {
        val disabled = listOf(RotationSite(1, 0, false), RotationSite(9, 1, true, isUnknown = true))
        assertNull(SiteRotation.next(disabled, null, emptyMap(), RotationMode.ORDERED))
        assertNull(SiteRotation.next(disabled, null, emptyMap(), RotationMode.LEAST_RECENT))
        assertNull(SiteRotation.next(emptyList(), null, emptyMap(), RotationMode.ORDERED))
    }

    @Test
    fun `a full cycle visits every enabled site once`() {
        val enabled = listOf(RotationSite(1, 0, true), RotationSite(2, 1, true), RotationSite(3, 2, true))
        var last: Long? = null
        val visited = mutableListOf<Long>()
        repeat(3) {
            last = SiteRotation.next(enabled, last, emptyMap(), RotationMode.ORDERED)
            visited += last!!
        }
        assertEquals(listOf(1L, 2L, 3L), visited)
        assertEquals(1L, SiteRotation.next(enabled, last, emptyMap(), RotationMode.ORDERED))
    }
}
