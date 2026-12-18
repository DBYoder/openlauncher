package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorOverridesTest {
    @Test fun roundTrips() {
        val map = mapOf(ColorRole.DIVIDER to 0x1AFFFFFF, ColorRole.CONTENT to 0xFFFFB000.toInt(), ColorRole.DANGER to 0xFF00FF00.toInt())
        val text = ColorOverrides.encode(map)
        assertEquals("content=FFFFB000,divider=1AFFFFFF,danger=FF00FF00", text)
        assertEquals(map, ColorOverrides.decode(text))
    }

    @Test fun emptyAndBlankDecodeToNothing() {
        assertEquals(emptyMap<ColorRole, Int>(), ColorOverrides.decode(null))
        assertEquals(emptyMap<ColorRole, Int>(), ColorOverrides.decode(""))
        assertEquals("", ColorOverrides.encode(emptyMap()))
    }

    @Test fun skipsUnknownRolesAndBadColours() {
        val decoded = ColorOverrides.decode("content=FF112233,glow=FF000000,label=zz,border,track=123,surface=#0C0C0C")
        assertEquals(mapOf(ColorRole.CONTENT to 0xFF112233.toInt(), ColorRole.SURFACE to 0xFF0C0C0C.toInt()), decoded)
    }

    @Test fun parsesSixAndEightDigitHex() {
        assertEquals(0xFFABCDEF.toInt(), ColorOverrides.parseHex("abcdef"))
        assertEquals(0x80ABCDEF.toInt(), ColorOverrides.parseHex("#80ABCDEF"))
        assertNull(ColorOverrides.parseHex("ABCDE"))
        assertNull(ColorOverrides.parseHex("GGGGGG"))
    }

    @Test fun everyRoleKeyIsUnique() {
        assertEquals(ColorRole.entries.size, ColorRole.entries.map { it.key }.toSet().size)
        ColorRole.entries.forEach { assertEquals(it, ColorRole.fromKey(it.key)) }
    }

    @Test fun overridesArePerMode() {
        val s = AppSettings().withColorOverride(day = false, role = ColorRole.LABEL, argb = 0xFF445566.toInt())
        assertEquals(mapOf(ColorRole.LABEL to 0xFF445566.toInt()), s.colorOverrides(day = false))
        assertEquals(emptyMap<ColorRole, Int>(), s.colorOverrides(day = true))
        val cleared = s.withColorOverride(day = false, role = ColorRole.LABEL, argb = null)
        assertEquals(emptyMap<ColorRole, Int>(), cleared.colorOverrides(day = false))
    }
}
