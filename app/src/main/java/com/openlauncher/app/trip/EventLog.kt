package com.openlauncher.app.trip

/**
 * Event-log storage format: one text line per event, append-only, so a crash can only damage the last line,
 * which [decodeEvent] skips.
 */
object EventLog {
    fun encode(e: TrackEvent): String = when (e) {
        is TrackEvent.Start -> "S|${e.timeMs}"
        is TrackEvent.Pause -> "P|${e.timeMs}"
        is TrackEvent.Resume -> "R|${e.timeMs}"
        is TrackEvent.Finish -> "F|${e.timeMs}"
        is TrackEvent.Gps -> with(e.fix) { "G|$timeMs|$lat|$lon|${speedMps ?: ""}|${accuracyM ?: ""}" }
    }

    /**
     * Null for a blank, unknown or truncated line. Hand-split rather than [String.split]: reloading a week-long trip
     * (~250,000 lines) is mostly spent here, and this avoids building a list of substrings per line.
     */
    fun decode(line: String): TrackEvent? = try {
        val l = line.trim()
        if (l.length < 3 || l[1] != '|') null else when (l[0]) {
            'S' -> TrackEvent.Start(l.substring(2).toLong())
            'P' -> TrackEvent.Pause(l.substring(2).toLong())
            'R' -> TrackEvent.Resume(l.substring(2).toLong())
            'F' -> TrackEvent.Finish(l.substring(2).toLong())
            'G' -> {
                val a = l.indexOf('|', 2)
                val b = if (a < 0) -1 else l.indexOf('|', a + 1)
                val c = if (b < 0) -1 else l.indexOf('|', b + 1)
                val d = if (c < 0) -1 else l.indexOf('|', c + 1)
                if (d < 0 || l.indexOf('|', d + 1) >= 0) null // fewer or more than 6 fields
                else TrackEvent.Gps(
                    Fix(
                        l.substring(2, a).toLong(),
                        l.substring(a + 1, b).toDouble(),
                        l.substring(b + 1, c).toDouble(),
                        l.substring(c + 1, d).toDoubleOrNull(),
                        l.substring(d + 1).toDoubleOrNull(),
                    ),
                )
            }
            else -> null
        }
    } catch (e: RuntimeException) { null }

    /** Rebuilds a tracker from log lines one at a time, without holding every event in memory. */
    fun replay(lines: Sequence<String>, cfg: TrackerConfig = TrackerConfig()): TripTracker =
        TripTracker(cfg).also { t -> lines.forEach { line -> decode(line)?.let(t::apply) } }

    fun decodeAll(lines: Sequence<String>): List<TrackEvent> = lines.mapNotNull(::decode).toList()
}
