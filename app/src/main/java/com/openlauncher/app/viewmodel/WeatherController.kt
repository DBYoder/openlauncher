package com.openlauncher.app.viewmodel

import android.app.Application
import android.content.Context
import com.openlauncher.app.data.CachedWeather
import com.openlauncher.app.data.WeatherApi
import com.openlauncher.app.model.WeatherState
import com.openlauncher.app.util.LocationData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/**
 * Current weather for the car's position. The last reading is kept on disk: a head unit is offline most of the time,
 * so after a reboot the widget shows the saved reading (with its age) until a connection brings a new one.
 * See [CachedWeather] for when it expires.
 */
class WeatherController(
    app: Application,
    private val scope: CoroutineScope,
    private val location: StateFlow<LocationData?>,
    private val minuteTicker: Flow<Unit>,
) {
    private val prefs = app.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
    private var cached: CachedWeather? = CachedWeather.decode(prefs.getString("last", null))

    private val _weather = MutableStateFlow(cached?.takeIf { it.usable(System.currentTimeMillis(), null, null) }?.state)
    val weather: StateFlow<WeatherState?> = _weather

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var job: Job? = null

    /** Fetches current weather; returns true on success. */
    private suspend fun fetchNow(lat: Double, lon: Double): Boolean = try {
        // Always request celsius — the state stores celsius and the widget
        // converts for display, so requesting fahrenheit just round-tripped
        // the value through two lossy conversions
        val cw = WeatherApi.service.getForecast(lat, lon, temperatureUnit = "celsius").currentWeather
        if (cw != null) {
            val state = WeatherState(
                temperatureCelsius = cw.temperature,
                weatherCode       = cw.weathercode,
                windspeedKmh      = cw.windspeed,
                isDay             = cw.isDay == 1,
                fetchedAtMs       = System.currentTimeMillis()
            )
            _weather.value = state
            CachedWeather(state, lat, lon).also {
                cached = it
                prefs.edit().putString("last", it.encode()).apply()
            }
        }
        _error.value = null
        cw != null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        _error.value = e.message
        false
    }

    fun fetch(lat: Double, lon: Double) {
        job?.cancel()
        job = scope.launch { fetchNow(lat, lon) }
    }

    /** Hides the saved reading once it is too old or the car is too far from where it was taken. */
    private fun expire(lat: Double?, lon: Double?) {
        val c = cached ?: return
        if (_weather.value != null && _weather.value == c.state && !c.usable(System.currentTimeMillis(), lat, lon))
            _weather.value = null
    }

    /**
     * Fetches on the first location fix, then every 30 minutes. The minute ticker covers the parked case where no
     * location updates arrive. A failed fetch (usually: no connection) retries after 2 minutes, so a short hotspot
     * session is not missed.
     */
    fun start() {
        scope.launch {
            var nextFetchMs = 0L
            merge(location.filterNotNull(), minuteTicker.mapNotNull { location.value }).collect { loc ->
                expire(loc.latitude, loc.longitude)
                val now = System.currentTimeMillis()
                if (now >= nextFetchMs && job?.isActive != true) {
                    nextFetchMs = now + 2 * 60 * 1_000L
                    job = launch {
                        if (fetchNow(loc.latitude, loc.longitude))
                            nextFetchMs = System.currentTimeMillis() + 30 * 60 * 1_000L
                    }
                }
            }
        }
        // Without a fix the reading still has to age out
        scope.launch { minuteTicker.collect { if (location.value == null) expire(null, null) } }
    }
}
