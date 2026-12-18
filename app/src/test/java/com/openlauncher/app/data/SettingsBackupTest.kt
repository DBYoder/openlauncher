package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {
    private val sample: Map<String, Any> = mapOf(
        "vehicle_name" to "VAN \"Blue\" & co",
        "accent_color" to 0xFFFFB000.toInt(),
        "text_scale" to 1.2f,
        "show_clock" to true,
        "grid_cols" to 5,
        "big" to (1L shl 40),
        "ratio" to 0.25,
        "tags" to setOf("b", "a"),
        "widget_layout_json" to """[{"id":"CLOCK","gridX":0,"gridY":0}]""",
        "color_roles_night" to "divider=1AFFFFFF",
    )

    private fun loaded(r: SettingsBackup.Result) = (r as SettingsBackup.Result.Loaded).values

    @Test fun roundTripsEveryType() {
        val json = SettingsBackup.encode(sample, 1_000L, "0.0.5-trip.1")
        assertEquals(sample, loaded(SettingsBackup.decode(json)))
    }

    @Test fun leavesTheWallpaperOut() {
        val json = SettingsBackup.encode(sample + ("wallpaper_uri" to "content://x/1"), 0L, "v")
        assertTrue(!json.contains("content://x/1"))
        assertEquals(sample, loaded(SettingsBackup.decode(json)))
    }

    @Test fun readsTheRealSettingsKeys() {
        // A backup made from the repository's own keys must carry the settings that matter after a reset
        val json = SettingsBackup.encode(mapOf("grid_cols" to 4, "grid_rows" to 2, "font_color" to -1), 0L, "v")
        assertEquals(mapOf("grid_cols" to 4, "grid_rows" to 2, "font_color" to -1), loaded(SettingsBackup.decode(json)))
    }

    @Test fun skipsEntriesOfTheWrongKind() {
        val json = """{"format":"openlauncher-backup","version":1,"settings":{
            "a":{"type":"int","value":"five"},"b":{"type":"boolean","value":1},"c":{"type":"blob","value":"x"},
            "d":{"type":"string","value":"ok"},"e":"nope","f":{"type":"int","value":3.5},"g":{"type":"int","value":7}}}"""
        assertEquals(mapOf("d" to "ok", "g" to 7), loaded(SettingsBackup.decode(json)))
    }

    @Test fun rejectsOtherFiles() {
        val theme = ThemeJson.export(AppSettings())
        assertTrue((SettingsBackup.decode(theme) as SettingsBackup.Result.Rejected).reason.contains("theme"))
        listOf("", "{}", "[1]", """{"format":"openlauncher-backup"}""",
            """{"format":"openlauncher-backup","version":9,"settings":{}}""",
            """{"format":"openlauncher-backup","version":1,"settings":{}}""").forEach {
            assertTrue(it, SettingsBackup.decode(it) is SettingsBackup.Result.Rejected)
        }
    }
}
