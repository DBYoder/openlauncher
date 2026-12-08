package com.openlauncher.app.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixSelectionTest {

    @Test fun networkFixesAreUsedUntilGpsHasAFix() {
        val s = FixSelection()
        assertTrue(s.accept(isGps = false, nowMs = 0))
        assertTrue(s.accept(isGps = true, nowMs = 1_000))
        assertFalse(s.accept(isGps = false, nowMs = 2_000))
    }

    @Test fun networkFixesAreIgnoredWhileGpsIsReporting() {
        val s = FixSelection(gpsQuietAfterMs = 10_000)
        for (t in 0L..60_000L step 1_000) {
            assertTrue(s.accept(isGps = true, nowMs = t))
            assertFalse(s.accept(isGps = false, nowMs = t + 500))
        }
    }

    @Test fun networkTakesOverWhenGpsGoesQuietAndGpsWinsBack() {
        val s = FixSelection(gpsQuietAfterMs = 10_000)
        s.accept(isGps = true, nowMs = 0)
        assertFalse(s.accept(isGps = false, nowMs = 9_999))
        assertTrue(s.accept(isGps = false, nowMs = 10_000)) // tunnel, parking garage
        assertTrue(s.accept(isGps = true, nowMs = 15_000))
        assertFalse(s.accept(isGps = false, nowMs = 16_000))
    }

    @Test fun resetForgetsTheLastGpsFix() {
        val s = FixSelection()
        s.accept(isGps = true, nowMs = 0)
        s.reset()
        assertTrue(s.accept(isGps = false, nowMs = 1))
    }
}
