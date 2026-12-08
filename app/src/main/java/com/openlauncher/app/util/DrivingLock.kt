package com.openlauncher.app.util

/**
 * Whether editing (widget layout, shortcuts, Settings) should be locked because the car is moving.
 *
 * Locks at [lockAtMps] or faster; unlocks once the car has been below [unlockBelowMps] for [unlockAfterMs] (so a red
 * light is enough to change something), or when no fix has arrived for [staleAfterMs] (losing GPS must not lock the
 * screen for good). Between the two speeds it keeps its state, so creeping traffic does not flicker it.
 */
class DrivingLock(
    private val lockAtMps: Float = 10f / 3.6f,
    private val unlockBelowMps: Float = 5f / 3.6f,
    private val unlockAfterMs: Long = 3_000,
    private val staleAfterMs: Long = 15_000,
) {
    var locked = false
        private set

    private var lastFixMs: Long? = null
    private var slowSinceMs: Long? = null

    fun onFix(speedMps: Float, nowMs: Long): Boolean {
        lastFixMs = nowMs
        when {
            speedMps >= lockAtMps -> { locked = true; slowSinceMs = null }
            speedMps < unlockBelowMps -> if (slowSinceMs == null) slowSinceMs = nowMs
            else -> slowSinceMs = null
        }
        return evaluate(nowMs)
    }

    /** Call regularly (e.g. every second): the unlock delay and staleness depend on time passing without fixes. */
    fun tick(nowMs: Long): Boolean = evaluate(nowMs)

    private fun evaluate(nowMs: Long): Boolean {
        val last = lastFixMs
        if (last == null || nowMs - last > staleAfterMs) { locked = false; slowSinceMs = null; return locked }
        val slow = slowSinceMs
        if (locked && slow != null && nowMs - slow >= unlockAfterMs) locked = false
        return locked
    }
}
