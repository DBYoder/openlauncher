package com.openlauncher.app.trip

/**
 * Keeps the time the head unit spends switched off out of a running trip.
 *
 * The unit goes off (or into deep sleep) with the ignition, and the app does not run while it is off. So a long gap
 * between the last moment the app was running and now means the car was parked: the trip is paused at the start of
 * the gap and resumed at its end, so parked hours count neither towards the trip's time nor its average speed.
 * Gaps shorter than [DEFAULT_THRESHOLD_MS] (a fuel stop with the engine off) still count as an ordinary stop.
 */
object PowerGap {
    const val DEFAULT_THRESHOLD_MS = 30 * 60_000L

    /**
     * The events that take the gap between [lastAliveMs] and [nowMs] out of the trip, or none if the gap is short,
     * unknown ([lastAliveMs] 0) or negative (the clock went backwards, e.g. before the unit has synced its time).
     * The pause is never placed before [lastEventMs], the last thing already recorded.
     */
    fun bridge(lastAliveMs: Long, lastEventMs: Long, nowMs: Long, thresholdMs: Long = DEFAULT_THRESHOLD_MS): List<TrackEvent> {
        val from = maxOf(lastAliveMs, lastEventMs)
        if (from <= 0L || nowMs - from <= thresholdMs) return emptyList()
        return listOf(TrackEvent.Pause(from), TrackEvent.Resume(nowMs))
    }
}
