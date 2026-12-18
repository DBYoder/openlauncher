package com.openlauncher.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAppsTest {

    // A typical aftermarket head unit: vendor apps (system) plus a few downloads
    private val unit = listOf(
        InstalledApp("com.android.settings", "Settings", true),
        InstalledApp("com.vendor.fmradio", "Radio", true),
        InstalledApp("com.vendor.media", "Music", true),
        InstalledApp("com.vendor.video", "Video", true),
        InstalledApp("com.vendor.btmusic", "BT Music", true),
        InstalledApp("com.vendor.bluetooth", "Bluetooth", true),
        InstalledApp("com.vendor.avin", "AUX", true),
        InstalledApp("com.vendor.eq", "Equalizer", true),
        InstalledApp("com.vendor.carcamera", "Camera", true),
        InstalledApp("com.zjinnova.zlink", "ZLINK", false),
        InstalledApp("com.spotify.music", "Spotify", false),
        InstalledApp("tunein.player", "TuneIn Radio", false),
        InstalledApp("com.google.android.apps.maps", "Maps", true),
    )

    private fun first(icon: DefaultShortcutIcon, apps: List<InstalledApp> = unit, preferred: String = "") =
        DefaultApps.candidates(icon, apps, preferred).firstOrNull()

    @Test fun findsTheUnitsOwnApps() {
        assertEquals("com.vendor.fmradio", first(DefaultShortcutIcon.RADIO))
        assertEquals("com.vendor.media", first(DefaultShortcutIcon.MUSIC))
        assertEquals("com.vendor.bluetooth", first(DefaultShortcutIcon.PHONE))
        assertEquals("com.vendor.carcamera", first(DefaultShortcutIcon.CAMERA))
        assertEquals("com.google.android.apps.maps", first(DefaultShortcutIcon.NAVIGATION))
    }

    @Test fun musicIsTheLocalPlayerNotStreamingOrBluetooth() {
        val music = DefaultApps.candidates(DefaultShortcutIcon.MUSIC, unit)
        assertFalse("com.spotify.music" in music)
        assertFalse("com.vendor.btmusic" in music)
        assertFalse("com.vendor.video" in music)
        assertFalse("com.vendor.eq" in music)
    }

    @Test fun radioIsTheTunerNotInternetRadio() {
        assertFalse("tunein.player" in DefaultApps.candidates(DefaultShortcutIcon.RADIO, unit))
    }

    @Test fun phoneIsNotBluetoothMusic() {
        assertFalse("com.vendor.btmusic" in DefaultApps.candidates(DefaultShortcutIcon.PHONE, unit))
    }

    @Test fun knownPackagesComeFirst() {
        val apps = unit + InstalledApp("com.syu.music", "Media Player", true) + InstalledApp("com.syu.bt", "BT", true)
        assertEquals("com.syu.music", first(DefaultShortcutIcon.MUSIC, apps))
        assertEquals("com.syu.bt", first(DefaultShortcutIcon.PHONE, apps))
    }

    @Test fun theRadioAppPickedForTheWidgetLeads() {
        val apps = unit + InstalledApp("com.other.tuner", "Car Tuner", true)
        assertEquals("com.other.tuner", first(DefaultShortcutIcon.RADIO, apps, preferred = "com.other.tuner"))
        // Not installed: ignored
        assertEquals("com.vendor.fmradio", first(DefaultShortcutIcon.RADIO, unit, preferred = "com.gone"))
    }

    @Test fun builtInAppsBeatDownloads() {
        val apps = listOf(InstalledApp("com.someone.musicplayer", "Music Player", false), InstalledApp("com.vendor.media", "Music", true))
        assertEquals("com.vendor.media", first(DefaultShortcutIcon.MUSIC, apps))
    }

    @Test fun nothingMatchingMeansNoCandidates() {
        val bare = listOf(InstalledApp("com.android.settings", "Settings", true), InstalledApp("com.spotify.music", "Spotify"))
        assertTrue(DefaultApps.candidates(DefaultShortcutIcon.MUSIC, bare).isEmpty())
        assertTrue(DefaultApps.candidates(DefaultShortcutIcon.RADIO, bare).isEmpty())
        assertFalse(DefaultApps.supports(DefaultShortcutIcon.STAR))
        assertTrue(DefaultApps.candidates(DefaultShortcutIcon.STAR, unit).isEmpty())
    }

    @Test fun equalizerFindsTheUnitsEqApp() {
        assertEquals("com.vendor.eq", DefaultApps.equalizer(unit).firstOrNull())
    }

    @Test fun equalizerKnowsCommonNamesAndSkipsLookalikes() {
        val apps = listOf(
            InstalledApp("com.vendor.media", "Music Player", true),
            InstalledApp("com.android.soundrecorder", "Sound Recorder", true),
            InstalledApp("com.soundcloud.android", "SoundCloud", false),
            InstalledApp("com.melodis.soundhound", "SoundHound", false),
            InstalledApp("com.vendor.audiosettings", "Sound", true),
        )
        assertEquals(listOf("com.vendor.audiosettings"), DefaultApps.equalizer(apps))
        assertEquals("com.syu.eq", DefaultApps.equalizer(apps + InstalledApp("com.syu.eq", "EQ", true)).first())
        assertEquals("com.example.dsp", DefaultApps.equalizer(listOf(InstalledApp("com.example.dsp", "DSP Audio", false))).first())
    }

    @Test fun equalizerPrefersThePickedAppAndFindsNothingWhenThereIsNone() {
        val picked = InstalledApp("com.example.poweramp.eq", "Poweramp Equalizer", false)
        assertEquals(picked.packageName, DefaultApps.equalizer(unit + picked, preferred = picked.packageName).first())
        assertTrue(DefaultApps.equalizer(unit.filter { it.packageName != "com.vendor.eq" }).isEmpty())
    }
}
