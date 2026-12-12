package com.openlauncher.app.data

import com.openlauncher.app.model.WeatherState

/** One hour of a saved forecast: from [startSec] (Unix seconds) for an hour. */
data class ForecastHour(val startSec: Long, val tempC: Double, val code: Int, val windKmh: Double, val isDay: Boolean)

/**
 * The hourly forecast for the next 7 days, saved whenever the head unit is online, so the weather widget still has
 * something sensible to show when it is not: the forecast for the current hour, labelled as a forecast. It is used
 * while the car is within [MAX_DISTANCE_M] of where it was fetched and until its last hour has passed. Pure Kotlin.
 */
data class WeatherForecast(val lat: Double, val lon: Double, val fetchedAtMs: Long, val hours: List<ForecastHour>) {

    /** The forecast for the hour containing [nowMs], or null if it does not cover now or the car is too far away. */
    fun at(nowMs: Long, lat: Double?, lon: Double?): WeatherState? {
        if (hours.isEmpty() || nowMs < fetchedAtMs) return null // before it was fetched: the clock was set back
        if (lat != null && lon != null && approxDistanceM(this.lat, this.lon, lat, lon) > MAX_DISTANCE_M) return null
        val nowSec = nowMs / 1000
        val hour = hours.lastOrNull { it.startSec <= nowSec } ?: return null
        if (nowSec >= hour.startSec + 3600) return null // past the last hour
        return WeatherState(
            temperatureCelsius = hour.tempC,
            weatherCode = hour.code,
            windspeedKmh = hour.windKmh,
            isDay = hour.isDay,
            fetchedAtMs = fetchedAtMs,
            forecastHourMs = hour.startSec * 1000,
        )
    }

    fun encode(): String = buildString {
        append(VERSION).append('|').append(fetchedAtMs).append('|').append(lat).append('|').append(lon)
        for (h in hours) {
            append('|').append(h.startSec).append(',').append(h.tempC).append(',').append(h.code).append(',')
                .append(h.windKmh).append(',').append(if (h.isDay) 1 else 0)
        }
    }

    companion object {
        const val MAX_DISTANCE_M = 150_000.0
        private const val VERSION = "F1"

        /** Null for anything this version did not write. */
        fun decode(s: String?): WeatherForecast? {
            val f = s?.split('|') ?: return null
            if (f.size < 4 || f[0] != VERSION) return null
            return runCatching {
                val hours = f.drop(4).map { row ->
                    val c = row.split(',')
                    require(c.size == 5)
                    ForecastHour(c[0].toLong(), c[1].toDouble(), c[2].toInt(), c[3].toDouble(), c[4] == "1")
                }
                WeatherForecast(f[2].toDouble(), f[3].toDouble(), f[1].toLong(), hours)
            }.getOrNull()
        }

        /** From Open-Meteo's parallel hourly arrays; hours with a missing value are left out. Null if none is usable. */
        fun fromHourly(
            lat: Double, lon: Double, fetchedAtMs: Long,
            time: List<Long>?, temperature: List<Double?>?, weatherCode: List<Int?>?, windSpeed: List<Double?>?, isDay: List<Int?>?,
        ): WeatherForecast? {
            if (time == null) return null
            val hours = time.indices.mapNotNull { i ->
                val temp = temperature?.getOrNull(i) ?: return@mapNotNull null
                val code = weatherCode?.getOrNull(i) ?: return@mapNotNull null
                ForecastHour(time[i], temp, code, windSpeed?.getOrNull(i) ?: 0.0, (isDay?.getOrNull(i) ?: 1) == 1)
            }
            return if (hours.isEmpty()) null else WeatherForecast(lat, lon, fetchedAtMs, hours)
        }
    }
}

/**
 * What the weather widget shows: a fresh reading (under [LIVE_FRESH_MS] old) first, then the saved forecast for this
 * hour, then an older reading while it is still usable (see [CachedWeather]), else nothing.
 */
fun chooseWeather(live: CachedWeather?, forecast: WeatherForecast?, nowMs: Long, lat: Double?, lon: Double?): WeatherState? {
    if (live != null && live.usable(nowMs, lat, lon) && nowMs - live.state.fetchedAtMs < LIVE_FRESH_MS) return live.state
    forecast?.at(nowMs, lat, lon)?.let { return it }
    return live?.takeIf { it.usable(nowMs, lat, lon) }?.state
}

const val LIVE_FRESH_MS = 60 * 60 * 1000L
