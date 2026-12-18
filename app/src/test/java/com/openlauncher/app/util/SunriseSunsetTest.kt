package com.openlauncher.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SunriseSunsetTest {

    private fun at(zone: String, y: Int, m: Int, d: Int, h: Int, min: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone(zone)).apply { clear(); set(y, m - 1, d, h, min) }

    private fun assertNear(expectedMinutes: Int, actual: Int, label: String) =
        assertTrue("$label: expected ~${expectedMinutes / 60}:${expectedMinutes % 60}, got ${actual / 60}:${actual % 60}",
            kotlin.math.abs(expectedMinutes - actual) <= 10)

    @Test fun virginiaInWinter() {
        // Harrisonburg, VA, 14 Dec: sunrise ~7:20, sunset ~16:56 (EST)
        val (rise, set) = SunriseSunset.localMinutes(38.45, -78.87, at("America/New_York", 2026, 12, 14, 12))
        assertNear(7 * 60 + 20, rise, "sunrise")
        assertNear(16 * 60 + 56, set, "sunset")
    }

    @Test fun denverInSummerWithDaylightSaving() {
        // Denver, 21 Jun: sunrise ~5:32, sunset ~20:31 (MDT)
        val (rise, set) = SunriseSunset.localMinutes(39.74, -104.99, at("America/Denver", 2026, 6, 21, 12))
        assertNear(5 * 60 + 32, rise, "sunrise")
        assertNear(20 * 60 + 31, set, "sunset")
    }

    @Test fun dayAndNight() {
        assertTrue(SunriseSunset.isDay(38.45, -78.87, at("America/New_York", 2026, 12, 14, 12)))
        assertFalse(SunriseSunset.isDay(38.45, -78.87, at("America/New_York", 2026, 12, 14, 18)))
        assertFalse(SunriseSunset.isDay(38.45, -78.87, at("America/New_York", 2026, 12, 14, 6)))
        assertEquals(true, SunriseSunset.isDay(39.74, -104.99, at("America/Denver", 2026, 6, 21, 20)))
    }
}
