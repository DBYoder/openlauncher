package com.openlauncher.app.data

// Pure Kotlin on purpose (no Android or Compose imports): the grid rules are unit-tested on the JVM.

const val GRID_COLS = 3
const val GRID_ROWS = 2

data class WidgetConfig(
    val id: String,          // a WidgetType.id; unknown ids (from another version) are kept but never shown
    val gridX: Int,          // column 0..(GRID_COLS-1)
    val gridY: Int,          // row    0..(GRID_ROWS-1)
    val spanX: Int = 1,
    val spanY: Int = 1,
    val enabled: Boolean = true
)

fun defaultWidgetLayout() = listOf(
    WidgetConfig("CLOCK",       gridX = 0, gridY = 0, spanX = 1, spanY = 1),
    WidgetConfig("WEATHER",     gridX = 1, gridY = 0, spanX = 1, spanY = 1),
    WidgetConfig("TELEMETRY",   gridX = 2, gridY = 0, spanX = 1, spanY = 2),
    WidgetConfig("NOW_PLAYING", gridX = 0, gridY = 1, spanX = 2, spanY = 1)
)

/**
 * Every widget the launcher knows, in library order. Adding a widget means adding an entry here; the compiler then
 * points at the two UI `when`s that need a branch (library icon and the widget itself).
 *
 * [storageKey] is the DataStore key that has always held the widget's on/off switch: keep it unchanged so saved
 * settings carry over between versions (and back to upstream builds).
 */
enum class WidgetType(
    val id: String,
    val title: String,
    val shortLabel: String,
    val description: String,
    val storageKey: String,
    val defaultVisible: Boolean,
) {
    CLOCK("CLOCK", "CLOCK", "CLOCK", "Time & date", "show_clock", true),
    WEATHER("WEATHER", "WEATHER", "WEATHER", "Current conditions", "show_weather", true),
    NOW_PLAYING("NOW_PLAYING", "NOW PLAYING", "NOW PLAYING", "Media controls", "show_now_playing", true),
    TELEMETRY("TELEMETRY", "COMPASS", "COMPASS", "Speed & heading", "show_telemetry", true),
    ALTIMETER("ALTIMETER", "ALTIMETER", "ALTIMETER", "Roll, pitch & altitude", "show_altimeter", false),
    SPEEDOMETER("SPEEDOMETER", "SPEED", "SPEED", "GPS speed", "show_speedometer", false),
    VITALS("VITALS", "VITALS", "VITALS", "Head Unit Health / Vitals", "show_vitals", false),
    TRIP_TRACKER("TRIP_TRACKER", "TRIP TRACKER", "TRIP", "Trip logs & stats", "show_trip_tracker", false),
    SOUNDBOARD("SOUNDBOARD", "SOUNDBOARD", "SOUND", "Custom sound pads", "show_soundboard", false);

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String): WidgetType? = byId[id]
        val defaultVisibleSet: Set<WidgetType> = entries.filter { it.defaultVisible }.toSet()
    }
}

/** Layout rules for the home-screen grid. Every function takes the ids that are switched on and returns a new layout. */
object WidgetGrid {

    /** The widgets that are drawn: enabled in the layout and switched on. */
    fun visible(layout: List<WidgetConfig>, visibleIds: Set<String>): List<WidgetConfig> =
        layout.filter { it.enabled && it.id in visibleIds }

    /** Moves [id] to ([x], [y]); widgets in the way are pushed to free cells. Hidden widgets are kept as they are. */
    fun move(layout: List<WidgetConfig>, visibleIds: Set<String>, id: String, x: Int, y: Int): List<WidgetConfig> {
        val (active, inactive) = layout.partition { it.enabled && it.id in visibleIds }
        return computeWidgetMove(active, id, x, y) + inactive
    }

    /** Resizes [id] (clamped to the grid edge); enlarging pushes neighbours aside instead of overlapping them. */
    fun resize(layout: List<WidgetConfig>, visibleIds: Set<String>, id: String, spanX: Int, spanY: Int): List<WidgetConfig> {
        val resized = layout.map { w ->
            if (w.id == id) w.copy(
                spanX = spanX.coerceIn(1, GRID_COLS - w.gridX),
                spanY = spanY.coerceIn(1, GRID_ROWS - w.gridY)
            ) else w
        }
        val (active, inactive) = resized.partition { it.enabled && it.id in visibleIds }
        val target = active.find { it.id == id } ?: return resized
        // No room for the neighbours it would push out: keep the old size rather than overlap
        return tryWidgetMove(active, id, target.gridX, target.gridY)?.plus(inactive) ?: layout
    }

    /**
     * Places [id] (not currently switched on) in the grid. If the grid is full, the largest multi-cell widget gives up
     * one row or column first. A widget that was placed before keeps its old size when a free area fits it, else it
     * comes back as 1x1. Returns null when there is no room at all.
     */
    fun add(layout: List<WidgetConfig>, visibleIds: Set<String>, id: String): List<WidgetConfig>? {
        var current = layout
        var cell = freeArea(current, visibleIds, 1, 1)
        if (cell == null) {
            val candidate = visible(current, visibleIds)
                .filter { it.spanX * it.spanY > 1 }
                .maxByOrNull { it.spanX * it.spanY }
            if (candidate != null) {
                current = current.map { w ->
                    if (w.id != candidate.id) w
                    else if (w.spanY > 1) w.copy(spanY = w.spanY - 1) else w.copy(spanX = w.spanX - 1)
                }
                cell = freeArea(current, visibleIds, 1, 1)
            }
        }
        val free = cell ?: return null

        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return current + WidgetConfig(id, free.first, free.second)
        val w = current[idx]
        val area = if (w.spanX > 1 || w.spanY > 1) freeArea(current, visibleIds, w.spanX, w.spanY) else null
        val placed = if (area != null) w.copy(enabled = true, gridX = area.first, gridY = area.second)
                     else w.copy(enabled = true, gridX = free.first, gridY = free.second, spanX = 1, spanY = 1)
        return current.toMutableList().also { it[idx] = placed }
    }

