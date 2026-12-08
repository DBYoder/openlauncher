package com.openlauncher.app.util

import com.openlauncher.app.model.HardwareRadioState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTextTest {
    @Test fun readsBandFrequencyAndStation() {
        assertEquals(HardwareRadioState("FM1", "90.10", null), RadioText.parse("FM1 90.10", ""))
        assertEquals(HardwareRadioState("FM", "99.9", "WXYZ"), RadioText.parse("FM 99.9 WXYZ", "Unknown"))
        assertEquals(HardwareRadioState("FM", "101.5", "Classic Hits"), RadioText.parse("101.5 MHz", "Classic Hits"))
    }

    @Test fun treatsMediumWaveNumbersAsAm() {
        assertEquals("AM", RadioText.parse("1040 kHz", "").band)
        assertEquals("1040", RadioText.parse("1040 kHz", "").freq)
        assertEquals("FM", RadioText.parse("88.5", "").band)
    }

    @Test fun acceptsCommaDecimals() {
        assertEquals("99.9", RadioText.parse("99,9", "Radio Eins").freq)
    }

    @Test fun noFrequencyKeepsTheText() {
        val s = RadioText.parse("Morning Show", "")
        assertEquals("—", s.freq)
        assertEquals("Morning Show", s.stationName)
    }

    @Test fun mcuTitle() {
        assertEquals(HardwareRadioState("FM1", "90.10", canTune = true), RadioText.parseMcuTitle(" FM1   90.10 "))
        assertNull(RadioText.parseMcuTitle(""))
        assertNull(RadioText.parseMcuTitle("FM1"))
    }

    @Test fun radioPackages() {
        assertTrue(RadioText.looksLikeRadioPackage("com.szchoiceway.radio"))
        assertTrue(RadioText.looksLikeRadioPackage("com.vendor.fm"))
        assertTrue(RadioText.looksLikeRadioPackage("com.android.FMRadio"))
        assertFalse(RadioText.looksLikeRadioPackage("com.spotify.music"))
    }

    @Test fun tuneFrameMatchesTheMcuFormat() {
        val frame = RadioText.mcuTuneFrame("FM1", 90.1f)
        val expectedBody = byteArrayOf(0x5a, 0xa5.toByte(), 0x0d, 0x91.toByte(), 0x01, '0'.code.toByte(), '1'.code.toByte(),
            0, 0, 0, 0, 0, '9'.code.toByte(), '0'.code.toByte(), '.'.code.toByte(), '1'.code.toByte())
        val checksum = (expectedBody.sumOf { it.toInt() and 0xFF } and 0xFF).toByte()
        assertArrayEquals(byteArrayOf(0x0d, 0x08) + expectedBody + byteArrayOf(checksum), frame)
        // AM: band 4, whole kHz; FM2: bank "02"
        assertEquals(0x04.toByte(), RadioText.mcuTuneFrame("AM", 1040f)[6])
        assertEquals('2'.code.toByte(), RadioText.mcuTuneFrame("FM2", 99.9f)[8])
    }
}
