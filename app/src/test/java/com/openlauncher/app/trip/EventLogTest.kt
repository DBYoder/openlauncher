package com.openlauncher.app.trip

import org.junit.Test

// kotlin.test-style helpers over JUnit 4 (JUnit's assertTrue takes the message first; assertEquals(double, double) is deprecated).
private fun assertTrue(cond: Boolean, msg: String = "") = org.junit.Assert.assertTrue(msg, cond)
private fun assertFalse(cond: Boolean, msg: String = "") = org.junit.Assert.assertFalse(msg, cond)
private fun assertEquals(expected: Any?, actual: Any?) = org.junit.Assert.assertEquals(expected, actual)
private fun assertNull(actual: Any?) = org.junit.Assert.assertNull(actual)

class EventLogTest {
    @Test fun eventsRoundTripAndSkipDamagedLines() {
        val events = listOf(
            TrackEvent.Start(1000), TrackEvent.Gps(Fix(2000, 38.5, -78.9, 12.5, 4.0)),
            TrackEvent.Gps(Fix(3000, 38.51, -78.91)), TrackEvent.Pause(4000), TrackEvent.Resume(5000), TrackEvent.Finish(6000),
        )
        val lines = events.map(EventLog::encode)
        assertEquals(events, EventLog.decodeAll(lines.asSequence()))
        val damaged = lines + lines[1].dropLast(6) // crash mid-write
        assertEquals(events, EventLog.decodeAll(damaged.asSequence()))
        assertNull(EventLog.decode(""))
        assertNull(EventLog.decode("X|1"))
    }

    @Test fun rejectsMalformedLines() {
        assertNull(EventLog.decode("S"))
        assertNull(EventLog.decode("S|"))
        assertNull(EventLog.decode("S|12x"))
        assertNull(EventLog.decode("G|2000|38.5|-78.9|12.5"))        // five fields
        assertNull(EventLog.decode("G|2000|38.5|-78.9|12.5|4.0|9"))  // seven fields
        assertNull(EventLog.decode("G|2000|abc|-78.9|12.5|4.0"))
        assertNull(EventLog.decode("GX2000|38.5|-78.9||"))
        assertEquals(TrackEvent.Gps(Fix(2000, 38.5, -78.9, null, null)), EventLog.decode("G|2000|38.5|-78.9||"))
        assertEquals(TrackEvent.Start(7), EventLog.decode("  S|7 \r"))
    }

    @Test fun streamingReplayMatchesListReplay() {
        val d = DemoDrive.generate()
        val log = listOf(EventLog.encode(TrackEvent.Start(d.startMs))) +
            d.fixes.take(3000).map { EventLog.encode(TrackEvent.Gps(it)) } + "G|garbage" +
            EventLog.encode(TrackEvent.Pause(d.fixes[2999].timeMs))
        val t = d.fixes[2999].timeMs + 60_000
        assertEquals(
            TripTracker.replay(EventLog.decodeAll(log.asSequence())).snapshot(t),
            EventLog.replay(log.asSequence()).snapshot(t),
        )
    }

    @Test fun replayFromStoredLogMatchesLiveRun() {
        val d = DemoDrive.generate()
        val live = TripTracker().also { it.start(d.startMs) }
        val log = arrayListOf(EventLog.encode(TrackEvent.Start(d.startMs)))
        for (f in d.fixes.take(5000)) { val e = TrackEvent.Gps(f); live.apply(e); log += EventLog.encode(e) }
        val replayed = TripTracker.replay(EventLog.decodeAll(log.asSequence()))
        val t = d.fixes[4999].timeMs
        assertEquals(live.snapshot(t), replayed.snapshot(t))
    }
}
