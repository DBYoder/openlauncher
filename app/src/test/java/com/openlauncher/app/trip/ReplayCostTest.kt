package com.openlauncher.app.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * How long the app takes to reload a long trip after it is restarted. [TripStore.init] does this off the main thread,
 * but the trip controls wait for it. A week-long road trip at one fix a second, recorded continuously while the trip
 * runs, is the case to beat: about 250,000 lines and 15 MB. Measured at ~0.3 s here (roughly 1-2 s on a head unit),
 * so the log is not compacted; revisit if this test starts failing.
 */
class ReplayCostTest {
    /** Seven days of ~9 h running trips (the drive from DemoDrive twice a day), paused overnight. */
    private fun weekLog(): List<String> {
        val lines = ArrayList<String>()
        var t = 1_800_000_000_000L
        lines += EventLog.encode(TrackEvent.Start(t))
        repeat(14) { half ->
            val drive = DemoDrive.generate(startMs = t, seed = half)
            drive.fixes.forEach { lines += EventLog.encode(TrackEvent.Gps(it)) }
            t = drive.fixes.last().timeMs
            if (half % 2 == 1) {
                lines += EventLog.encode(TrackEvent.Pause(t))
                t += 14 * 3_600_000L
                lines += EventLog.encode(TrackEvent.Resume(t))
            }
        }
        return lines
    }

    @Test fun weekLongTripReloadsQuickly() {
        val lines = weekLog()
        val file = File.createTempFile("trip", ".log").apply { deleteOnExit() }
        file.writeText(lines.joinToString("\n", postfix = "\n"))

        fun reload() = file.useLines { EventLog.replay(it) }
        val cold = run { val t0 = System.nanoTime(); reload(); (System.nanoTime() - t0) / 1_000_000 }
        repeat(2) { reload() }
        val runs = (1..5).map { val t0 = System.nanoTime(); reload(); (System.nanoTime() - t0) / 1_000_000 }
        val tracker = reload()

        println("Week-long trip: ${lines.size} events, ${file.length() / 1024} KB, reload ${cold} ms cold, ${runs.minOrNull()}–${runs.maxOrNull()} ms warm")
        assertEquals(TripStatus.RUNNING, tracker.status)
        // A regression guard (CI runners vary): 1.5 s here would mean several seconds on a head unit
        assertTrue("reload took ${runs.minOrNull()} ms", runs.minOrNull()!! < 1500)
    }
}
