package com.openlauncher.app.viewmodel

import android.app.Application
import android.content.Context
import android.util.Log
import com.openlauncher.app.util.LocationData
import com.openlauncher.app.util.TimeZoneGrid
import com.openlauncher.app.util.ZoneSettler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.TimeZone
import kotlin.math.abs

/**
 * Keeps the launcher's clocks on the time zone the car is in, from GPS and an offline map, whatever zone the
 * head unit itself is set to. An app cannot change the system zone, so this sets the zone for this app only
 * (TimeZone.setDefault): the clock widget, day/night switching and trip times all follow it.
 */
class TimeZoneController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val location: StateFlow<LocationData?>,
    private val enabled: Flow<Boolean>
) {
    private val prefs = app.getSharedPreferences("time_zone", Context.MODE_PRIVATE)
    private val settler = ZoneSettler(initial = prefs.getString("zone", null))
    private var grid: TimeZoneGrid? = null
    private var lastLat = Double.NaN
    private var lastLon = Double.NaN

    private val _zone = MutableStateFlow(settler.zone)
    /** The zone GPS says the car is in (the last one seen when there is no fix yet), or null before the first fix. */
    val zone: StateFlow<String?> = _zone

    fun start() {
        scope.launch(Dispatchers.Default) {
            grid = runCatching { app.assets.open(TimeZoneGrid.ASSET).use { TimeZoneGrid.parse(it.readBytes()) } }
                .onFailure { Log.w("TimeZoneController", "Time zone map didn't load", it) }
                .getOrNull()
            combine(location, enabled) { loc, on -> loc to on }.distinctUntilChanged().collect { (loc, on) ->
                if (loc != null) update(loc)
                apply(on)
            }
        }
    }

    private fun update(loc: LocationData) {
        val g = grid ?: return
        // A lookup per ~1 km is plenty; GPS gives a fix a second
        if (abs(loc.latitude - lastLat) < 0.01 && abs(loc.longitude - lastLon) < 0.01) return
        lastLat = loc.latitude
        lastLon = loc.longitude
        if (settler.offer(g.lookup(loc.latitude, loc.longitude))) {
            _zone.value = settler.zone
            prefs.edit().putString("zone", settler.zone).apply()
        }
    }

    /**
     * Checked on every fix, not only when the zone changes: Android resets an app's zone to the system one
     * when the system zone changes, and this puts it back.
     */
    private fun apply(on: Boolean) {
        val want = _zone.value
        when {
            on && want != null -> if (TimeZone.getDefault().id != want) TimeZone.setDefault(TimeZone.getTimeZone(want))
            appliedByUs -> TimeZone.setDefault(null) // back to the system zone
        }
        appliedByUs = on && want != null
    }

    private var appliedByUs = false
}
