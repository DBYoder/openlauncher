package com.openlauncher.app.data

// Pure Kotlin on purpose (no Android imports): the matching rules are unit-tested on the JVM.

/** What the launcher knows about an installed app when guessing which one a sidebar button means. */
data class InstalledApp(val packageName: String, val label: String, val isSystem: Boolean = false)

/**
 * Finds the head unit's own app for a default sidebar button (Radio, Music, Phone, Camera, Navigation) that the user
 * has not assigned yet. Head unit makers name these apps differently, so known packages come first, then apps whose
 * package or name matches, preferring the unit's built-in (system) apps over downloaded ones.
 */
object DefaultApps {

    private class Rule(
        val known: List<String>,
        /** Matched against package name parts ("com.syu.bt" -> "com", "syu", "bt"): a part equal to or starting with one. */
        val packageWords: List<String>,
        /** Matched against the app's name, as whole words. */
        val labelWords: List<String>,
        /** Package or name containing any of these is never chosen (e.g. streaming apps for the USB music player). */
        val exclude: List<String> = emptyList(),
    )

    private val rules: Map<DefaultShortcutIcon, Rule> = mapOf(
        DefaultShortcutIcon.RADIO to Rule(
            known = listOf("com.szchoiceway.radio", "com.syu.radio", "com.microntek.radio", "com.android.fmradio",
                "com.caf.fmradio", "com.mediatek.fmradio", "com.hct.radio"),
            packageWords = listOf("radio", "fmradio", "tuner"),
            labelWords = listOf("radio", "fm", "tuner"),
            exclude = listOf("tunein", "iheart", "pandora", "sirius", "internet", "online", "podcast"),
        ),
        DefaultShortcutIcon.MUSIC to Rule(
            known = listOf("com.syu.music", "com.szchoiceway.musicplayer", "com.microntek.music", "com.android.music",
                "com.hct.music"),
            packageWords = listOf("music", "musicplayer", "localmusic", "usbmusic", "audioplayer", "mediaplayer", "audio"),
            labelWords = listOf("music", "media", "audio", "usb", "player"),
            exclude = listOf("spotify", "youtube", "amazon", "pandora", "soundcloud", "deezer", "tidal", "apple",
                "bt", "bluetooth", "a2dp", "video", "radio", "settings", "equalizer", "eq"),
        ),
        DefaultShortcutIcon.PHONE to Rule(
            known = listOf("com.syu.bt", "com.microntek.bt", "com.szchoiceway.btsuite", "com.android.dialer",
                "com.google.android.dialer"),
            packageWords = listOf("bt", "bluetooth", "dialer", "phone", "contacts"),
            labelWords = listOf("bluetooth", "phone", "bt", "dialer", "call"),
            exclude = listOf("music", "audio", "a2dp", "settings", "headset"),
        ),
        DefaultShortcutIcon.CAMERA to Rule(
            known = listOf("com.syu.camera", "com.android.camera2", "com.android.camera"),
            packageWords = listOf("camera", "avm", "dvr", "reverse", "backcam", "dashcam"),
            labelWords = listOf("camera", "avm", "360", "dvr", "reverse", "dashcam", "rear"),
        ),
        DefaultShortcutIcon.NAVIGATION to Rule(
            known = listOf("com.google.android.apps.maps", "com.waze", "net.osmand.plus", "net.osmand", "com.sygic.aura",
                "com.here.app.maps"),
            packageWords = listOf("maps", "navi", "navigation", "gps"),
            labelWords = listOf("maps", "navigation", "navi", "gps"),
        ),
    ).let { it + (DefaultShortcutIcon.MAP to it.getValue(DefaultShortcutIcon.NAVIGATION)) }

    /** True when [icon] is a button type this can find an app for. */
    fun supports(icon: DefaultShortcutIcon): Boolean = icon in rules

    /**
     * The installed apps that could be [icon]'s app, best first. [preferred] (e.g. the radio app picked for the
     * radio widget) leads when installed. The caller opens the first one that can be launched.
     */
    fun candidates(icon: DefaultShortcutIcon, apps: List<InstalledApp>, preferred: String = ""): List<String> {
        val rule = rules[icon] ?: return emptyList()
        return candidates(rule, apps, preferred)
    }

    /**
     * The head unit's equalizer app, for the EQ tile. Units name it "EQ", "Equalizer", "DSP" or "Sound"; music
     * players, recorders and streaming apps are left out. [preferred] is the app the user picked for the tile.
     */
    private val equalizerRule = Rule(
        known = listOf("com.syu.eq", "com.szchoiceway.eq", "com.szchoiceway.equalizer", "com.microntek.eq",
            "com.hct.eq", "com.android.musicfx"),
        packageWords = listOf("eq", "equalizer", "equaliser", "dsp", "soundeffect", "audioeffect", "musicfx", "sound"),
        labelWords = listOf("eq", "equalizer", "equaliser", "dsp", "sound", "effects", "musicfx"),
        exclude = listOf("music", "player", "video", "radio", "recorder", "soundcloud", "soundhound", "spotify",
            "youtube", "pandora", "bluetooth", "bt", "camera", "navi", "maps"),
    )

    fun equalizer(apps: List<InstalledApp>, preferred: String = ""): List<String> =
        candidates(equalizerRule, apps, preferred)

    private fun candidates(rule: Rule, apps: List<InstalledApp>, preferred: String): List<String> {
        val installed = apps.associateBy { it.packageName }
        val result = mutableListOf<String>()
        if (preferred.isNotEmpty() && preferred in installed) result += preferred
        rule.known.filterTo(result) { it in installed && it !in result }

        fun words(text: String) = text.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        fun excluded(app: InstalledApp): Boolean {
            val all = words(app.packageName) + words(app.label)
            return rule.exclude.any { ex -> all.any { it == ex || (ex.length >= 4 && ex in it) } }
        }
        fun score(app: InstalledApp): Int {
            val parts = words(app.packageName).drop(1) // the "com" / "net" / "cn" prefix says nothing
            val labelWords = words(app.label)
            var s = 0
            if (labelWords.isNotEmpty() && labelWords.all { it in rule.labelWords }) s += 300   // "Radio", "Music Player"
            else if (labelWords.any { it in rule.labelWords }) s += 150                           // "USB Music"
            if (parts.any { p -> rule.packageWords.any { w -> p == w || p.startsWith(w) } }) s += 200
            if (s > 0 && app.isSystem) s += 400 // the unit's own app over any downloaded one
            return s
        }
        apps.asSequence()
            .filter { it.packageName !in result && !excluded(it) }
            .map { it to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<InstalledApp, Int>> { it.second }.thenBy { it.first.label })
            .mapTo(result) { it.first.packageName }
        return result
    }
}
