package com.openlauncher.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val VEHICLE_NAME       = stringPreferencesKey("vehicle_name")
        val ACCENT_COLOR       = intPreferencesKey("accent_color")
        val BG_COLOR           = intPreferencesKey("bg_color")
        val FONT_COLOR         = intPreferencesKey("font_color")
        val WALLPAPER_URI      = stringPreferencesKey("wallpaper_uri")
        val FONT_BOLD          = booleanPreferencesKey("font_bold")
        val TEXT_SCALE         = floatPreferencesKey("text_scale")
        val SIDEBAR_SCALE      = floatPreferencesKey("sidebar_scale")
        val UI_SCALE           = floatPreferencesKey("ui_scale")
        val CLOCK_STYLE        = stringPreferencesKey("clock_style")
        val UNIT_SYSTEM        = stringPreferencesKey("unit_system")
        val APP_FONT           = stringPreferencesKey("app_font")
        val SHORTCUTS_JSON     = stringPreferencesKey("shortcuts_json")
        val WIDGET_LAYOUT_JSON = stringPreferencesKey("widget_layout_json")
        val GRID_COLS          = intPreferencesKey("grid_cols")
        val GRID_ROWS          = intPreferencesKey("grid_rows")
        val CAR_PLAY_PACKAGE      = stringPreferencesKey("car_play_package")
        val ANDROID_AUTO_PACKAGE  = stringPreferencesKey("android_auto_package")
        val USE_GRADIENT          = booleanPreferencesKey("use_gradient")
        val GRADIENT_END_COLOR    = intPreferencesKey("gradient_end_color")
        val WALLPAPER_DIM         = floatPreferencesKey("wallpaper_dim")
        val RIGHT_HAND_DRIVE      = booleanPreferencesKey("right_hand_drive") // kept for migration
        val SIDEBAR_POSITION           = stringPreferencesKey("sidebar_position")
        val BOTTOM_BAR_SHORTCUTS_RIGHT = booleanPreferencesKey("bottom_bar_shortcuts_right")
        val DAY_NIGHT_MODE        = stringPreferencesKey("day_night_mode")
        // Set once settings are saved by a version where Sunrise / sunset is the default
        val DAY_NIGHT_AUTO_DEFAULT = booleanPreferencesKey("day_night_auto_default")
        val SHOW_PIP              = booleanPreferencesKey("show_pip")
        val PIP_APP_PACKAGE       = stringPreferencesKey("pip_app_package")
        val RADIO_PACKAGE         = stringPreferencesKey("radio_package")
        val ONBOARDING_COMPLETED  = booleanPreferencesKey("onboarding_completed")
        val COMPASS_OFFSET        = floatPreferencesKey("compass_offset")
        val SOUNDBOARD_PADS_JSON  = stringPreferencesKey("soundboard_pads_json")
        val VITALS_AS_BARS        = booleanPreferencesKey("vitals_as_bars")
        val SPEEDOMETER_DIGITAL_ONLY = booleanPreferencesKey("speedometer_digital_only")
        val APP_SHORTCUT_PACKAGE  = stringPreferencesKey("app_shortcut_package")
        val EQ_PACKAGE            = stringPreferencesKey("eq_package")
        val TIME_ZONE_FROM_GPS    = booleanPreferencesKey("time_zone_from_gps")
        val TRIP_AUTO_PAUSE       = booleanPreferencesKey("trip_auto_pause")
        val GRADIENT_DIRECTION    = stringPreferencesKey("gradient_direction")
        val USE_CUSTOM_BG_COLOR   = booleanPreferencesKey("use_custom_bg_color")
        val NIGHT_COLORS          = stringPreferencesKey("color_roles_night")
        val DAY_COLORS            = stringPreferencesKey("color_roles_day")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> readSettings(prefs) }

    private fun readSettings(prefs: Preferences): AppSettings {
            val defaults = AppSettings()
            val shortcuts = prefs[Keys.SHORTCUTS_JSON]?.let { SettingsJson.shortcuts(it) } ?: defaults.shortcuts

            val storedVisible = WidgetType.entries.filterTo(mutableSetOf()) { t ->
                prefs[booleanPreferencesKey(t.storageKey)] ?: t.defaultVisible
            }
            val savedCols = prefs[Keys.GRID_COLS]
            val gridSize = GridSize.clamped(savedCols ?: GridSize.DEFAULT.cols, prefs[Keys.GRID_ROWS] ?: GridSize.DEFAULT.rows)
            val storedLayout = prefs[Keys.WIDGET_LAYOUT_JSON]?.let { SettingsJson.widgetLayout(it) }
            // Settings from before the app shortcut existed: it takes the weather tile's place
            val shortcutKeySaved = prefs[booleanPreferencesKey(WidgetType.APP_SHORTCUT.storageKey)] != null
            val (loadedLayout, savedVisible) = if (storedLayout == null) null to storedVisible else {
                // Weather counted as on when its key was never saved, as it was on by default then
                val oldVisible = if (prefs[booleanPreferencesKey(WidgetType.WEATHER.storageKey)] == null)
                    storedVisible + WidgetType.WEATHER else storedVisible
                val (l, v) = swapWeatherForAppShortcut(storedLayout, oldVisible, shortcutKeySaved)
                val swappedVisible = if (l === storedLayout) storedVisible else v.toMutableSet()
                // Settings from before the EQ tile existed: give it a cell (or start it switched off)
                val eqKeySaved = prefs[booleanPreferencesKey(WidgetType.EQUALIZER.storageKey)] != null
                val (l2, v2) = placeEqualizer(l, swappedVisible, eqKeySaved, gridSize)
                l2 to v2.toMutableSet()
            }
            // Migrate: the very old 2×2 layout has no widget with gridX≥2 — replace with the 3×2 default. Only for
            // settings saved before the grid size existed: on a chosen 2-column grid that layout is normal.
            val legacy2x2 = savedCols == null && loadedLayout != null && loadedLayout.none { it.gridX >= 2 }
            // Fit to the grid: repairs overlaps older versions could save; widgets with no room are switched off
            val fit = WidgetGrid(gridSize).fit(
                if (loadedLayout == null || legacy2x2) defaults.widgetLayout else loadedLayout,
                savedVisible.mapTo(mutableSetOf()) { it.id }
            )
            val widgets = fit.layout
            val visibleWidgets = savedVisible.filterTo(mutableSetOf()) { it.id !in fit.overflow }

            return AppSettings(
                vehicleName    = prefs[Keys.VEHICLE_NAME]     ?: defaults.vehicleName,
                accentColor    = prefs[Keys.ACCENT_COLOR]     ?: defaults.accentColor,
                backgroundColor = prefs[Keys.BG_COLOR]        ?: defaults.backgroundColor,
                fontColor      = prefs[Keys.FONT_COLOR]       ?: defaults.fontColor,
                wallpaperUri   = prefs[Keys.WALLPAPER_URI]    ?: defaults.wallpaperUri,
                fontBold       = prefs[Keys.FONT_BOLD]        ?: defaults.fontBold,
                textScale      = prefs[Keys.TEXT_SCALE]       ?: defaults.textScale,
                sidebarScale   = prefs[Keys.SIDEBAR_SCALE]    ?: defaults.sidebarScale,
                uiScale        = prefs[Keys.UI_SCALE]         ?: defaults.uiScale,
                clockStyle     = prefs[Keys.CLOCK_STYLE]?.let { runCatching { ClockStyle.valueOf(it) }.getOrNull() } ?: defaults.clockStyle,
                unitSystem     = prefs[Keys.UNIT_SYSTEM]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: defaults.unitSystem,
                appFont        = prefs[Keys.APP_FONT]?.let { runCatching { AppFont.valueOf(it) }.getOrNull() } ?: defaults.appFont,
                visibleWidgets = visibleWidgets,
                gridSize       = gridSize,
                shortcuts      = shortcuts,
                widgetLayout   = widgets,
                carPlayPackage      = prefs[Keys.CAR_PLAY_PACKAGE]      ?: defaults.carPlayPackage,
                androidAutoPackage  = prefs[Keys.ANDROID_AUTO_PACKAGE]  ?: defaults.androidAutoPackage,
                appShortcutPackage  = prefs[Keys.APP_SHORTCUT_PACKAGE]  ?: defaults.appShortcutPackage,
                eqPackage           = prefs[Keys.EQ_PACKAGE]            ?: defaults.eqPackage,
                useGradient      = prefs[Keys.USE_GRADIENT]        ?: defaults.useGradient,
                gradientEndColor = prefs[Keys.GRADIENT_END_COLOR]  ?: defaults.gradientEndColor,
                wallpaperDim     = prefs[Keys.WALLPAPER_DIM]       ?: defaults.wallpaperDim,
                sidebarPosition  = prefs[Keys.SIDEBAR_POSITION]?.let { runCatching { SidebarPosition.valueOf(it) }.getOrNull() }
                                   ?: if (prefs[Keys.RIGHT_HAND_DRIVE] == true) SidebarPosition.RIGHT else defaults.sidebarPosition,
                bottomBarShortcutsRight = prefs[Keys.BOTTOM_BAR_SHORTCUTS_RIGHT] ?: defaults.bottomBarShortcutsRight,
                dayNightMode     = (prefs[Keys.DAY_NIGHT_MODE]?.let { runCatching { DayNightMode.valueOf(it) }.getOrNull() } ?: defaults.dayNightMode)
                    // Always-dark was the old default: moved to Sunrise / sunset once; a later choice of dark stays
                    .let { if (it == DayNightMode.DARK && prefs[Keys.DAY_NIGHT_AUTO_DEFAULT] != true) DayNightMode.AUTO else it },
                showPip          = prefs[Keys.SHOW_PIP]         ?: defaults.showPip,
                pipAppPackage    = prefs[Keys.PIP_APP_PACKAGE]  ?: defaults.pipAppPackage,
                radioPackage     = prefs[Keys.RADIO_PACKAGE]    ?: defaults.radioPackage,
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted,
                compassOffset    = prefs[Keys.COMPASS_OFFSET]    ?: defaults.compassOffset,
                soundboardPads   = prefs[Keys.SOUNDBOARD_PADS_JSON]?.let { SettingsJson.soundPads(it) } ?: defaults.soundboardPads,
                vitalsAsBars     = prefs[Keys.VITALS_AS_BARS] ?: defaults.vitalsAsBars,
                speedometerDigitalOnly = prefs[Keys.SPEEDOMETER_DIGITAL_ONLY] ?: defaults.speedometerDigitalOnly,
                timeZoneFromGps = prefs[Keys.TIME_ZONE_FROM_GPS] ?: defaults.timeZoneFromGps,
                tripAutoPause = prefs[Keys.TRIP_AUTO_PAUSE] ?: defaults.tripAutoPause,
                gradientDirection = prefs[Keys.GRADIENT_DIRECTION]?.let { runCatching { GradientDirection.valueOf(it) }.getOrNull() } ?: defaults.gradientDirection,
                useCustomBackgroundColor = prefs[Keys.USE_CUSTOM_BG_COLOR] ?: defaults.useCustomBackgroundColor,
                nightColors      = ColorOverrides.decode(prefs[Keys.NIGHT_COLORS]),
                dayColors        = ColorOverrides.decode(prefs[Keys.DAY_COLORS]),
            )
    }

    suspend fun saveSettings(s: AppSettings) {
        context.dataStore.edit { prefs -> writeSettings(prefs, s) }
    }

    /**
     * Atomic read-modify-write. DataStore serializes edit blocks, so concurrent
     * updates can't overwrite each other (unlike transforming a stale snapshot).
     */
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs -> writeSettings(prefs, transform(readSettings(prefs))) }
    }

    private fun writeSettings(prefs: MutablePreferences, s: AppSettings) {
            prefs[Keys.VEHICLE_NAME]       = s.vehicleName
            prefs[Keys.ACCENT_COLOR]       = s.accentColor
            prefs[Keys.BG_COLOR]           = s.backgroundColor
            prefs[Keys.FONT_COLOR]         = s.fontColor
            prefs[Keys.WALLPAPER_URI]      = s.wallpaperUri
            prefs[Keys.FONT_BOLD]          = s.fontBold
            prefs[Keys.TEXT_SCALE]         = s.textScale
            prefs[Keys.SIDEBAR_SCALE]      = s.sidebarScale
            prefs[Keys.UI_SCALE]           = s.uiScale
            prefs[Keys.CLOCK_STYLE]        = s.clockStyle.name
            prefs[Keys.UNIT_SYSTEM]        = s.unitSystem.name
            prefs[Keys.APP_FONT]           = s.appFont.name
            WidgetType.entries.forEach { t -> prefs[booleanPreferencesKey(t.storageKey)] = t in s.visibleWidgets }
            prefs[Keys.SHORTCUTS_JSON]     = SettingsJson.toJson(s.shortcuts)
            prefs[Keys.WIDGET_LAYOUT_JSON] = SettingsJson.toJson(s.widgetLayout)
            prefs[Keys.GRID_COLS]          = s.gridSize.cols
            prefs[Keys.GRID_ROWS]          = s.gridSize.rows
            prefs[Keys.CAR_PLAY_PACKAGE]      = s.carPlayPackage
            prefs[Keys.ANDROID_AUTO_PACKAGE]  = s.androidAutoPackage
            prefs[Keys.APP_SHORTCUT_PACKAGE]  = s.appShortcutPackage
            prefs[Keys.EQ_PACKAGE]            = s.eqPackage
            prefs[Keys.USE_GRADIENT]       = s.useGradient
            prefs[Keys.GRADIENT_END_COLOR] = s.gradientEndColor
            prefs[Keys.WALLPAPER_DIM]      = s.wallpaperDim
            prefs[Keys.SIDEBAR_POSITION]           = s.sidebarPosition.name
            prefs[Keys.BOTTOM_BAR_SHORTCUTS_RIGHT] = s.bottomBarShortcutsRight
            prefs[Keys.DAY_NIGHT_MODE]     = s.dayNightMode.name
            prefs[Keys.DAY_NIGHT_AUTO_DEFAULT] = true
            prefs[Keys.SHOW_PIP]           = s.showPip
            prefs[Keys.PIP_APP_PACKAGE]    = s.pipAppPackage
            prefs[Keys.RADIO_PACKAGE]      = s.radioPackage
            prefs[Keys.ONBOARDING_COMPLETED] = s.onboardingCompleted
            prefs[Keys.COMPASS_OFFSET]     = s.compassOffset
            prefs[Keys.SOUNDBOARD_PADS_JSON] = SettingsJson.toJson(s.soundboardPads)
            prefs[Keys.VITALS_AS_BARS]     = s.vitalsAsBars
            prefs[Keys.SPEEDOMETER_DIGITAL_ONLY] = s.speedometerDigitalOnly
            prefs[Keys.TIME_ZONE_FROM_GPS] = s.timeZoneFromGps
            prefs[Keys.TRIP_AUTO_PAUSE] = s.tripAutoPause
            prefs[Keys.GRADIENT_DIRECTION] = s.gradientDirection.name
            prefs[Keys.USE_CUSTOM_BG_COLOR] = s.useCustomBackgroundColor
            prefs[Keys.NIGHT_COLORS]       = ColorOverrides.encode(s.nightColors)
            prefs[Keys.DAY_COLORS]         = ColorOverrides.encode(s.dayColors)
    }

    /** Every stored setting as a backup file (see [SettingsBackup]). */
    suspend fun exportBackup(appVersion: String): String {
        val values = context.dataStore.data.first().asMap().mapKeys { it.key.name }
        return SettingsBackup.encode(values, System.currentTimeMillis(), appVersion)
    }

    /**
     * Replaces all settings with a backup's, keeping the current wallpaper. The result is loaded inside the same
     * transaction; if a value has the wrong type for this version, that throws and nothing is changed.
     */
    suspend fun restoreBackup(values: Map<String, Any>) {
        context.dataStore.edit { prefs ->
            val wallpaper = prefs[Keys.WALLPAPER_URI]
            prefs.clear()
            for ((k, v) in values) when (v) {
                is Boolean -> prefs[booleanPreferencesKey(k)] = v
                is Int -> prefs[intPreferencesKey(k)] = v
                is Long -> prefs[longPreferencesKey(k)] = v
                is Float -> prefs[floatPreferencesKey(k)] = v
                is Double -> prefs[doublePreferencesKey(k)] = v
                is String -> prefs[stringPreferencesKey(k)] = v
                is Set<*> -> prefs[stringSetPreferencesKey(k)] = v.filterIsInstance<String>().toSet()
            }
            wallpaper?.let { prefs[Keys.WALLPAPER_URI] = it }
            try { readSettings(prefs) } catch (e: Exception) {
                throw IllegalArgumentException("The backup doesn't match this version of the launcher", e)
            }
        }
    }

    suspend fun resetToDefaults() {
        context.dataStore.edit { it.clear() }
    }
}
