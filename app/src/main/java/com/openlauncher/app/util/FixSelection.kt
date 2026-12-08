package com.openlauncher.app.util

/**
 * Decides which location fixes the launcher shows. Pure Kotlin so it can be unit-tested.
 *
 * GPS is the source; network (cell / Wi-Fi) fixes are only a fallback for when GPS has gone quiet. A network fix has
 * no speed or altitude, so letting it through while GPS works made the speedometer drop to 0 and the altimeter to 0 m
 * whenever one arrived mid-drive.
 *
 * Times are from a monotonic clock (SystemClock.elapsedRealtime), so wall-clock changes cannot confuse it.
 */
class FixSelection(private val gpsQuietAfterMs: Long = 10_000L) {
    private var lastGpsMs: Long? = null

    /** True if a fix from [isGps] at [nowMs] should be shown. */
    fun accept(isGps: Boolean, nowMs: Long): Boolean {
        if (isGps) { lastGpsMs = nowMs; return true }
        val last = lastGpsMs ?: return true
        return nowMs - last >= gpsQuietAfterMs
    }

    fun reset() { lastGpsMs = null }
}
