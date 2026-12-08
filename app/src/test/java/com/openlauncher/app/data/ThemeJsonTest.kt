package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeJsonTest {
    private val themed = AppSettings(
        accentColor = 0xFFFFB000.toInt(),
        fontColor = 0xFFFFE0A0.toInt(),
        backgroundColor = 0xFF101820.toInt(),
        useCustomBackgroundColor = true,
        useGradient = true,
        gradientEndColor = 0xFF000000.toInt(),
        gradientDirection = GradientDirection.RADIAL,
        appFont = AppFont.SOURCE_CODE_PRO,
        fontBold = true,
        nightColors = mapOf(ColorRole.DIVIDER to 0x33FFB000, ColorRole.DANGER to 0xFFFF0000.toInt()),
        dayColors = mapOf(ColorRole.CONTENT to 0xFF000000.toInt()),
    )

    private fun loaded(r: ThemeJson.Result) = (r as ThemeJson.Result.Loaded)

    @Test fun roundTripsTheLook() {
        val json = ThemeJson.export(themed, "Amber")
        val result = loaded(ThemeJson.import(json, AppSettings()))
        assertEquals("Amber", result.name)
        val s = result.settings
        assertEquals(themed.accentColor, s.accentColor)
        assertEquals(themed.fontColor, s.fontColor)
        assertEquals(themed.backgroundColor, s.backgroundColor)
        assertEquals(true, s.useCustomBackgroundColor)
        assertEquals(true, s.useGradient)
        assertEquals(themed.gradientEndColor, s.gradientEndColor)
        assertEquals(GradientDirection.RADIAL, s.gradientDirection)
        assertEquals(AppFont.SOURCE_CODE_PRO, s.appFont)
        assertEquals(true, s.fontBold)
        assertEquals(themed.nightColors, s.nightColors)
        assertEquals(themed.dayColors, s.dayColors)
    }

    @Test fun leavesEverythingElseAlone() {
        val current = AppSettings(vehicleName = "VAN", gridSize = GridSize(4, 2), textScale = 1.5f)
        val s = loaded(ThemeJson.import(ThemeJson.export(themed), current)).settings
        assertEquals("VAN", s.vehicleName)
        assertEquals(GridSize(4, 2), s.gridSize)
        assertEquals(1.5f, s.textScale)
        assertEquals(current.widgetLayout, s.widgetLayout)
        assertEquals(current.shortcuts, s.shortcuts)
    }

    @Test fun partialThemeChangesOnlyWhatItNames() {
        val json = """{"format":"openlauncher-theme","version":1,"accent":"#00C8FF"}"""
        val s = loaded(ThemeJson.import(json, themed)).settings
        assertEquals(0xFF00C8FF.toInt(), s.accentColor)
        assertEquals(themed.copy(accentColor = 0xFF00C8FF.toInt()), s)
    }

    @Test fun ignoresBadValues() {
        val json = """{"format":"openlauncher-theme","version":1,"accent":"orange","text":42,
            "background":{"gradient":"yes","gradientDirection":"SIDEWAYS"},"font":{"family":"COMIC_SANS"},
            "nightRoles":{"divider":"#40FFFFFF","glow":"#FFFFFFFF","label":7}}"""
        val s = loaded(ThemeJson.import(json, AppSettings())).settings
        val d = AppSettings()
        assertEquals(d.accentColor, s.accentColor)
        assertEquals(d.fontColor, s.fontColor)
        assertEquals(d.useGradient, s.useGradient)
        assertEquals(d.gradientDirection, s.gradientDirection)
        assertEquals(d.appFont, s.appFont)
        assertEquals(mapOf(ColorRole.DIVIDER to 0x40FFFFFF), s.nightColors)
    }

    @Test fun rejectsFilesThatAreNotThemes() {
        listOf("", "not json", "[]", """{"accent":"#FFFFFF"}""", """{"format":"other","version":1}""",
            """{"format":"openlauncher-theme"}""").forEach {
            assertTrue(it, ThemeJson.import(it, AppSettings()) is ThemeJson.Result.Rejected)
        }
    }

    @Test fun rejectsNewerVersions() {
        val r = ThemeJson.import("""{"format":"openlauncher-theme","version":2}""", AppSettings())
        assertTrue((r as ThemeJson.Result.Rejected).reason.contains("newer"))
    }
}
