package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsJsonTest {

    @Test fun roundTripsEachList() {
        val shortcuts = listOf(ShortcutConfig("pkg", "Maps", false, DefaultShortcutIcon.MAP, DefaultShortcutIcon.CAR))
        assertEquals(shortcuts, SettingsJson.shortcuts(SettingsJson.toJson(shortcuts)))
        val layout = defaultWidgetLayout()
        assertEquals(layout, SettingsJson.widgetLayout(SettingsJson.toJson(layout)))
        val pads = defaultSoundboardPads()
        assertEquals(pads, SettingsJson.soundPads(SettingsJson.toJson(pads)))
    }

    @Test fun missingFieldsKeepKotlinDefaults() {
        // Written by a version that had fewer fields
        val w = SettingsJson.widgetLayout("""[{"id":"CLOCK","gridX":1,"gridY":0}]""")!!.single()
        assertEquals(WidgetConfig("CLOCK", 1, 0, spanX = 1, spanY = 1, enabled = true), w)

        val s = SettingsJson.shortcuts("""[{"label":"Radio"}]""")!!.single()
        assertEquals(ShortcutConfig(label = "Radio"), s)

        val p = SettingsJson.soundPads("""[{"label":"boom"}]""")!!.single()
        assertEquals(SoundPadConfig("boom", audioUri = "", synthType = "BEEP"), p)
    }

    @Test fun explicitNullsAndUnknownEnumsBecomeSafeValues() {
        val s = SettingsJson.shortcuts("""[{"packageName":null,"label":null,"defaultIcon":"HOVERCRAFT"}]""")!!.single()
        assertEquals("", s.packageName)
        assertEquals("", s.label)
        assertEquals(DefaultShortcutIcon.NONE, s.defaultIcon)

        val p = SettingsJson.soundPads("""[{"label":null,"audioUri":null,"synthType":null}]""")!!.single()
        assertEquals(SoundPadConfig("+", audioUri = "", synthType = ""), p)
    }

    @Test fun widgetEntriesWithoutIdAreDroppedAndDuplicatesKeepTheFirst() {
        val layout = SettingsJson.widgetLayout(
            """[{"id":null,"gridX":0,"gridY":0},{"gridX":1,"gridY":0},{"id":"CLOCK","gridX":2,"gridY":0},{"id":"CLOCK","gridX":0,"gridY":1}]"""
        )!!
        assertEquals(listOf(WidgetConfig("CLOCK", 2, 0)), layout)
    }

    @Test fun negativePositionsAndEmptySizesAreFixed() {
        val w = SettingsJson.widgetLayout("""[{"id":"CLOCK","gridX":9,"gridY":-3,"spanX":5,"spanY":0}]""")!!.single()
        assertEquals(WidgetConfig("CLOCK", 9, 0, spanX = 5, spanY = 1), w) // the grid itself clamps later (fit)
    }

    @Test fun nullEntriesInTheListAreSkipped() {
        assertEquals(1, SettingsJson.shortcuts("""[null,{"label":"A"}]""")!!.size)
    }

    @Test fun unparseableJsonReturnsNull() {
        assertNull(SettingsJson.shortcuts("{not json"))
        assertNull(SettingsJson.widgetLayout("""{"id":"CLOCK"}""")) // an object, not a list
    }

    @Test fun fitMovesOverlappingWidgetsToFreeSpace() {
        // As an older version could save it: NOW_PLAYING drawn on top of CLOCK
        val broken = listOf(
            WidgetConfig("CLOCK", 0, 1),
            WidgetConfig("WEATHER", 1, 0),
            WidgetConfig("TELEMETRY", 2, 0, spanY = 2),
            WidgetConfig("NOW_PLAYING", 0, 1, spanX = 2),
        )
        val ids = broken.map { it.id }.toSet()
        val fixed = WidgetGrid(GridSize.DEFAULT).fit(broken, ids).layout
        val cells = WidgetGrid.visible(fixed, ids).flatMap { w ->
            (0 until w.spanX).flatMap { dx -> (0 until w.spanY).map { dy -> w.gridX + dx to w.gridY + dy } }
        }
        assertEquals(cells.size, cells.toSet().size)
        assertEquals(broken.take(3), fixed.take(3)) // widgets that did not overlap stay put
    }

    @Test fun changingGridSizeSwitchesOffWidgetsWithNoRoom() {
        val full = AppSettings().let { s -> // default 3x2 layout, full
            s.withGridSize(GridSize(2, 1))
        }
        assertEquals(GridSize(2, 1), full.gridSize)
        assertTrue(full.visibleWidgets.size <= 2)
        val shown = WidgetGrid.visible(full.widgetLayout, full.activeWidgetIds())
        assertTrue(shown.all { it.gridX + it.spanX <= 2 && it.gridY + it.spanY <= 1 })
        // Growing back does not bring them back on its own: they return from the widget library
        assertEquals(full.visibleWidgets, full.withGridSize(GridSize.DEFAULT).visibleWidgets)
    }

    @Test fun fitLeavesAValidLayoutAlone() {
        val layout = defaultWidgetLayout()
        val ids = layout.map { it.id }.toSet()
        assertTrue(WidgetGrid(GridSize.DEFAULT).fit(layout, ids).layout === layout)
    }
}
