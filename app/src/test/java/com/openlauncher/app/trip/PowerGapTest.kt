package com.openlauncher.app.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerGapTest {
    private val min = 60_000L
    private val hour = 60 * min

    @Test fun shortGapIsAnOrdinaryStop() {
        assertTrue(PowerGap.bridge(lastAliveMs = 10 * hour, lastEventMs = 10 * hour, nowMs = 10 * hour + 29 * min).isEmpty())
    }

    @Test fun longGapIsPausedFromSwitchOffToSwitchOn() {
        val off = 18 * hour
        val on = off + 14 * hour
        assertEquals(listOf(TrackEvent.Pause(off), TrackEvent.Resume(on)), PowerGap.bridge(off, off - 5_000, on))
    }

    @Test fun pauseIsNeverBeforeTheLastRecordedEvent() {
        val events = PowerGap.bridge(lastAliveMs = 5 * hour, lastEventMs = 6 * hour, nowMs = 9 * hour)
        assertEquals(TrackEvent.Pause(6 * hour), events.first())
    }

    @Test fun unknownOrBackwardsTimeChangesNothing() {
        assertTrue(PowerGap.bridge(0L, 0L, 9 * hour).isEmpty())
        assertTrue(PowerGap.bridge(9 * hour, 9 * hour, 2 * hour).isEmpty())
    }

    /** An overnight stop with the unit off leaves the trip's time and averages as if the night never happened. */
    @Test fun overnightIsLeftOutOfTimeAndAverages() {
        val d = DemoDrive.generate(listOf(Leg.drive(60, 60.0)))
        val t = TripTracker().also { it.start(d.startMs) }
        d.fixes.forEach { t.apply(TrackEvent.Gps(it)) }
        val evening = t.snapshot(d.fixes.last().timeMs)

        val off = d.fixes.last().timeMs
        val nextMorning = off + 12 * hour
        PowerGap.bridge(off, t.lastEventMs, nextMorning).forEach(t::apply)
        val morning = t.snapshot(nextMorning + 1_000)

        assertEquals(TripStatus.RUNNING, morning.status)
        assertTrue("elapsed grew by ${morning.elapsedMs - evening.elapsedMs} ms", morning.elapsedMs - evening.elapsedMs <= 1_000)
        assertEquals(evening.stopCount, morning.stopCount)
        assertEquals(evening.avgSpeedOverallMps, morning.avgSpeedOverallMps, 0.05)
    }
}
