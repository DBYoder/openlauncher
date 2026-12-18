package com.openlauncher.app.util

import com.openlauncher.app.model.HardwareRadioState

/** Reads band, frequency and station from a radio app's MediaSession text. Pure, so it can be tested. */
object RadioText {
    fun looksLikeRadioPackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return "radio" in p || "fmradio" in p || "tuner" in p || p.endsWith(".fm") || ".fm." in p
    }

    // Matches "FM1 90.10", "99.9 MHz", "FM 99.9 WXYZ", "1040 kHz", "99,9" …
    private val freqPattern =
        Regex("""(?:\b(FM\s?\d?|AM)\b)?\s*(\d{2,4}(?:[.,]\d{1,2})?)\s*(MHz|kHz)?""", RegexOption.IGNORE_CASE)

    fun parse(title: String, artist: String): HardwareRadioState {
        val text = listOf(title, artist)
            .filter { it.isNotBlank() && it != "Unknown" }
            .joinToString("  ")
        val match   = freqPattern.find(text)
        val rawFreq = match?.groupValues?.get(2)?.replace(',', '.')?.takeIf { it.isNotEmpty() }
        val freqVal = rawFreq?.toFloatOrNull()
        val explicitBand = match?.groupValues?.get(1)?.replace(" ", "")?.uppercase().orEmpty()
        val band = when {
            explicitBand.isNotEmpty()                 -> explicitBand
            freqVal != null && freqVal in 520f..1710f -> "AM"
            else                                      -> "FM"
        }
        // Whatever isn't the frequency is the station / RDS text
        val station = (if (match != null) text.replace(match.value, "") else text)
            .trim(' ', '-', '|', '/', '•')
            .takeIf { it.isNotBlank() }
        return HardwareRadioState(band = band, freq = rawFreq ?: "—", stationName = station, canTune = false)
    }

    /** Parses the vendor MCU's media title, e.g. "FM1 90.10". */
    fun parseMcuTitle(title: String): HardwareRadioState? {
        if (title.isBlank()) return null
        val parts = title.trim().split("\\s+".toRegex())
        if (parts.size < 2) return null
        return HardwareRadioState(band = parts[0], freq = parts[1], canTune = true)
    }

    /**
     * The MCU frame that tunes to [freqMhz] on [band]:
     * 0x0d 0x08 | 0x5a 0xa5 0x0d 0x91 band bank(2 ASCII) zero padding freq(ASCII) | checksum (low byte of the frame sum).
     */
    fun mcuTuneFrame(band: String, freqMhz: Float): ByteArray {
        val bandByte = when (band) { "FM3" -> 0x03.toByte(); "AM" -> 0x04.toByte(); else -> 0x01.toByte() }
        val bankStr  = if (band == "FM2") "02" else "01"
        val freqStr  = if (band == "AM") String.format(java.util.Locale.US, "%.0f", freqMhz)
                       else String.format(java.util.Locale.US, "%.1f", freqMhz)
        val header   = byteArrayOf(0x5a.toByte(), 0xa5.toByte(), 0x0d.toByte())
        val data     = byteArrayOf(0x91.toByte(), bandByte, bankStr[0].code.toByte(), bankStr[1].code.toByte()) +
                       ByteArray(9 - freqStr.length) +
                       freqStr.map { it.code.toByte() }.toByteArray()
        val frame    = header + data
        val checksum = (frame.sumOf { it.toInt() and 0xFF } and 0xFF).toByte()
        return byteArrayOf(0x0d.toByte(), 0x08.toByte()) + frame + byteArrayOf(checksum)
    }
}
