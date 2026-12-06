package com.ironpulse.app

import com.ironpulse.app.data.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun compareSemver_detectsNewerPatchMinorAndMajorVersions() {
        assertTrue(AppUpdater.compareSemver("v3.5.1", "3.5.0") > 0)
        assertTrue(AppUpdater.compareSemver("v3.6.0", "3.5.9") > 0)
        assertTrue(AppUpdater.compareSemver("v4.0.0", "3.9.9") > 0)
        assertTrue(AppUpdater.compareSemver("3.10.0", "3.9.0") > 0)
    }

    @Test
    fun compareSemver_returnsZeroWhenEqualAndNegativeWhenOlder() {
        assertEquals(0, AppUpdater.compareSemver("v3.5.0", "3.5.0"))
        assertEquals(0, AppUpdater.compareSemver("V3.5.0", "v3.5.0"))
        assertTrue(AppUpdater.compareSemver("v3.4.0", "3.5.0") < 0)
    }

    @Test
    fun formatBytesMb_formatsNicely() {
        assertEquals("0.0 MB", AppUpdater.formatBytesMb(0L))
        assertEquals("75.0 MB", AppUpdater.formatBytesMb(75L * 1024L * 1024L))
    }
}