    /** True when [add] would find room: a free cell, or a multi-cell widget that can shrink. */
    fun canAdd(layout: List<WidgetConfig>, visibleIds: Set<String>): Boolean {
        val active = visible(layout, visibleIds)
        return freeArea(layout, visibleIds, 1, 1) != null || active.any { it.spanX * it.spanY > 1 }
    }

    /**
     * Fixes overlaps in a saved layout (older versions could save them). Visible widgets that overlap an earlier one
     * move to free space, keeping their size if it fits, else as one cell; if nothing is free they stay where they are.
     */
    fun repair(layout: List<WidgetConfig>, visibleIds: Set<String>): List<WidgetConfig> {
        val occupied = mutableSetOf<Pair<Int, Int>>()
        val conflicted = mutableSetOf<Int>()
        layout.forEachIndexed { i, w ->
            if (!w.enabled || w.id !in visibleIds) return@forEachIndexed
            val cells = buildOccupied(listOf(w))
            if (cells.any { it in occupied }) conflicted += i else occupied += cells
        }
        if (conflicted.isEmpty()) return layout
        return layout.mapIndexed { i, w ->
            if (i !in conflicted) return@mapIndexed w
            val fixed = firstFreeGridPos(w.spanX, w.spanY, occupied)?.let { w.copy(gridX = it.first, gridY = it.second) }
                ?: firstFreeGridPos(1, 1, occupied)?.let { w.copy(gridX = it.first, gridY = it.second, spanX = 1, spanY = 1) }
                ?: w
            occupied += buildOccupied(listOf(fixed))
            fixed
        }
    }

    /** Top-left cell of the first free [spanX] x [spanY] area, scanning row by row; null if none. */
    fun freeArea(layout: List<WidgetConfig>, visibleIds: Set<String>, spanX: Int, spanY: Int): Pair<Int, Int>? =
        firstFreeGridPos(spanX, spanY, buildOccupied(visible(layout, visibleIds)))
}

/**
 * Moves [movingId] to ([targetX], [targetY]) and pushes any displaced widgets to the
 * first available free cell, cascading until all conflicts are resolved.
 * Operates only on the supplied [layout] list — callers should pass only active/enabled widgets.
 * If the pushed widgets cannot all fit, the move is refused and [layout] is returned unchanged.
 */
fun computeWidgetMove(
    layout: List<WidgetConfig>,
    movingId: String,
    targetX: Int,
    targetY: Int
): List<WidgetConfig> = tryWidgetMove(layout, movingId, targetX, targetY) ?: layout

/** [computeWidgetMove], returning null instead of the unchanged layout when the move is refused. */
private fun tryWidgetMove(
    layout: List<WidgetConfig>,
    movingId: String,
    targetX: Int,
    targetY: Int
): List<WidgetConfig>? {
    val moving = layout.find { it.id == movingId } ?: return layout
    val placed = moving.copy(
        gridX = targetX.coerceIn(0, GRID_COLS - moving.spanX),
        gridY = targetY.coerceIn(0, GRID_ROWS - moving.spanY)
    )

    val others  = layout.filter { it.id != movingId }
    val result  = mutableListOf(placed)
    val occupied = buildOccupied(result).toMutableSet()

    // Stable widgets that don't conflict go first; displaced ones are pushed afterwards
    val (stable, displaced) = others.partition { w -> result.none { widgetsOverlap(it, w) } }

    for (w in stable) {
        result.add(w)
        for (dx in 0 until w.spanX) for (dy in 0 until w.spanY) occupied.add(w.gridX + dx to w.gridY + dy)
    }

    for (w in displaced) {
        // A pushed widget that no longer fits at its size shrinks to one cell; if not even that is free, the move is
        // refused. Leaving it in place, as before, drew two widgets on top of each other.
        val pos = firstFreeGridPos(w.spanX, w.spanY, occupied)
        val resolved = if (pos != null) w.copy(gridX = pos.first, gridY = pos.second)
                       else firstFreeGridPos(1, 1, occupied)
                           ?.let { w.copy(gridX = it.first, gridY = it.second, spanX = 1, spanY = 1) }
                           ?: return null
        result.add(resolved)
        for (dx in 0 until resolved.spanX) for (dy in 0 until resolved.spanY) occupied.add(resolved.gridX + dx to resolved.gridY + dy)
    }

    return result
}

private fun buildOccupied(widgets: List<WidgetConfig>) = buildSet<Pair<Int, Int>> {
    widgets.forEach { w -> for (dx in 0 until w.spanX) for (dy in 0 until w.spanY) add(w.gridX + dx to w.gridY + dy) }
}

private fun widgetsOverlap(a: WidgetConfig, b: WidgetConfig): Boolean =
    a.gridX < b.gridX + b.spanX && a.gridX + a.spanX > b.gridX &&
    a.gridY < b.gridY + b.spanY && a.gridY + a.spanY > b.gridY

private fun firstFreeGridPos(spanX: Int, spanY: Int, occupied: Set<Pair<Int, Int>>): Pair<Int, Int>? {
    for (row in 0 until GRID_ROWS) for (col in 0 until GRID_COLS) {
        if (col + spanX > GRID_COLS || row + spanY > GRID_ROWS) continue
        if ((0 until spanX).all { dx -> (0 until spanY).all { dy -> (col + dx to row + dy) !in occupied } })
            return col to row
    }
    return null
}
