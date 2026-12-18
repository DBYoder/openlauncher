package com.openlauncher.app.trip

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Developer option: plays a short fake drive (town, a red light, highway, a stop) in real time, one fix a second, as if
 * it came from the GPS. The speedometer, heading, driving lock and a running trip all see it, so they can be checked
 * parked in the driveway. Real GPS fixes are ignored while it plays. It is never saved: it ends by itself after
 * [ROUTE] (about 9 minutes), when stopped, or when the app's process ends.
 */
object SimulatedDrive {
    /** Town at 30 mph, a red light, highway at 65 mph, slowing to 25 mph, then parked. */
    val ROUTE = listOf(
        Leg.drive(2, 30.0), Leg.stop(0.5), Leg.drive(4, 65.0), Leg.drive(1, 25.0), Leg.stop(1.0),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _fixes = MutableSharedFlow<Fix>(extraBufferCapacity = 16)
    /** Every simulated fix, timestamped with the wall clock when it is played. */
    val fixes: SharedFlow<Fix> = _fixes

    /** Starts (or restarts) the drive from [lat]/[lon], heading west. */
    fun start(lat: Double, lon: Double) {
        stop()
        val drive = DemoDrive.generate(ROUTE, startMs = 0L, startLat = lat, startLon = lon)
        _running.value = true
        job = scope.launch {
            try {
                for (f in drive.fixes) {
                    val fix = f.copy(timeMs = System.currentTimeMillis())
                    _fixes.emit(fix)
                    TripStore.onFix(fix) // ignored unless a trip is running
                    delay(1_000)
                }
            } finally {
                _running.value = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _running.value = false
    }
}
