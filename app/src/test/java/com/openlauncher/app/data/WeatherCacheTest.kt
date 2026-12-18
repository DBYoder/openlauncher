package com.openlauncher.app.data

import com.openlauncher.app.model.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCacheTest {

    private val t0 = 1_800_000_000_000L
    private val cached = CachedWeather(
        WeatherState(temperatureCelsius = 21.5, weatherCode = 3, windspeedKmh = 12.0, isDay = true, fetchedAtMs = t0),
        lat = 40.0, lon = -105.0,
    )

    @Test fun roundTrips() {
        assertEquals(cached, CachedWeather.decode(cached.encode()))
    }

    @Test fun rejectsAnythingItDidNotWrite() {
        assertNull(CachedWeather.decode(null))
        assertNull(CachedWeather.decode(""))
        assertNull(CachedWeather.decode("2|1|2|3|4|5|6|1")) // other version
        assertNull(CachedWeather.decode("1|x|2|3|4|5|6|1")) // damaged number
        assertNull(CachedWeather.decode("1|1|2|3")) // truncated
    }

    @Test fun usableUntilSixHoursOld() {
        assertTrue(cached.usable(t0, null, null))
        assertTrue(cached.usable(t0 + CachedWeather.MAX_AGE_MS, null, null))
        assertFalse(cached.usable(t0 + CachedWeather.MAX_AGE_MS + 1, null, null))
    }

    @Test fun notUsableWhenTheClockWentBackwards() {
        assertFalse(cached.usable(t0 - 60_000, null, null))
    }

    @Test fun usableNearbyButNotFarAway() {
        assertTrue(cached.usable(t0, 40.5, -105.0)) // ~56 km north
        assertFalse(cached.usable(t0, 41.0, -105.0)) // ~111 km north
        assertFalse(cached.usable(t0, 40.0, -103.5)) // ~128 km east at this latitude
    }

    @Test fun ageLabelAppearsOnlyOnceItMatters() {
        assertEquals("", weatherAgeLabel(0, t0)) // unknown time
        assertEquals("", weatherAgeLabel(t0, t0 + 44 * 60_000))
        assertEquals("45 MIN AGO", weatherAgeLabel(t0, t0 + 45 * 60_000))
        assertEquals("2 H AGO", weatherAgeLabel(t0, t0 + 100 * 60_000))
        assertEquals("3 H AGO", weatherAgeLabel(t0, t0 + 170 * 60_000))
    }
}
