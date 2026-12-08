package com.openlauncher.app.data

/**
 * The colour roles the user can override (the Color Engine). Mirrors the fields of
 * `ui.theme.LauncherColors`; kept free of Compose so settings code and tests can use it.
 */
enum class ColorRole(val key: String, val title: String, val description: String) {
    CONTENT("content", "Text", "Main text, numbers, clock hands"),
    CONTENT_SECONDARY("content_secondary", "Secondary Text", "Units, conditions, sublabels"),
    LABEL("label", "Labels", "Small captions and section titles"),
    ICON("icon", "Icons", "Status, control and inactive icons"),
    BORDER("border", "Borders", "Rings, buttons, input fields"),
    DIVIDER("divider", "Dividers", "Lines between rows and sections"),
    TRACK("track", "Tracks", "Empty part of bars and gauges"),
    SURFACE("surface", "Surfaces", "Dialogs, menus and tiles"),
    SURFACE_VARIANT("surface_variant", "Inactive Surfaces", "Inactive chips and panels"),
    DISABLED("disabled", "Disabled", "Controls that can't be used right now"),
    DANGER("danger", "Warning", "Reset, stop and error highlights");

    companion object {
        fun fromKey(key: String): ColorRole? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Saves role overrides as `content=FF112233,label=80FFFFFF` (role key = ARGB hex).
 * Unknown roles and unreadable colours are skipped rather than failing, so a newer or hand-edited value still loads.
 */
object ColorOverrides {
    fun encode(overrides: Map<ColorRole, Int>): String =
        overrides.entries.sortedBy { it.key.ordinal }.joinToString(",") { (role, argb) -> "${role.key}=${hex(argb)}" }

    fun decode(text: String?): Map<ColorRole, Int> {
        if (text.isNullOrBlank()) return emptyMap()
        val result = linkedMapOf<ColorRole, Int>()
        for (entry in text.split(',')) {
            val parts = entry.split('=', limit = 2)
            if (parts.size != 2) continue
            val role = ColorRole.fromKey(parts[0].trim()) ?: continue
            val argb = parseHex(parts[1]) ?: continue
            result[role] = argb
        }
        return result
    }

    fun hex(argb: Int): String = "%08X".format(argb)

    /** Accepts `RRGGBB` (opaque) or `AARRGGBB`, with or without a leading `#`. */
    fun parseHex(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 && digits.length != 8) return null
        val value = digits.toLongOrNull(16) ?: return null
        return if (digits.length == 6) (0xFF000000L or value).toInt() else value.toInt()
    }
}
