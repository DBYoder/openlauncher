package com.openlauncher.app.util

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Offline "which time zone is this point in": a world grid of ~2 km cells, each holding a zone id
 * (assets/tz_grid.bin, built by tools/tzdata/build_tz_grid.py from timezone-boundary-builder / OpenStreetMap data).
 * Pure Kotlin so it can be unit tested on the JVM.
 */
class TimeZoneGrid private constructor(
    private val width: Int,
    private val height: Int,
    private val cellDeg: Double,
    private val zones: List<String>,
    private val rowOffsets: IntArray,
    private val data: ByteArray,
    private val dataStart: Int
) {
    /** The zone id of the cell at this point, or null at sea. */
    fun zoneAt(lat: Double, lon: Double): String? {
        val (x, y) = cell(lat, lon)
        return zones[zoneIndex(x, y)].ifEmpty { null }
    }

    /**
     * The zone for this point: the cell's zone, else the nearest land zone within [searchCells] cells
     * (coasts, bridges and lakes the grid leaves empty), else the nautical zone for the longitude.
     */
    fun lookup(lat: Double, lon: Double, searchCells: Int = 10): String {
        val (x0, y0) = cell(lat, lon)
        zones[zoneIndex(x0, y0)].let { if (it.isNotEmpty()) return it }
        for (r in 1..searchCells) {
            var best = 0
            var bestDist = Int.MAX_VALUE
            for (dy in -r..r) for (dx in -r..r) {
                if (maxOf(abs(dx), abs(dy)) != r) continue // only this ring
                val y = y0 + dy
                if (y !in 0 until height) continue
                val z = zoneIndex(Math.floorMod(x0 + dx, width), y)
                val d = dx * dx + dy * dy
                if (z != 0 && d < bestDist) { best = z; bestDist = d }
            }
            if (best != 0) return zones[best]
        }
        return nauticalZone(lon)
    }

    private fun cell(lat: Double, lon: Double): Pair<Int, Int> {
        val x = Math.floorMod(floor((lon + 180.0) / cellDeg).toInt(), width)
        val y = floor((90.0 - lat) / cellDeg).toInt().coerceIn(0, height - 1)
        return x to y
    }

    private fun zoneIndex(x: Int, y: Int): Int {
        var p = dataStart + rowOffsets[y]
        fun next(): Int {
            var result = 0
            var shift = 0
            while (true) {
                val b = data[p++].toInt() and 0xFF
                result = result or ((b and 0x7F) shl shift)
                if (b < 0x80) return result
                shift += 7
            }
        }
        var left = x
        repeat(next()) {
            val zone = next()
            val length = next()
            if (left < length) return zone
            left -= length
        }
        return 0
    }

    companion object {
        const val ASSET = "tz_grid.bin"

        fun parse(bytes: ByteArray): TimeZoneGrid {
            val buf = ByteBuffer.wrap(bytes)
            val magic = ByteArray(4).also { buf.get(it) }
            require(String(magic, Charsets.US_ASCII) == "TZG1") { "not a time zone grid" }
            val width = buf.int
            val height = buf.int
            val cellDeg = buf.int / 1_000_000.0
            val zones = List(buf.short.toInt()) {
                val name = ByteArray(buf.get().toInt() and 0xFF).also { buf.get(it) }
                String(name, Charsets.UTF_8)
            }
            val offsets = IntArray(height) { buf.int }
            return TimeZoneGrid(width, height, cellDeg, zones, offsets, bytes, buf.position())
        }

        /** The sea-going zone for a longitude: whole hours from UTC, "Etc/GMT+5" being UTC-5 (POSIX sign). */
        fun nauticalZone(lon: Double): String {
            val hours = (lon / 15.0).roundToInt().coerceIn(-12, 12)
            return when {
                hours == 0 -> "Etc/GMT"
                hours > 0 -> "Etc/GMT-$hours"
                else -> "Etc/GMT+${-hours}"
            }
        }
    }
}

/**
 * Settles on a zone only after it has come up [confirmations] times in a row, so GPS wander along a
 * border does not flip the clock back and forth. Pure; fed one lookup per fix.
 */
class ZoneSettler(private val confirmations: Int = 3, initial: String? = null) {
    var zone: String? = initial
        private set
    private var candidate: String? = null
    private var seen = 0

    /** Returns true when [zone] changed. */
    fun offer(found: String): Boolean {
        if (zone == null) { zone = found; return true }
        if (found == zone) { candidate = null; seen = 0; return false }
        if (found == candidate) seen++ else { candidate = found; seen = 1 }
        if (seen >= confirmations) { zone = found; candidate = null; seen = 0; return true }
        return false
    }
}
