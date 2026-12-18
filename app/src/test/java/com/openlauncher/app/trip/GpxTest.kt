package com.openlauncher.app.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class GpxTest {
    private fun gps(t: Long, lat: Double, lon: Double, speed: Double? = 20.0, acc: Double? = 5.0) =
        TrackEvent.Gps(Fix(t, lat, lon, speed, acc))

    private fun parse(xml: String) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(xml.byteInputStream())

    @Test fun oneSegmentPerStretchOfDriving() {
        val events = listOf(
            TrackEvent.Start(0), gps(1_000, 40.0, -105.0), gps(2_000, 40.001, -105.001),
            TrackEvent.Pause(3_000), TrackEvent.Resume(60_000),
            gps(61_000, 40.01, -105.01), TrackEvent.Finish(62_000),
        )
        val doc = parse(Gpx.build(events, "Trip")!!)
        val segs = doc.getElementsByTagName("trkseg")
        assertEquals(2, segs.length)
        assertEquals(3, doc.getElementsByTagName("trkpt").length)
        val first = doc.getElementsByTagName("trkpt").item(0)
        assertEquals("40.0000000", first.attributes.getNamedItem("lat").nodeValue)
        assertEquals("-105.0000000", first.attributes.getNamedItem("lon").nodeValue)
    }

    @Test fun timesAreUtcIso() {
        val xml = Gpx.build(listOf(TrackEvent.Start(0), gps(1_700_000_000_000, 1.0, 2.0)), "T")!!
        assertTrue(xml, xml.contains("<time>2023-11-14T22:13:20Z</time>"))
    }

    @Test fun speedIsWrittenWhenKnown() {
        val xml = Gpx.build(listOf(gps(0, 1.0, 2.0, speed = 26.8), gps(1_000, 1.0, 2.0001, speed = null)), "T")!!
        assertTrue(xml.contains("<speed>26.80</speed>"))
        assertEquals(1, Regex("<speed>").findAll(xml).count())
    }

    @Test fun skipsInaccurateAndInvalidFixes() {
        val events = listOf(gps(0, 1.0, 2.0, acc = 120.0), gps(1, 95.0, 2.0), gps(2, Double.NaN, 2.0), gps(3, 1.0, 2.0, acc = null))
        assertEquals(1, parse(Gpx.build(events, "T")!!).getElementsByTagName("trkpt").length)
    }

    @Test fun nothingToExport() {
        assertNull(Gpx.build(emptyList(), "T"))
        assertNull(Gpx.build(listOf(TrackEvent.Start(0), TrackEvent.Finish(5)), "T"))
        assertNull(Gpx.build(listOf(gps(0, 1.0, 2.0, acc = 500.0)), "T"))
    }

    @Test fun escapesTheName() {
        val xml = Gpx.build(listOf(gps(0, 1.0, 2.0)), "Mom & Dad's <road> \"trip\"")!!
        val doc = parse(xml) // would throw if not well-formed
        assertEquals("Mom & Dad's <road> \"trip\"", doc.getElementsByTagName("name").item(0).textContent)
        assertFalse(xml.contains("& "))
    }

    @Test fun demoDriveExports() {
        val drive = DemoDrive.generate()
        val events = listOf(TrackEvent.Start(drive.startMs)) + drive.fixes.map { TrackEvent.Gps(it) } +
            TrackEvent.Finish(drive.fixes.last().timeMs)
        val xml = Gpx.build(events, "Demo")!!
        assertEquals(drive.fixes.size, parse(xml).getElementsByTagName("trkpt").length)
    }
}
