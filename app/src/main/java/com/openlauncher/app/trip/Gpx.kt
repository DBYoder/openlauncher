package com.openlauncher.app.trip

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Turns a trip's event log into a GPX 1.1 track that map apps (Google Earth, Strava, OsmAnd, …) can open.
 * One track segment per stretch of driving: a pause ends a segment, a resume starts the next.
 */
object Gpx {
    /** Fixes less accurate than this are left out, as the trip tracker ignores them too. */
    const val MAX_ACCURACY_M = 50.0

    /** Null when the trip has no usable GPS fixes. */
    fun build(events: List<TrackEvent>, name: String, creator: String = "Open Launcher"): String? {
        val segments = ArrayList<MutableList<Fix>>()
        var current: MutableList<Fix>? = null
        for (e in events) {
            when (e) {
                is TrackEvent.Start, is TrackEvent.Resume -> current = null
                is TrackEvent.Pause, is TrackEvent.Finish -> current = null
                is TrackEvent.Gps -> {
                    val f = e.fix
                    if ((f.accuracyM ?: 0.0) > MAX_ACCURACY_M) continue
                    if (f.lat !in -90.0..90.0 || f.lon !in -180.0..180.0 || f.lat.isNaN() || f.lon.isNaN()) continue
                    val seg = current ?: ArrayList<Fix>().also { segments += it; current = it }
                    seg += f
                }
            }
        }
        if (segments.isEmpty()) return null

        val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<gpx version="1.1" creator="${escape(creator)}" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        sb.append("  <metadata><name>${escape(name)}</name><time>${time.format(Date(segments[0][0].timeMs))}</time></metadata>\n")
        sb.append("  <trk>\n    <name>${escape(name)}</name>\n")
        for (seg in segments) {
            sb.append("    <trkseg>\n")
            for (f in seg) {
                sb.append("      <trkpt lat=\"").append(coord(f.lat)).append("\" lon=\"").append(coord(f.lon)).append("\">")
                sb.append("<time>").append(time.format(Date(f.timeMs))).append("</time>")
                f.speedMps?.takeIf { it >= 0 }?.let {
                    sb.append("<extensions><speed>").append(String.format(Locale.US, "%.2f", it)).append("</speed></extensions>")
                }
                sb.append("</trkpt>\n")
            }
            sb.append("    </trkseg>\n")
        }
        sb.append("  </trk>\n</gpx>\n")
        return sb.toString()
    }

    private fun coord(v: Double) = String.format(Locale.US, "%.7f", v)

    private fun escape(s: String) = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
