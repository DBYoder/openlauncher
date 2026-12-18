package com.openlauncher.app.data

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/**
 * A full backup of the launcher's settings: every stored preference with its type, as JSON.
 *
 * Restoring writes the preferences back and lets [SettingsRepository] load them as it does at every start, so the
 * same checks apply (unknown values fall back to defaults, layouts are fitted to the grid) and settings added in later
 * versions need no backup code of their own.
 */
object SettingsBackup {
    const val FORMAT = "openlauncher-backup"
    const val VERSION = 1

    /** Not carried over: a picked wallpaper is a content URI whose read permission does not survive a reinstall. */
    val EXCLUDED_KEYS = setOf("wallpaper_uri")

    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun encode(values: Map<String, Any>, createdAtMs: Long, appVersion: String): String {
        val settings = JsonObject()
        for ((key, value) in values.toSortedMap()) {
            if (key in EXCLUDED_KEYS) continue
            val (type, json) = when (value) {
                is Boolean -> "boolean" to JsonPrimitive(value)
                is Int -> "int" to JsonPrimitive(value)
                is Long -> "long" to JsonPrimitive(value)
                is Float -> "float" to JsonPrimitive(value)
                is Double -> "double" to JsonPrimitive(value)
                is String -> "string" to JsonPrimitive(value)
                is Set<*> -> "stringSet" to JsonArray().apply { value.filterIsInstance<String>().sorted().forEach { add(it) } }
                else -> continue
            }
            settings.add(key, JsonObject().apply { addProperty("type", type); add("value", json) })
        }
        val root = JsonObject()
        root.addProperty("format", FORMAT)
        root.addProperty("version", VERSION)
        root.addProperty("createdAtMs", createdAtMs)
        root.addProperty("appVersion", appVersion)
        root.add("settings", settings)
        return gson.toJson(root)
    }

    sealed interface Result {
        data class Loaded(val values: Map<String, Any>) : Result
        data class Rejected(val reason: String) : Result
    }

    /** Typed values to write back. Entries with an unknown type or a value of the wrong kind are skipped. */
    fun decode(json: String): Result {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()
        if (root == null || !root.isJsonObject) return Result.Rejected("Not a backup file")
        val o = root.asJsonObject
        val format = o.get("format")?.takeIf { it.isJsonPrimitive }?.asString
        if (format == ThemeJson.FORMAT) return Result.Rejected("That is a theme file: use Import Theme")
        if (format != FORMAT) return Result.Rejected("Not an Open Launcher backup")
        val version = runCatching { o.get("version")?.asInt }.getOrNull() ?: return Result.Rejected("Backup has no version")
        if (version > VERSION) return Result.Rejected("Backup needs a newer launcher (version $version)")
        val settings = o.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return Result.Rejected("Backup has no settings")

        val values = linkedMapOf<String, Any>()
        for ((key, entry) in settings.entrySet()) {
            if (key in EXCLUDED_KEYS || !entry.isJsonObject) continue
            val e = entry.asJsonObject
            val type = e.get("type")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
            val v = e.get("value") ?: continue
            val value: Any? = runCatching {
                when (type) {
                    "boolean" -> v.asJsonPrimitive.takeIf { it.isBoolean }?.asBoolean
                    "int" -> v.asJsonPrimitive.takeIf { it.isNumber }?.asNumber?.toString()?.toIntOrNull()
                    "long" -> v.asJsonPrimitive.takeIf { it.isNumber }?.asNumber?.toString()?.toLongOrNull()
                    "float" -> v.asJsonPrimitive.takeIf { it.isNumber }?.asFloat
                    "double" -> v.asJsonPrimitive.takeIf { it.isNumber }?.asDouble
                    "string" -> v.asJsonPrimitive.takeIf { it.isString }?.asString
                    "stringSet" -> v.asJsonArray.mapNotNull { it.takeIf { x -> x.isJsonPrimitive && x.asJsonPrimitive.isString }?.asString }.toSet()
                    else -> null
                }
            }.getOrNull()
            if (value != null) values[key] = value
        }
        if (values.isEmpty()) return Result.Rejected("Backup is empty")
        return Result.Loaded(values)
    }
}
