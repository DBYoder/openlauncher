package com.openlauncher.app.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.google.gson.reflect.TypeToken

/**
 * Reads and writes the lists that settings keep as JSON (shortcuts, widget layout, sound pads).
 *
 * Gson does not call Kotlin constructors, so a field missing from saved JSON (written by an older version) would come
 * back as null — or false for a Boolean, which hid widgets — even when the Kotlin type is non-null with a default.
 * An enum name a later version renamed also comes back as null. Either way the crash happens later, far from here.
 * So: instance creators give Gson an object that already holds the defaults (missing fields keep them), and each
 * list is then cleaned of the nulls that explicit JSON nulls or unknown enum names can still produce.
 *
 * Every read returns null when the JSON cannot be parsed at all; the caller falls back to its defaults.
 */
object SettingsJson {

    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(ShortcutConfig::class.java, InstanceCreator { ShortcutConfig() })
        .registerTypeAdapter(WidgetConfig::class.java, InstanceCreator { WidgetConfig(id = "", gridX = 0, gridY = 0) })
        .registerTypeAdapter(SoundPadConfig::class.java, InstanceCreator { SoundPadConfig("+") })
        .create()

    fun toJson(value: Any): String = gson.toJson(value)

    fun shortcuts(json: String): List<ShortcutConfig>? =
        parse<ShortcutConfig>(json, object : TypeToken<List<ShortcutConfig>>() {})?.map { it.sanitized() }

    fun soundPads(json: String): List<SoundPadConfig>? =
        parse<SoundPadConfig>(json, object : TypeToken<List<SoundPadConfig>>() {})?.map { it.sanitized() }

    /** Entries with no id are dropped, duplicates keep the first, and negative positions or empty sizes are fixed. */
    fun widgetLayout(json: String): List<WidgetConfig>? =
        parse<WidgetConfig>(json, object : TypeToken<List<WidgetConfig>>() {})
            ?.mapNotNull { it.sanitized() }
            ?.distinctBy { it.id }

    private fun <T> parse(json: String, type: TypeToken<List<T>>): List<T>? =
        runCatching { gson.fromJson<List<T?>>(json, type.type) }.getOrNull()?.filterNotNull()

    // The casts to nullable types are deliberate: Gson can put null into fields Kotlin believes are non-null.

    @Suppress("USELESS_CAST", "USELESS_ELVIS")
    private fun ShortcutConfig.sanitized() = ShortcutConfig(
        packageName = (packageName as String?) ?: "",
        label = (label as String?) ?: "",
        isDefault = isDefault,
        defaultIcon = (defaultIcon as DefaultShortcutIcon?) ?: DefaultShortcutIcon.NONE,
        customIconOverride = customIconOverride,
    )

    @Suppress("USELESS_CAST", "USELESS_ELVIS")
    private fun SoundPadConfig.sanitized() = SoundPadConfig(
        label = (label as String?) ?: "+",
        audioUri = (audioUri as String?) ?: "",
        synthType = (synthType as String?) ?: "",
    )

    /** Clamping to the grid happens later (WidgetGrid.fit), once the grid size is known. */
    @Suppress("USELESS_CAST")
    private fun WidgetConfig.sanitized(): WidgetConfig? {
        val id = (id as String?)?.takeIf { it.isNotBlank() } ?: return null
        return WidgetConfig(
            id = id,
            gridX = gridX.coerceAtLeast(0),
            gridY = gridY.coerceAtLeast(0),
            spanX = spanX.coerceAtLeast(1),
            spanY = spanY.coerceAtLeast(1),
            enabled = enabled,
        )
    }
}
