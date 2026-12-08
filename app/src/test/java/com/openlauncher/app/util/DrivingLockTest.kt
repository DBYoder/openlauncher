package com.openlauncher.app.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingLockTest {
    private val kmh = 1f / 3.6f

    @Test fun locksWhenDrivingAndUnlocksAtALight() {
        val lock = DrivingLock()
        assertFalse(lock.onFix(0f, 0))
        assertFalse(lock.onFix(8 * kmh, 1_000))   // pulling away: not yet
        assertTrue(lock.onFix(30 * kmh, 2_000))
        assertTrue(lock.onFix(0f, 10_000))        // just stopped
        assertTrue(lock.tick(12_000))
        assertFalse(lock.tick(13_000))            // stopped for 3 s
        assertTrue(lock.onFix(15 * kmh, 20_000))  // off again
    }

    @Test fun creepingTrafficDoesNotFlicker() {
        val lock = DrivingLock()
        lock.onFix(40 * kmh, 0)
        for (t in 1..60) assertTrue(lock.onFix(if (t % 2 == 0) 6 * kmh else 9 * kmh, t * 1_000L))
        // and slow-then-stopped only counts from when it got slow
        lock.onFix(2 * kmh, 61_000)
        lock.onFix(7 * kmh, 62_000)
        lock.onFix(1 * kmh, 63_000)
        assertTrue(lock.tick(65_000))
        assertFalse(lock.tick(66_000))
    }

    @Test fun losingGpsUnlocks() {
        val lock = DrivingLock()
        assertTrue(lock.onFix(100 * kmh, 0))
        assertTrue(lock.tick(15_000))
        assertFalse(lock.tick(15_001))
    }

    @Test fun neverLocksWithoutAFix() {
        val lock = DrivingLock()
        assertFalse(lock.tick(0))
        assertFalse(lock.tick(100_000))
    }

    @Test fun briefSlowdownBelowThresholdDoesNotUnlock() {
        val lock = DrivingLock()
        lock.onFix(50 * kmh, 0)
        lock.onFix(3 * kmh, 1_000)
        assertTrue(lock.onFix(3 * kmh, 3_000))
        assertTrue(lock.onFix(20 * kmh, 3_500))
        assertTrue(lock.tick(10_000))
    }
}
