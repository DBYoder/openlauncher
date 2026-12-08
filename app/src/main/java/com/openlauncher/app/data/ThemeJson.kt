package com.openlauncher.app.data

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Theming Engine: the launcher's look as a small, readable JSON file that can be saved, shared and loaded.
 *
 * A theme carries colours, background, font and the Color Engine overrides, and nothing about layout, shortcuts or
 * apps. Loading applies only the keys a file contains, so a hand-written theme can change just the accent.
 */
object ThemeJson {
    const val FORMAT = "openlauncher-theme"
    const val VERSION = 1

    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun export(s: AppSettings, name: String = "My theme"): String {
        val o = JsonObject()
        o.addProperty("format", FORMAT)
        o.addProperty("version", VERSION)
        o.addProperty("name", name)
        o.addProperty("accent", "#" + ColorOverrides.hex(s.accentColor))
        o.addProperty("text", "#" + ColorOverrides.hex(s.fontColor))
        o.add("background", JsonObject().apply {
            addProperty("custom", s.useCustomBackgroundColor)
            addProperty("color", "#" + ColorOverrides.hex(s.backgroundColor))
            addProperty("gradient", s.useGradient)
            addProperty("gradientEnd", "#" + ColorOverrides.hex(s.gradientEndColor))
            addProperty("gradientDirection", s.gradientDirection.name)
        })
        o.add("font", JsonObject().apply {
            addProperty("family", s.appFont.name)
            addProperty("bold", s.fontBold)
        })
        o.add("nightRoles", roles(s.nightColors))
        o.add("dayRoles", roles(s.dayColors))
        return gson.toJson(o)
    }

    sealed interface Result {
        data class Loaded(val settings: AppSettings, val name: String) : Result
        data class Rejected(val reason: String) : Result
    }

    /** Applies the theme in [json] on top of [current]. Unknown keys and unreadable values are ignored. */
    fun import(json: String, current: AppSettings): Result {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()
        if (root == null || !root.isJsonObject) return Result.Rejected("Not a theme file")
        val o = root.asJsonObject
        if (o.str("format") != FORMAT) return Result.Rejected("Not an Open Launcher theme")
        val version = runCatching { o.get("version")?.asInt }.getOrNull() ?: return Result.Rejected("Theme has no version")
        if (version > VERSION) return Result.Rejected("Theme needs a newer launcher (version $version)")

        var s = current
        o.color("accent")?.let { s = s.copy(accentColor = it) }
        o.color("text")?.let { s = s.copy(fontColor = it) }
        o.obj("background")?.let { b ->
            b.bool("custom")?.let { s = s.copy(useCustomBackgroundColor = it) }
            b.color("color")?.let { s = s.copy(backgroundColor = it) }
            b.bool("gradient")?.let { s = s.copy(useGradient = it) }
            b.color("gradientEnd")?.let { s = s.copy(gradientEndColor = it) }
            b.enum<GradientDirection>("gradientDirection")?.let { s = s.copy(gradientDirection = it) }
        }
        o.obj("font")?.let { f ->
            f.enum<AppFont>("family")?.let { s = s.copy(appFont = it) }
            f.bool("bold")?.let { s = s.copy(fontBold = it) }
        }
        o.obj("nightRoles")?.let { s = s.copy(nightColors = readRoles(it)) }
        o.obj("dayRoles")?.let { s = s.copy(dayColors = readRoles(it)) }
        return Result.Loaded(s, o.str("name")?.take(60) ?: "Theme")
    }

    private fun roles(map: Map<ColorRole, Int>) = JsonObject().apply {
        map.entries.sortedBy { it.key.ordinal }.forEach { (role, argb) -> addProperty(role.key, "#" + ColorOverrides.hex(argb)) }
    }

    private fun readRoles(o: JsonObject): Map<ColorRole, Int> = buildMap {
        for ((key, value) in o.entrySet()) {
            val role = ColorRole.fromKey(key) ?: continue
            val argb = value.stringOrNull()?.let(ColorOverrides::parseHex) ?: continue
            put(role, argb)
        }
    }

    private fun JsonElement.stringOrNull(): String? =
        if (isJsonPrimitive && asJsonPrimitive.isString) asString else null

    private fun JsonObject.str(key: String): String? = get(key)?.stringOrNull()
    private fun JsonObject.color(key: String): Int? = str(key)?.let(ColorOverrides::parseHex)
    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.bool(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
    private inline fun <reified E : Enum<E>> JsonObject.enum(key: String): E? =
        str(key)?.let { name -> enumValues<E>().firstOrNull { it.name == name } }
}
