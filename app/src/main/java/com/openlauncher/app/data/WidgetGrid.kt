package com.openlauncher.app.data

// Pure Kotlin on purpose (no Android or Compose imports): the grid rules are unit-tested on the JVM.

/** Columns x rows of the home-screen grid. Wide head units (e.g. 1920x720) suit more columns than the 3x2 default. */
data class GridSize(val cols: Int, val rows: Int) {
    init { require(cols in COLS && rows in ROWS) { "grid ${cols}x$rows out of range" } }

    val cells: Int get() = cols * rows

    companion object {
        val COLS = 2..6
        val ROWS = 1..3
        val DEFAULT = GridSize(3, 2)
        /** For values read from storage: anything out of range is pulled into it. */
        fun clamped(cols: Int, rows: Int) = GridSize(cols.coerceIn(COLS), rows.coerceIn(ROWS))
    }
}

data class WidgetConfig(
    val id: String,          // a WidgetType.id; unknown ids (from another version) are kept but never shown
    val gridX: Int,          // column 0..(cols-1)
    val gridY: Int,          // row    0..(rows-1)
    val spanX: Int = 1,
    val spanY: Int = 1,
    val enabled: Boolean = true
)

fun defaultWidgetLayout() = listOf(
    WidgetConfig("CLOCK",       gridX = 0, gridY = 0, spanX = 1, spanY = 1),
    WidgetConfig("APP_SHORTCUT", gridX = 1, gridY = 0, spanX = 1, spanY = 1),
    WidgetConfig("TELEMETRY",   gridX = 2, gridY = 0, spanX = 1, spanY = 1),
    WidgetConfig("EQUALIZER",   gridX = 2, gridY = 1, spanX = 1, spanY = 1),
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
    WEATHER("WEATHER", "WEATHER", "WEATHER", "Current conditions (needs internet)", "show_weather", false),
    APP_SHORTCUT("APP_SHORTCUT", "APP", "APP", "One tap back to an app, e.g. Zlink", "show_app_shortcut", true),
    EQUALIZER("EQUALIZER", "EQ", "EQ", "Opens the head unit's equalizer", "show_equalizer", true),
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

/**
 * One-time swap for settings saved before [WidgetType.APP_SHORTCUT] existed ([shortcutKeySaved] false): the app
 * shortcut takes the weather tile's place and weather is switched off. Otherwise returns the input unchanged.
 */
fun swapWeatherForAppShortcut(
    layout: List<WidgetConfig>,
    visible: Set<WidgetType>,
    shortcutKeySaved: Boolean
): Pair<List<WidgetConfig>, Set<WidgetType>> {
    if (shortcutKeySaved || layout.any { it.id == WidgetType.APP_SHORTCUT.id }) return layout to visible
    val weather = layout.indexOfFirst { it.id == WidgetType.WEATHER.id && it.enabled }
    if (weather < 0 || WidgetType.WEATHER !in visible) return layout to visible
    val swapped = layout.toMutableList().also { it[weather] = it[weather].copy(id = WidgetType.APP_SHORTCUT.id) }
    return swapped to (visible - WidgetType.WEATHER + WidgetType.APP_SHORTCUT)
}

/**
 * One-time placement for settings saved before [WidgetType.EQUALIZER] existed ([eqKeySaved] false), whose layout
 * has no room kept for it: the EQ tile goes in the first free cell; on a full grid, a compass two cells tall gives up
 * its lower cell for it. If neither works it starts switched off (it can be added from the widget library).
 * Otherwise returns the input unchanged.
 */
fun placeEqualizer(
    layout: List<WidgetConfig>,
    visible: Set<WidgetType>,
    eqKeySaved: Boolean,
    size: GridSize
): Pair<List<WidgetConfig>, Set<WidgetType>> {
    val eq = WidgetType.EQUALIZER
    if (eqKeySaved || layout.any { it.id == eq.id }) return layout to visible
    val visibleIds = visible.mapTo(mutableSetOf()) { it.id } - eq.id
    WidgetGrid(size).freeArea(layout, visibleIds, 1, 1)?.let { (x, y) ->
        return (layout + WidgetConfig(eq.id, x, y)) to (visible + eq)
    }
    val compass = layout.indexOfFirst { it.id == WidgetType.TELEMETRY.id && it.enabled && it.id in visibleIds && it.spanY >= 2 }
    if (compass < 0) return layout to (visible - eq)
    val c = layout[compass]
    val shrunk = layout.toMutableList().also { it[compass] = c.copy(spanY = c.spanY - 1) }
    return (shrunk + WidgetConfig(eq.id, c.gridX, c.gridY + c.spanY - 1)) to (visible + eq)
}

/**
 * The app the shortcut tile opens: the one chosen, else Zlink if installed (the phone-mirroring app many head units
 * use for Android Auto and CarPlay), else the app assigned to Android Auto. [installed] is (package, label).
 */
fun chooseShortcutApp(chosen: String, androidAuto: String, installed: List<Pair<String, String>>): String? {
    val packages = installed.map { it.first }.toSet()
    if (chosen.isNotEmpty() && chosen in packages) return chosen
    installed.firstOrNull { (pkg, label) ->
        pkg.contains("zlink", ignoreCase = true) || label.replace("-", "").replace(" ", "").contains("zlink", ignoreCase = true)
    }?.let { return it.first }
    if (androidAuto.isNotEmpty() && androidAuto in packages) return androidAuto
    return null
}

/** What [WidgetGrid.fit] made of a layout: the fitted layout, and the visible widgets there was no room for. */
data class FitResult(val layout: List<WidgetConfig>, val overflow: Set<String>)

/**
 * Layout rules for a home-screen grid of [size]. Every function takes the ids that are switched on and returns a new
 * layout; widgets that are hidden are carried along unchanged.
 */
class WidgetGrid(val size: GridSize) {

    companion object {
        /** The widgets that are drawn: enabled in the layout and switched on. */
        fun visible(layout: List<WidgetConfig>, visibleIds: Set<String>): List<WidgetConfig> =
            layout.filter { it.enabled && it.id in visibleIds }
    }

    /** Moves [id] to ([x], [y]); widgets in the way are pushed to free cells. Hidden widgets are kept as they are. */
    fun move(layout: List<WidgetConfig>, visibleIds: Set<String>, id: String, x: Int, y: Int): List<WidgetConfig> {
        val (active, inactive) = layout.partition { it.enabled && it.id in visibleIds }
        return moveActive(active, id, x, y) + inactive
    }

    /**
     * Moves [movingId] to ([targetX], [targetY]) within [active] (visible widgets only) and pushes displaced widgets to
     * the first free cells. If the pushed widgets cannot all fit, the move is refused and [active] is returned.
     */
    fun moveActive(active: List<WidgetConfig>, movingId: String, targetX: Int, targetY: Int): List<WidgetConfig> =
        tryMove(active, movingId, targetX, targetY) ?: active

    /** Resizes [id] (clamped to the grid edge); enlarging pushes neighbours aside instead of overlapping them. */
    fun resize(layout: List<WidgetConfig>, visibleIds: Set<String>, id: String, spanX: Int, spanY: Int): List<WidgetConfig> {
        val resized = layout.map { w ->
            if (w.id == id) w.copy(
                spanX = spanX.coerceIn(1, maxOf(1, size.cols - w.gridX)),
                spanY = spanY.coerceIn(1, maxOf(1, size.rows - w.gridY))
            ) else w
        }
        val (active, inactive) = resized.partition { it.enabled && it.id in visibleIds }
        val target = active.find { it.id == id } ?: return resized
        // No room for the neighbours it would push out: keep the old size rather than overlap
        return tryMove(active, id, target.gridX, target.gridY)?.plus(inactive) ?: layout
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
        val w = clampToGrid(current[idx])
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
     * Makes any layout valid for this grid: used when settings are loaded (older versions could save overlaps) and
     * when the grid size changes. Every entry is clamped to the grid; visible widgets that overlap an earlier one move
     * to free space, keeping their size if it fits, else as one cell. Visible widgets with no room at all are left as
     * they are and listed in [FitResult.overflow], for the caller to switch off.
     */
    fun fit(layout: List<WidgetConfig>, visibleIds: Set<String>): FitResult {
        val clamped = layout.map { clampToGrid(it) }
        val occupied = mutableSetOf<Pair<Int, Int>>()
        val conflicted = mutableSetOf<Int>()
        clamped.forEachIndexed { i, w ->
            if (!w.enabled || w.id !in visibleIds) return@forEachIndexed
            val cells = cellsOf(w)
            if (cells.any { it in occupied }) conflicted += i else occupied += cells
        }
        if (conflicted.isEmpty()) return FitResult(if (clamped == layout) layout else clamped, emptySet())
        val overflow = mutableSetOf<String>()
        val fitted = clamped.mapIndexed { i, w ->
            if (i !in conflicted) return@mapIndexed w
            val fixed = firstFree(w.spanX, w.spanY, occupied)?.let { w.copy(gridX = it.first, gridY = it.second) }
                ?: firstFree(1, 1, occupied)?.let { w.copy(gridX = it.first, gridY = it.second, spanX = 1, spanY = 1) }
            if (fixed == null) { overflow += w.id; return@mapIndexed w }
            occupied += cellsOf(fixed)
            fixed
        }
        return FitResult(fitted, overflow)
    }

    /** Top-left cell of the first free [spanX] x [spanY] area, scanning row by row; null if none. */
    fun freeArea(layout: List<WidgetConfig>, visibleIds: Set<String>, spanX: Int, spanY: Int): Pair<Int, Int>? =
        firstFree(spanX, spanY, visible(layout, visibleIds).flatMapTo(mutableSetOf()) { cellsOf(it) })

    private fun clampToGrid(w: WidgetConfig): WidgetConfig {
        val x = w.gridX.coerceIn(0, size.cols - 1)
        val y = w.gridY.coerceIn(0, size.rows - 1)
        val sx = w.spanX.coerceIn(1, size.cols - x)
        val sy = w.spanY.coerceIn(1, size.rows - y)
        return if (x == w.gridX && y == w.gridY && sx == w.spanX && sy == w.spanY) w
               else w.copy(gridX = x, gridY = y, spanX = sx, spanY = sy)
    }

    /** [moveActive], returning null when the move is refused. */
    private fun tryMove(layout: List<WidgetConfig>, movingId: String, targetX: Int, targetY: Int): List<WidgetConfig>? {
        val moving = layout.find { it.id == movingId } ?: return layout
        val placed = moving.copy(
            gridX = targetX.coerceIn(0, maxOf(0, size.cols - moving.spanX)),
            gridY = targetY.coerceIn(0, maxOf(0, size.rows - moving.spanY))
        )

        val others = layout.filter { it.id != movingId }
        val result = mutableListOf(placed)
        val occupied = cellsOf(placed).toMutableSet()

        // Stable widgets that don't conflict go first; displaced ones are pushed afterwards
        val (stable, displaced) = others.partition { w -> !overlaps(placed, w) }
        for (w in stable) { result.add(w); occupied += cellsOf(w) }

        for (w in displaced) {
            // A pushed widget that no longer fits at its size shrinks to one cell; if not even that is free, the move
            // is refused. Leaving it in place, as before, drew two widgets on top of each other.
            val pos = firstFree(w.spanX, w.spanY, occupied)
            val resolved = if (pos != null) w.copy(gridX = pos.first, gridY = pos.second)
                           else firstFree(1, 1, occupied)
                               ?.let { w.copy(gridX = it.first, gridY = it.second, spanX = 1, spanY = 1) }
                               ?: return null
            result.add(resolved)
            occupied += cellsOf(resolved)
        }
        return result
    }

    private fun firstFree(spanX: Int, spanY: Int, occupied: Set<Pair<Int, Int>>): Pair<Int, Int>? {
        for (row in 0 until size.rows) for (col in 0 until size.cols) {
            if (col + spanX > size.cols || row + spanY > size.rows) continue
            if ((0 until spanX).all { dx -> (0 until spanY).all { dy -> (col + dx to row + dy) !in occupied } })
                return col to row
        }
        return null
    }
}

private fun cellsOf(w: WidgetConfig): List<Pair<Int, Int>> =
    (0 until w.spanX).flatMap { dx -> (0 until w.spanY).map { dy -> w.gridX + dx to w.gridY + dy } }

private fun overlaps(a: WidgetConfig, b: WidgetConfig): Boolean =
    a.gridX < b.gridX + b.spanX && a.gridX + a.spanX > b.gridX &&
    a.gridY < b.gridY + b.spanY && a.gridY + a.spanY > b.gridY
