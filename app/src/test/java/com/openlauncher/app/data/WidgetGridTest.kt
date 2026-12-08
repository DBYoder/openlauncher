package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGridTest {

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

    // Default layout: CLOCK (0,0) WEATHER (1,0) TELEMETRY (2,0) 1x2, NOW_PLAYING (0,1) 2x1: the grid is full.
    private val defaults = defaultWidgetLayout()
    private val defaultIds = setOf("CLOCK", "WEATHER", "TELEMETRY", "NOW_PLAYING")

    @Test fun defaultLayoutIsValidAndFull() {
        assertValid(defaults, defaultIds)
        assertNull(WidgetGrid.freeArea(defaults, defaultIds, 1, 1))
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
        )
        assertEquals(expected, WidgetType.entries.associate { it.id to it.storageKey })
    }

    @Test fun moveIntoOccupiedCellPushesTheOccupant() {
        val layout = listOf(w("A", 0, 0), w("B", 1, 0))
        val ids = setOf("A", "B")
        val moved = WidgetGrid.move(layout, ids, "A", 1, 0)
        assertEquals(1 to 0, moved.of("A").let { it.gridX to it.gridY })
        assertTrue(moved.of("B").let { it.gridX to it.gridY } != (1 to 0))
        assertValid(moved, ids)
    }

    @Test fun moveIsClampedToTheGridEdge() {
        val layout = listOf(w("A", 0, 0, sx = 2))
        val moved = WidgetGrid.move(layout, setOf("A"), "A", 5, 5)
        assertEquals(GRID_COLS - 2, moved.of("A").gridX)
        assertEquals(GRID_ROWS - 1, moved.of("A").gridY)
    }

    @Test fun moveLeavesHiddenWidgetsAlone() {
        val hidden = w("H", 0, 0)
        val layout = listOf(w("A", 2, 1), hidden)
        val moved = WidgetGrid.move(layout, setOf("A"), "A", 0, 0)
        assertEquals(hidden, moved.of("H"))
        assertEquals(0 to 0, moved.of("A").let { it.gridX to it.gridY })
    }

    @Test fun everyMoveOfTheDefaultLayoutStaysValid() {
        for (id in defaultIds) for (x in 0 until GRID_COLS) for (y in 0 until GRID_ROWS)
            assertValid(WidgetGrid.move(defaults, defaultIds, id, x, y), defaultIds)
    }

    @Test fun pushedWidgetThatNoLongerFitsShrinksInsteadOfOverlapping() {
        // Regression: dragging CLOCK onto NOW_PLAYING's row in the full default layout drew the two on top of each other
        val moved = WidgetGrid.move(defaults, defaultIds, "CLOCK", 0, 1)
        assertValid(moved, defaultIds)
        assertEquals(0 to 1, moved.of("CLOCK").let { it.gridX to it.gridY })
        assertEquals(1 to 1, moved.of("NOW_PLAYING").let { it.spanX to it.spanY })
    }

    @Test fun largeWidgetDroppedOnSmallOnesStaysValid() {
        val layout = listOf(w("BIG", 0, 0, sx = 2, sy = 2), w("A", 2, 0), w("B", 2, 1))
        val ids = setOf("BIG", "A", "B")
        val moved = WidgetGrid.move(layout, ids, "BIG", 1, 0)
        assertValid(moved, ids)
    }

    @Test fun enlargingPushesNeighboursInsteadOfOverlapping() {
        val layout = listOf(w("A", 0, 0), w("B", 1, 0), w("C", 2, 0))
        val ids = setOf("A", "B", "C")
        val resized = WidgetGrid.resize(layout, ids, "A", 2, 1)
        assertEquals(2, resized.of("A").spanX)
        assertValid(resized, ids)
    }

    @Test fun resizeThatLeavesNoRoomForNeighboursIsRefused() {
        // Regression: growing one widget to fill the grid drew it over everything else
        val layout = listOf(w("A", 0, 0), w("B", 1, 0, sy = 2), w("C", 2, 0), w("D", 0, 1))
        val ids = setOf("A", "B", "C", "D")
        val resized = WidgetGrid.resize(layout, ids, "A", 3, 2)
        assertEquals(layout, resized)
    }

    @Test fun resizeIsClampedToTheGridEdge() {
        val layout = listOf(w("A", 2, 1))
        val resized = WidgetGrid.resize(layout, setOf("A"), "A", 3, 2)
        assertEquals(1, resized.of("A").spanX)
        assertEquals(1, resized.of("A").spanY)
    }

    @Test fun addingNewWidgetUsesFirstFreeCell() {
        val layout = listOf(w("A", 0, 0))
        val added = WidgetGrid.add(layout, setOf("A"), "B")!!
        assertEquals(w("B", 1, 0), added.of("B"))
    }

    @Test fun addingToAFullGridShrinksTheLargestWidget() {
        val added = WidgetGrid.add(defaults, defaultIds, "SPEEDOMETER")
        assertNotNull(added)
        val ids = defaultIds + "SPEEDOMETER"
        assertValid(added!!, ids)
        // TELEMETRY and NOW_PLAYING are both 2 cells; the first of them (TELEMETRY, 1x2) gives up a row
        assertEquals(1, added.of("TELEMETRY").spanY)
        assertEquals(2 to 1, added.of("SPEEDOMETER").let { it.gridX to it.gridY })
    }

    @Test fun addingToAGridOfSingleCellsHasNoRoom() {
        val full = (0 until GRID_COLS).flatMap { x -> (0 until GRID_ROWS).map { y -> w("W$x$y", x, y) } }
        val ids = full.map { it.id }.toSet()
        assertFalse(WidgetGrid.canAdd(full, ids))
        assertNull(WidgetGrid.add(full, ids, "NEW"))
    }

    @Test fun readdedWidgetKeepsItsSizeWhenItFits() {
        // TRIP was 2x1 at (0,1), was switched off, and the bottom row is free again
        val layout = listOf(w("A", 0, 0), w("TRIP", 0, 1, sx = 2))
        val added = WidgetGrid.add(layout, setOf("A"), "TRIP")!!
        assertEquals(2, added.of("TRIP").spanX)
        assertValid(added, setOf("A", "TRIP"))
    }

    @Test fun readdedWidgetFallsBackToOneCellWhenItsSizeNoLongerFits() {
        // TRIP was 2x2; only single cells are free now
        val layout = listOf(w("A", 0, 0), w("B", 1, 1), w("C", 2, 0), w("TRIP", 0, 0, sx = 2, sy = 2))
        val ids = setOf("A", "B", "C")
        val added = WidgetGrid.add(layout, ids, "TRIP")!!
        assertEquals(1 to 1, added.of("TRIP").let { it.spanX to it.spanY })
        assertValid(added, ids + "TRIP")
    }

    @Test fun readdingADisabledEntryEnablesIt() {
        val layout = listOf(w("A", 0, 0), w("B", 2, 1, enabled = false))
        val added = WidgetGrid.add(layout, setOf("A", "B"), "B")!!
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
                    0 -> if (id !in on) WidgetGrid.add(layout, on, id)?.let { layout = it; on = on + id }
                    1 -> on = on - id
                    2 -> layout = WidgetGrid.move(layout, on, id, rnd.nextInt(GRID_COLS), rnd.nextInt(GRID_ROWS))
                    3 -> layout = WidgetGrid.resize(layout, on, id, 1 + rnd.nextInt(GRID_COLS), 1 + rnd.nextInt(GRID_ROWS))
                }
                assertValid(layout, on)
            }
        }
    }

    @Test fun canAddIsTrueWithAFreeCellOrAShrinkableWidget() {
        assertTrue(WidgetGrid.canAdd(listOf(w("A", 0, 0)), setOf("A")))
        assertTrue(WidgetGrid.canAdd(defaults, defaultIds)) // full, but two widgets can shrink
    }
}
