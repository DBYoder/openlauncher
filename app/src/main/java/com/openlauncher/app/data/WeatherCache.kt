package com.openlauncher.app.data

import com.openlauncher.app.model.WeatherState
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * The last weather reading, kept so the widget has something to show on a head unit that is offline most of the time
 * (it only gets a connection now and then, from a phone hotspot or home Wi-Fi). Pure Kotlin: storage is the caller's.
 *
 * A reading is shown while it is younger than [MAX_AGE_MS] and the car is within [MAX_DISTANCE_M] of where it was
 * taken; after that it says more about the past than about the window.
 */
data class CachedWeather(val state: WeatherState, val lat: Double, val lon: Double) {

    fun usable(nowMs: Long, lat: Double?, lon: Double?): Boolean {
        val age = nowMs - state.fetchedAtMs
        if (age < 0 || age > MAX_AGE_MS) return false // negative: the clock was set back, don't trust it
        if (lat == null || lon == null) return true
        return approxDistanceM(this.lat, this.lon, lat, lon) <= MAX_DISTANCE_M
    }

    fun encode(): String = listOf(
        VERSION, state.fetchedAtMs, lat, lon, state.temperatureCelsius, state.weatherCode, state.windspeedKmh,
        if (state.isDay) 1 else 0,
    ).joinToString("|")

    companion object {
        const val MAX_AGE_MS = 6 * 60 * 60 * 1000L
        const val MAX_DISTANCE_M = 100_000.0
        private const val VERSION = "1"

        /** Null for anything this version did not write. */
        fun decode(s: String?): CachedWeather? {
            val f = s?.split('|') ?: return null
            if (f.size != 8 || f[0] != VERSION) return null
            return runCatching {
                CachedWeather(
                    WeatherState(
                        temperatureCelsius = f[4].toDouble(),
                        weatherCode = f[5].toInt(),
                        windspeedKmh = f[6].toDouble(),
                        isDay = f[7] == "1",
                        fetchedAtMs = f[1].toLong(),
                    ),
                    lat = f[2].toDouble(),
                    lon = f[3].toDouble(),
                )
            }.getOrNull()
        }

    }
}

/** Equirectangular approximation: plenty for 100-150 km thresholds. */
internal fun approxDistanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val x = Math.toRadians(lon2 - lon1) * cos(Math.toRadians((lat1 + lat2) / 2))
    val y = Math.toRadians(lat2 - lat1)
    return sqrt(x * x + y * y) * r
}

/** What to show under the temperature: "FORECAST" for a saved forecast, else [weatherAgeLabel]. */
fun weatherSourceLabel(state: WeatherState, nowMs: Long): String =
    if (state.isForecast) "FORECAST" else weatherAgeLabel(state.fetchedAtMs, nowMs)

/** "", or how old the reading is ("50 MIN AGO", "3 H AGO") once it is old enough to matter. */
fun weatherAgeLabel(fetchedAtMs: Long, nowMs: Long): String {
    if (fetchedAtMs <= 0) return ""
    val minutes = (nowMs - fetchedAtMs) / 60_000
    return when {
        minutes < 45 -> ""
        minutes < 90 -> "$minutes MIN AGO"
        else -> "${(minutes + 30) / 60} H AGO"
    }
}
