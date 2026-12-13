package com.openlauncher.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

class TimeZoneGridTest {

    private val grid: TimeZoneGrid by lazy {
        val file = listOf("src/main/assets", "app/src/main/assets").map { File(it, TimeZoneGrid.ASSET) }.first { it.exists() }
        TimeZoneGrid.parse(file.readBytes())
    }

    /** Same clock now and from now on (the map merges zones that have the same clock from now on). */
    private fun assertSameClock(expected: String, actual: String) {
        val a = TimeZone.getTimeZone(expected)
        val b = TimeZone.getTimeZone(actual)
        val t = System.currentTimeMillis()
        for (day in 0 until 366 step 7) {
            val at = t + day * 86_400_000L
            assertEquals("$expected vs $actual", a.getOffset(at), b.getOffset(at))
        }
    }

    @Test fun usCities() {
        assertEquals("America/New_York", grid.lookup(40.71, -74.00))      // New York
        assertEquals("America/Chicago", grid.lookup(41.88, -87.63))       // Chicago
        assertEquals("America/Denver", grid.lookup(39.74, -104.99))       // Denver
        assertEquals("America/Phoenix", grid.lookup(33.45, -112.07))      // Phoenix: no daylight saving
        assertEquals("America/Los_Angeles", grid.lookup(34.05, -118.24))  // Los Angeles
        assertEquals("America/Anchorage", grid.lookup(61.22, -149.90))
        assertEquals("Pacific/Honolulu", grid.lookup(21.31, -157.86))
    }

    @Test fun zoneLinesInsideStates() {
        assertSameClock("America/Indiana/Indianapolis", grid.lookup(39.77, -86.16)) // Indianapolis: Eastern
        assertSameClock("America/Chicago", grid.lookup(41.59, -87.35))               // Gary, Indiana: Central
        assertSameClock("America/Denver", grid.lookup(31.76, -106.49))               // El Paso, Texas: Mountain
        assertSameClock("America/Chicago", grid.lookup(29.76, -95.37))               // Houston
        assertSameClock("America/Boise", grid.lookup(43.62, -116.20))                // Boise: Mountain
        assertSameClock("America/Los_Angeles", grid.lookup(46.42, -117.02))          // Lewiston, Idaho: Pacific
        assertSameClock("America/Kentucky/Louisville", grid.lookup(38.25, -85.76))
        assertSameClock("America/New_York", grid.lookup(38.45, -78.87))              // Harrisonburg, Virginia
    }

    @Test fun abroad() {
        assertEquals("Europe/London", grid.lookup(51.50, -0.12))
        assertSameClock("Europe/Berlin", grid.lookup(52.52, 13.40))
        assertEquals("Australia/Sydney", grid.lookup(-33.87, 151.21))
        assertSameClock("America/Toronto", grid.lookup(43.65, -79.38))
        assertSameClock("America/Regina", grid.lookup(50.45, -104.61)) // Saskatchewan: no daylight saving
        assertEquals("America/St_Johns", grid.lookup(47.56, -52.71))  // Newfoundland: half hour
    }

    @Test fun coastAndSea() {
        // Out in the bay the cell is empty; the nearest land zone is used
        assertEquals("America/New_York", grid.lookup(40.55, -73.95))
        assertNull(grid.zoneAt(35.0, -40.0))
        assertEquals("Etc/GMT+3", grid.lookup(35.0, -40.0))  // mid-Atlantic: UTC-3
        assertEquals("Etc/GMT+12", grid.lookup(0.0, -179.9))
    }

    @Test fun edgesOfTheWorldDoNotCrash() {
        for (lat in listOf(90.0, 89.999, -89.999, -90.0)) for (lon in listOf(-180.0, 179.999, 180.0)) grid.lookup(lat, lon)
    }

    @Test fun nauticalZones() {
        assertEquals("Etc/GMT", TimeZoneGrid.nauticalZone(7.0))
        assertEquals("Etc/GMT+5", TimeZoneGrid.nauticalZone(-75.0))
        assertEquals("Etc/GMT-9", TimeZoneGrid.nauticalZone(135.0))
        assertEquals(-5 * 3_600_000, TimeZone.getTimeZone(TimeZoneGrid.nauticalZone(-75.0)).rawOffset)
    }

    @Test fun settlerIgnoresBorderWander() {
        val s = ZoneSettler(confirmations = 3)
        assertTrue(s.offer("America/Chicago"))           // first fix: taken at once
        assertFalse(s.offer("America/New_York"))
        assertFalse(s.offer("America/Chicago"))          // back again: the count starts over
        assertFalse(s.offer("America/New_York"))
        assertFalse(s.offer("America/New_York"))
        assertTrue(s.offer("America/New_York"))          // third in a row: changed
        assertEquals("America/New_York", s.zone)
    }

    @Test fun settlerStartsFromTheSavedZone() {
        val s = ZoneSettler(confirmations = 3, initial = "America/Denver")
        assertFalse(s.offer("America/Denver"))
        assertEquals("America/Denver", s.zone)
    }
}
