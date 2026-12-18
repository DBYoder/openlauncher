package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGridTest {

    private val g = WidgetGrid(GridSize.DEFAULT)
    private val GRID_COLS = g.size.cols
    private val GRID_ROWS = g.size.rows

    private fun w(id: String, x: Int, y: Int, sx: Int = 1, sy: Int = 1, enabled: Boolean = true) =
        WidgetConfig(id, x, y, sx, sy, enabled)

    /** Every visible widget sits inside the grid and no two share a cell. */
    private fun assertValid(layout: List<WidgetConfig>, visibleIds: Set<String>) {
        val seen = mutableMapOf<Pair<Int, Int>, String>()
        for (c in WidgetGrid.visible(layout, visibleIds)) {
            assertTrue("${c.id} off the grid: $c", c.gridX >= 0 && c.gridY >= 0 &&
                c.gridX + c.spanX <= GRID_COLS && c.gridY + c.spanY <= GRID_ROWS)
            for (dx in 0 until c.spanX) for (dy in 0 until c.spanY) {
                val cell = c.gridX + dx to c.gridY + dy
                val other = seen.put(cell, c.id)
                assertNull("${c.id} overlaps $other at $cell", other)
            }
        }
    }

    private fun List<WidgetConfig>.of(id: String) = first { it.id == id }

    // Default layout: CLOCK (0,0) APP_SHORTCUT (1,0) TELEMETRY (2,0), NOW_PLAYING (0,1) 2x1, EQUALIZER (2,1): full.
    private val defaults = defaultWidgetLayout()
    private val defaultIds = setOf("CLOCK", "APP_SHORTCUT", "TELEMETRY", "NOW_PLAYING", "EQUALIZER")

    @Test fun defaultLayoutIsValidAndFull() {
        assertValid(defaults, defaultIds)
        assertNull(g.freeArea(defaults, defaultIds, 1, 1))
    }

    @Test fun registryIdsAreUniqueAndKnowTheDefaults() {
        assertEquals(WidgetType.entries.size, WidgetType.entries.map { it.id }.toSet().size)
        assertEquals(WidgetType.entries.size, WidgetType.entries.map { it.storageKey }.toSet().size)
        assertEquals(defaultIds, WidgetType.defaultVisibleSet.map { it.id }.toSet())
        defaults.forEach { assertNotNull(it.id, WidgetType.fromId(it.id)) }
        assertNull(WidgetType.fromId("NOT_A_WIDGET"))
    }

    @Test fun storageKeysMatchWhatEarlierVersionsSaved() {
        // Changing these would silently reset everyone's widget choices on update.
        val expected = mapOf(
            "CLOCK" to "show_clock", "WEATHER" to "show_weather", "NOW_PLAYING" to "show_now_playing",
            "TELEMETRY" to "show_telemetry", "ALTIMETER" to "show_altimeter", "SPEEDOMETER" to "show_speedometer",
            "VITALS" to "show_vitals", "TRIP_TRACKER" to "show_trip_tracker", "SOUNDBOARD" to "show_soundboard",
            "APP_SHORTCUT" to "show_app_shortcut", "EQUALIZER" to "show_equalizer",
        )
        assertEquals(expected, WidgetType.entries.associate { it.id to it.storageKey })
    }

    @Test fun appShortcutTakesTheWeatherTileOnce() {
        val old = listOf(
            WidgetConfig("CLOCK", 0, 0), WidgetConfig("WEATHER", 1, 0),
            WidgetConfig("TELEMETRY", 2, 0, spanY = 2), WidgetConfig("NOW_PLAYING", 0, 1, spanX = 2),
        )
        val oldVisible = setOf(WidgetType.CLOCK, WidgetType.WEATHER, WidgetType.TELEMETRY, WidgetType.NOW_PLAYING)
        val (layout, visible) = swapWeatherForAppShortcut(old, oldVisible, shortcutKeySaved = false)
        assertEquals(WidgetConfig("APP_SHORTCUT", 1, 0), layout.of("APP_SHORTCUT"))
        assertTrue(layout.none { it.id == "WEATHER" })
        assertEquals(setOf(WidgetType.CLOCK, WidgetType.APP_SHORTCUT, WidgetType.TELEMETRY, WidgetType.NOW_PLAYING), visible)

        // Saved since (the user may have put weather back): left alone
        assertEquals(old to oldVisible, swapWeatherForAppShortcut(old, oldVisible, shortcutKeySaved = true))
        // Weather was off: nothing to swap
        val noWeather = oldVisible - WidgetType.WEATHER
        assertEquals(old to noWeather, swapWeatherForAppShortcut(old, noWeather, shortcutKeySaved = false))
    }

    @Test fun shortcutAppPrefersTheChoiceThenZlinkThenAndroidAuto() {
        val installed = listOf("com.spotify.music" to "Spotify", "com.zjinnova.zlink" to "ZLINK", "com.car.aa" to "Car AA")
        assertEquals("com.spotify.music", chooseShortcutApp("com.spotify.music", "com.car.aa", installed))
        assertEquals("com.zjinnova.zlink", chooseShortcutApp("", "com.car.aa", installed))
        assertEquals("com.zjinnova.zlink", chooseShortcutApp("com.uninstalled", "", installed))
        // Found by its name when the package is something else
        assertEquals("cn.vendor.link", chooseShortcutApp("", "", listOf("cn.vendor.link" to "Z-Link")))
        val noZlink = installed.filter { !it.first.contains("zlink") }
        assertEquals("com.car.aa", chooseShortcutApp("", "com.car.aa", noZlink))
        assertNull(chooseShortcutApp("", "", noZlink))
    }

    @Test fun moveIntoOccupiedCellPushesTheOccupant() {
        val layout = listOf(w("A", 0, 0), w("B", 1, 0))
        val ids = setOf("A", "B")
        val moved = g.move(layout, ids, "A", 1, 0)
        assertEquals(1 to 0, moved.of("A").let { it.gridX to it.gridY })
        assertTrue(moved.of("B").let { it.gridX to it.gridY } != (1 to 0))
        assertValid(moved, ids)
    }

    @Test fun moveIsClampedToTheGridEdge() {
        val layout = listOf(w("A", 0, 0, sx = 2))
        val moved = g.move(layout, setOf("A"), "A", 5, 5)
        assertEquals(GRID_COLS - 2, moved.of("A").gridX)
        assertEquals(GRID_ROWS - 1, moved.of("A").gridY)
    }

    @Test fun moveLeavesHiddenWidgetsAlone() {
        val hidden = w("H", 0, 0)
        val layout = listOf(w("A", 2, 1), hidden)
        val moved = g.move(layout, setOf("A"), "A", 0, 0)
        assertEquals(hidden, moved.of("H"))
        assertEquals(0 to 0, moved.of("A").let { it.gridX to it.gridY })
    }

    private val before = listOf(
        WidgetConfig("CLOCK", 0, 0), WidgetConfig("APP_SHORTCUT", 1, 0),
        WidgetConfig("TELEMETRY", 2, 0, spanY = 2), WidgetConfig("NOW_PLAYING", 0, 1, spanX = 2),
    )
    private val beforeVisible = setOf(WidgetType.CLOCK, WidgetType.APP_SHORTCUT, WidgetType.TELEMETRY, WidgetType.NOW_PLAYING)

    @Test fun equalizerTakesTheCompassLowerCellOnAFullGrid() {
        val (layout, visible) = placeEqualizer(before, beforeVisible + WidgetType.EQUALIZER, eqKeySaved = false, GridSize.DEFAULT)
        assertEquals(WidgetConfig("TELEMETRY", 2, 0), layout.of("TELEMETRY"))
        assertEquals(WidgetConfig("EQUALIZER", 2, 1), layout.of("EQUALIZER"))
        assertEquals(beforeVisible + WidgetType.EQUALIZER, visible)
        assertValid(layout, visible.map { it.id }.toSet())
        // The result is the new default layout
        assertEquals(defaults.sortedBy { it.id }, layout.sortedBy { it.id })
    }

    @Test fun equalizerUsesAFreeCellFirst() {
        val roomy = before.filter { it.id != "APP_SHORTCUT" }
        val (layout, _) = placeEqualizer(roomy, beforeVisible - WidgetType.APP_SHORTCUT, eqKeySaved = false, GridSize.DEFAULT)
        assertEquals(WidgetConfig("EQUALIZER", 1, 0), layout.of("EQUALIZER"))
        assertEquals(2, layout.of("TELEMETRY").spanY)
    }

    @Test fun equalizerUsesHiddenWidgetsCellsAndLeavesSavedChoicesAlone() {
        val compassHidden = before
        val (l2, v2) = placeEqualizer(compassHidden, beforeVisible - WidgetType.TELEMETRY, eqKeySaved = false, GridSize.DEFAULT)
        assertEquals(WidgetConfig("EQUALIZER", 2, 0), l2.of("EQUALIZER")) // the hidden compass's cells are free
        assertTrue(WidgetType.EQUALIZER in v2)

        val off = beforeVisible
        assertEquals(before to off, placeEqualizer(before, off, eqKeySaved = true, GridSize.DEFAULT))
    }

    @Test fun equalizerStartsOffOnAFullGridWithNoTallCompass() {
        val full = listOf(
            WidgetConfig("CLOCK", 0, 0), WidgetConfig("APP_SHORTCUT", 1, 0), WidgetConfig("TELEMETRY", 2, 0),
            WidgetConfig("NOW_PLAYING", 0, 1, spanX = 3),
        )
        val (layout, visible) = placeEqualizer(full, beforeVisible + WidgetType.EQUALIZER, eqKeySaved = false, GridSize.DEFAULT)
        assertEquals(full, layout)
        assertFalse(WidgetType.EQUALIZER in visible)
    }

    @Test fun everyMoveOfTheDefaultLayoutStaysValid() {
        for (id in defaultIds) for (x in 0 until GRID_COLS) for (y in 0 until GRID_ROWS)
            assertValid(g.move(defaults, defaultIds, id, x, y), defaultIds)
    }

    @Test fun pushedWidgetThatNoLongerFitsShrinksInsteadOfOverlapping() {
        // Regression: dragging CLOCK onto NOW_PLAYING's row in the full default layout drew the two on top of each other
        val moved = g.move(defaults, defaultIds, "CLOCK", 0, 1)
        assertValid(moved, defaultIds)
        assertEquals(0 to 1, moved.of("CLOCK").let { it.gridX to it.gridY })
        assertEquals(1 to 1, moved.of("NOW_PLAYING").let { it.spanX to it.spanY })
    }

    @Test fun largeWidgetDroppedOnSmallOnesStaysValid() {
        val layout = listOf(w("BIG", 0, 0, sx = 2, sy = 2), w("A", 2, 0), w("B", 2, 1))
        val ids = setOf("BIG", "A", "B")
        val moved = g.move(layout, ids, "BIG", 1, 0)
        assertValid(moved, ids)
    }

    @Test fun enlargingPushesNeighboursInsteadOfOverlapping() {
        val layout = listOf(w("A", 0, 0), w("B", 1, 0), w("C", 2, 0))
        val ids = setOf("A", "B", "C")
        val resized = g.resize(layout, ids, "A", 2, 1)
        assertEquals(2, resized.of("A").spanX)
        assertValid(resized, ids)
    }

    @Test fun resizeThatLeavesNoRoomForNeighboursIsRefused() {
        // Regression: growing one widget to fill the grid drew it over everything else
        val layout = listOf(w("A", 0, 0), w("B", 1, 0, sy = 2), w("C", 2, 0), w("D", 0, 1))
        val ids = setOf("A", "B", "C", "D")
        val resized = g.resize(layout, ids, "A", 3, 2)
        assertEquals(layout, resized)
    }

    @Test fun resizeIsClampedToTheGridEdge() {
        val layout = listOf(w("A", 2, 1))
        val resized = g.resize(layout, setOf("A"), "A", 3, 2)
        assertEquals(1, resized.of("A").spanX)
        assertEquals(1, resized.of("A").spanY)
    }

    @Test fun addingNewWidgetUsesFirstFreeCell() {
        val layout = listOf(w("A", 0, 0))
        val added = g.add(layout, setOf("A"), "B")!!
        assertEquals(w("B", 1, 0), added.of("B"))
    }

    @Test fun addingToAFullGridShrinksTheLargestWidget() {
        val added = g.add(defaults, defaultIds, "SPEEDOMETER")
        assertNotNull(added)
        val ids = defaultIds + "SPEEDOMETER"
        assertValid(added!!, ids)
        // NOW_PLAYING (2x1) is the only widget bigger than one cell, so it gives up a column
        assertEquals(1, added.of("NOW_PLAYING").spanX)
        assertEquals(1 to 1, added.of("SPEEDOMETER").let { it.gridX to it.gridY })
    }

    @Test fun addingToAGridOfSingleCellsHasNoRoom() {
        val full = (0 until GRID_COLS).flatMap { x -> (0 until GRID_ROWS).map { y -> w("W$x$y", x, y) } }
        val ids = full.map { it.id }.toSet()
        assertFalse(g.canAdd(full, ids))
        assertNull(g.add(full, ids, "NEW"))
    }

    @Test fun readdedWidgetKeepsItsSizeWhenItFits() {
        // TRIP was 2x1 at (0,1), was switched off, and the bottom row is free again
        val layout = listOf(w("A", 0, 0), w("TRIP", 0, 1, sx = 2))
        val added = g.add(layout, setOf("A"), "TRIP")!!
        assertEquals(2, added.of("TRIP").spanX)
        assertValid(added, setOf("A", "TRIP"))
    }

    @Test fun readdedWidgetFallsBackToOneCellWhenItsSizeNoLongerFits() {
        // TRIP was 2x2; only single cells are free now
        val layout = listOf(w("A", 0, 0), w("B", 1, 1), w("C", 2, 0), w("TRIP", 0, 0, sx = 2, sy = 2))
        val ids = setOf("A", "B", "C")
        val added = g.add(layout, ids, "TRIP")!!
        assertEquals(1 to 1, added.of("TRIP").let { it.spanX to it.spanY })
        assertValid(added, ids + "TRIP")
    }

    @Test fun readdingADisabledEntryEnablesIt() {
        val layout = listOf(w("A", 0, 0), w("B", 2, 1, enabled = false))
        val added = g.add(layout, setOf("A", "B"), "B")!!
        assertTrue(added.of("B").enabled)
        assertValid(added, setOf("A", "B"))
    }

    @Test fun randomEditsNeverProduceOverlaps() {
        val rnd = kotlin.random.Random(42)
        val ids = WidgetType.entries.map { it.id }
        repeat(500) {
            var layout = emptyList<WidgetConfig>()
            var on = emptySet<String>()
            repeat(30) {
                val id = ids[rnd.nextInt(ids.size)]
                when (rnd.nextInt(4)) {
                    0 -> if (id !in on) g.add(layout, on, id)?.let { layout = it; on = on + id }
                    1 -> on = on - id
                    2 -> layout = g.move(layout, on, id, rnd.nextInt(GRID_COLS), rnd.nextInt(GRID_ROWS))
                    3 -> layout = g.resize(layout, on, id, 1 + rnd.nextInt(GRID_COLS), 1 + rnd.nextInt(GRID_ROWS))
                }
                assertValid(layout, on)
            }
        }
    }

    // ── Grid size ────────────────────────────────────────────────────────────

    @Test fun gridSizeRejectsOrClampsOutOfRangeValues() {
        assertEquals(GridSize(GridSize.COLS.last, GridSize.ROWS.first), GridSize.clamped(99, -1))
        assertTrue(runCatching { GridSize(1, 2) }.isFailure)
    }

    @Test fun shrinkingTheGridRefitsWithoutOverlaps() {
        val wide = WidgetGrid(GridSize(5, 2))
        val ids = setOf("A", "B", "C", "D")
        val layout = listOf(w("A", 0, 0, sx = 2), w("B", 2, 0), w("C", 4, 0, sy = 2), w("D", 3, 1))
        assertValidFor(wide, layout, ids)
        val fit = g.fit(layout, ids)
        assertEquals(emptySet<String>(), fit.overflow)
        assertValidFor(g, fit.layout, ids)
    }

    @Test fun widgetsWithNoRoomAfterShrinkingAreReportedNotOverlapped() {
        val ids = (0 until 6).map { "W$it" }.toSet()
        val layout = (0 until 6).map { i -> w("W$i", i % 3, i / 3) } // full 3x2
        val small = WidgetGrid(GridSize(2, 2))
        val fit = small.fit(layout, ids)
        assertEquals(2, fit.overflow.size)
        assertValidFor(small, fit.layout, ids - fit.overflow)
    }

    @Test fun growingTheGridKeepsTheLayout() {
        val fit = WidgetGrid(GridSize(5, 3)).fit(defaults, defaultIds)
        assertEquals(defaults, fit.layout)
        assertTrue(fit.overflow.isEmpty())
    }

    @Test fun hiddenWidgetsAreClampedButNeverOverflow() {
        val layout = listOf(w("A", 0, 0), w("H", 5, 1, sx = 3, enabled = false))
        val fit = g.fit(layout, setOf("A"))
        assertTrue(fit.overflow.isEmpty())
        val h = fit.layout.of("H")
        assertTrue(h.gridX + h.spanX <= GRID_COLS)
    }

    @Test fun randomEditsOnEveryGridSizeNeverProduceOverlaps() {
        val rnd = kotlin.random.Random(7)
        val ids = WidgetType.entries.map { it.id }
        for (cols in GridSize.COLS) for (rows in GridSize.ROWS) {
            val grid = WidgetGrid(GridSize(cols, rows))
            repeat(60) {
                var layout = emptyList<WidgetConfig>()
                var on = emptySet<String>()
                repeat(30) {
                    val id = ids[rnd.nextInt(ids.size)]
                    when (rnd.nextInt(5)) {
                        0 -> if (id !in on) grid.add(layout, on, id)?.let { layout = it; on = on + id }
                        1 -> on = on - id
                        2 -> layout = grid.move(layout, on, id, rnd.nextInt(cols), rnd.nextInt(rows))
                        3 -> layout = grid.resize(layout, on, id, 1 + rnd.nextInt(cols), 1 + rnd.nextInt(rows))
                        4 -> { // switch to another size and back, as Settings would
                            val other = WidgetGrid(GridSize(GridSize.COLS.random(rnd), GridSize.ROWS.random(rnd)))
                            val a = other.fit(layout, on); on = on - a.overflow
                            assertValidFor(other, a.layout, on)
                            val b = grid.fit(a.layout, on); on = on - b.overflow; layout = b.layout
                        }
                    }
                    assertValidFor(grid, layout, on)
                }
            }
        }
    }

    private fun assertValidFor(grid: WidgetGrid, layout: List<WidgetConfig>, visibleIds: Set<String>) {
        val seen = mutableMapOf<Pair<Int, Int>, String>()
        for (c in WidgetGrid.visible(layout, visibleIds)) {
            assertTrue("${c.id} off the ${grid.size} grid: $c", c.gridX >= 0 && c.gridY >= 0 &&
                c.gridX + c.spanX <= grid.size.cols && c.gridY + c.spanY <= grid.size.rows)
            for (dx in 0 until c.spanX) for (dy in 0 until c.spanY) {
                val cell = c.gridX + dx to c.gridY + dy
                val other = seen.put(cell, c.id)
                assertNull("${c.id} overlaps $other at $cell", other)
            }
        }
    }

    @Test fun canAddIsTrueWithAFreeCellOrAShrinkableWidget() {
        assertTrue(g.canAdd(listOf(w("A", 0, 0)), setOf("A")))
        assertTrue(g.canAdd(defaults, defaultIds)) // full, but Now Playing can shrink
    }
}
