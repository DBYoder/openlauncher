package com.openlauncher.app.data

import com.openlauncher.app.model.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherForecastTest {
    private val t0 = 1_800_000_000_000L // fetch time
    private val hour0 = t0 / 1000 / 3600 * 3600 // start of the hour it was fetched in (Unix seconds)
    private val forecast = WeatherForecast(
        lat = 38.45, lon = -78.87, fetchedAtMs = t0,
        hours = (0 until 168).map { i -> ForecastHour(hour0 + i * 3600L, 10.0 + i % 24, if (i < 24) 0 else 61, 8.0, i % 24 in 7..18) },
    )

    @Test fun roundTrips() {
        assertEquals(forecast, WeatherForecast.decode(forecast.encode()))
    }

    @Test fun rejectsAnythingItDidNotWrite() {
        assertNull(WeatherForecast.decode(null))
        assertNull(WeatherForecast.decode(""))
        assertNull(WeatherForecast.decode("1|2|3|4|5|6|7|1")) // a CachedWeather line
        assertNull(WeatherForecast.decode("F1|1|2|3|4,5,6")) // short hour row
        assertNull(WeatherForecast.decode("F1|x|2|3"))
    }

    @Test fun givesTheHourContainingNow() {
        val inHour30 = t0 + 30 * 3_600_000L
        val s = forecast.at(inHour30, null, null)!!
        assertTrue(s.isForecast)
        assertEquals((hour0 + 30 * 3600L) * 1000, s.forecastHourMs)
        assertEquals(10.0 + 30 % 24, s.temperatureCelsius, 0.0)
        assertEquals(61, s.weatherCode)
    }

    @Test fun nothingBeforeItWasFetchedOrAfterItsLastHour() {
        assertNull(forecast.at(t0 - 1, null, null))
        val end = (hour0 + 168 * 3600L) * 1000
        assertTrue(forecast.at(end - 1, null, null) != null)
        assertNull(forecast.at(end, null, null))
    }

    @Test fun onlyNearWhereItWasFetched() {
        assertTrue(forecast.at(t0, 39.3, -78.87) != null) // ~95 km north
        assertNull(forecast.at(t0, 40.0, -78.87)) // ~170 km north
    }

    @Test fun buildsFromOpenMeteoArraysSkippingGaps() {
        val f = WeatherForecast.fromHourly(
            1.0, 2.0, t0,
            time = listOf(hour0, hour0 + 3600, hour0 + 7200),
            temperature = listOf(5.0, null, 7.0),
            weatherCode = listOf(3, 3, 3),
            windSpeed = null,
            isDay = listOf(0, 0, 1),
        )!!
        assertEquals(listOf(hour0, hour0 + 7200), f.hours.map { it.startSec })
        assertFalse(f.hours[0].isDay)
        assertTrue(f.hours[1].isDay)
        assertNull(WeatherForecast.fromHourly(1.0, 2.0, t0, null, null, null, null, null))
    }

    @Test fun choosesFreshReadingThenForecastThenOldReading() {
        val live = CachedWeather(WeatherState(21.0, 2, 5.0, true, fetchedAtMs = t0), 38.45, -78.87)
        // Fresh reading wins
        assertEquals(live.state, chooseWeather(live, forecast, t0 + 30 * 60_000L, null, null))
        // After an hour the forecast for this hour takes over
        assertTrue(chooseWeather(live, forecast, t0 + LIVE_FRESH_MS, null, null)!!.isForecast)
        // No forecast: the reading is shown while still usable (6 h)
        assertEquals(live.state, chooseWeather(live, null, t0 + 3 * 3_600_000L, null, null))
        assertNull(chooseWeather(live, null, t0 + 7 * 3_600_000L, null, null))
        // Days later, only the forecast is left
        assertTrue(chooseWeather(live, forecast, t0 + 3 * 86_400_000L, null, null)!!.isForecast)
        assertNull(chooseWeather(null, null, t0, null, null))
    }

    @Test fun labelsForecastsAsForecasts() {
        assertEquals("FORECAST", weatherSourceLabel(forecast.at(t0 + 5 * 3_600_000L, null, null)!!, t0 + 5 * 3_600_000L))
        assertEquals("", weatherSourceLabel(WeatherState(1.0, 0, 0.0, true, fetchedAtMs = t0), t0))
    }
}
