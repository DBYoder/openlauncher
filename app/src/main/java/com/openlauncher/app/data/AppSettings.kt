package com.openlauncher.app.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

enum class ClockStyle { DIGITAL, ANALOG }
enum class UnitSystem { METRIC, IMPERIAL }
enum class AppFont { SYSTEM, JETBRAINS_MONO, SOURCE_CODE_PRO }
enum class DayNightMode { DARK, LIGHT, AUTO, SYSTEM }
enum class SidebarPosition { LEFT, RIGHT, BOTTOM }
enum class GradientDirection { TOP_TO_BOTTOM, LEFT_TO_RIGHT, DIAGONAL, RADIAL }

enum class DefaultShortcutIcon {
    NONE,
    // Navigation & vehicle
    RADIO, CAMERA, PHONE, MAP, NAVIGATION, CAR, GAS_STATION, DASHBOARD,
    // Audio & media
    MUSIC, SPEAKER, HEADSET, EQUALIZER, VOLUME_UP,
    // Connectivity
    BLUETOOTH, WIFI,
    // Lighting & climate
    LIGHTBULB, BRIGHTNESS, AC, THERMOSTAT,
    // General utility
    TV, VIDEOCAM, STAR, MESSAGE, TIMER, LOCK, SETTINGS, FAVORITE,
    // Web / location
    GLOBE
}

data class SoundPadConfig(
    val label: String,
    val audioUri: String = "",
    val synthType: String = "BEEP"
)

fun defaultSoundboardPads() = listOf(
    SoundPadConfig("mario_jump",   synthType = "mario_jump"),
    SoundPadConfig("mario_coin",   synthType = "mario_coin"),
    SoundPadConfig("boom",         synthType = "boom"),
    SoundPadConfig("loud_fart",    synthType = "loud_fart"),
    SoundPadConfig("+",            synthType = ""),
    SoundPadConfig("+",            synthType = "")
)

data class ShortcutConfig(
    val packageName: String = "",
    val label: String = "",
    val isDefault: Boolean = false,
    val defaultIcon: DefaultShortcutIcon = DefaultShortcutIcon.NONE,
    // null = native app icon; non-null = override with this vector icon
    val customIconOverride: DefaultShortcutIcon? = null
)

data class AppSettings(
    val vehicleName: String = "MY CAR",
    val accentColor: Int = Color.White.toArgb(),
    val backgroundColor: Int = Color.Black.toArgb(),
    val fontColor: Int = Color.White.toArgb(),
    val wallpaperUri: String = "",
    val fontBold: Boolean = false,
    val textScale: Float = 1.3f,
    val uiScale: Float = 1.0f,
    // How much larger the sidebar's buttons are drawn (1.5 = 78 dp buttons instead of 52 dp)
    val sidebarScale: Float = 1.5f,
    val clockStyle: ClockStyle = ClockStyle.DIGITAL,
    // Clocks follow the time zone GPS says the car is in, not the head unit's own setting
    val timeZoneFromGps: Boolean = true,
    // A running trip skips the hours the head unit is switched off (parked overnight)
    val tripAutoPause: Boolean = true,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val appFont: AppFont = AppFont.JETBRAINS_MONO,
    // Which widgets are switched on (each still saved under its old show_* key; see WidgetType.storageKey)
    val visibleWidgets: Set<WidgetType> = WidgetType.defaultVisibleSet,
    val gridSize: GridSize = GridSize.DEFAULT,
    val shortcuts: List<ShortcutConfig> = defaultShortcuts(),
    val widgetLayout: List<WidgetConfig> = defaultWidgetLayout(),
    val carPlayPackage: String = "",
    val androidAutoPackage: String = "",
    // App the APP shortcut tile opens; empty = Zlink if installed, else the Android Auto app
    val appShortcutPackage: String = "",
    // App the EQ tile opens; empty = the head unit's equalizer, found by DefaultApps.equalizer
    val eqPackage: String = "",
    val useGradient: Boolean = false,
    val gradientEndColor: Int = Color.Black.toArgb(),
    val wallpaperDim: Float = 0.55f,
    val sidebarPosition: SidebarPosition = SidebarPosition.LEFT,
    val bottomBarShortcutsRight: Boolean = false,
    // Light theme by day, dark at night, from GPS position and the time (see SunriseSunset)
    val dayNightMode: DayNightMode = DayNightMode.AUTO,
    val showPip: Boolean = false,
    val pipAppPackage: String = "",
    // Head unit's radio app — mirrored & controlled via its MediaSession
    val radioPackage: String = "",
    val onboardingCompleted: Boolean = false,
    val compassOffset: Float = 0f,
    val soundboardPads: List<SoundPadConfig> = defaultSoundboardPads(),
    val vitalsAsBars: Boolean = false,
    val speedometerDigitalOnly: Boolean = false,
    val gradientDirection: GradientDirection = GradientDirection.DIAGONAL,
    val useCustomBackgroundColor: Boolean = false,
    // Color Engine: per-role overrides (ARGB), kept separately for night and day
    val nightColors: Map<ColorRole, Int> = emptyMap(),
    val dayColors: Map<ColorRole, Int> = emptyMap(),
)

fun defaultShortcuts() = listOf(
    ShortcutConfig(label = "Radio", isDefault = true, defaultIcon = DefaultShortcutIcon.RADIO),
    ShortcutConfig(label = "Camera", isDefault = true, defaultIcon = DefaultShortcutIcon.CAMERA),
    ShortcutConfig(label = "Music", isDefault = true, defaultIcon = DefaultShortcutIcon.MUSIC),
    ShortcutConfig(label = "Phone", isDefault = true, defaultIcon = DefaultShortcutIcon.PHONE)
)

fun AppSettings.colorOverrides(day: Boolean): Map<ColorRole, Int> = if (day) dayColors else nightColors

/** Sets ([argb] non-null) or clears one role's override for day or night mode. */
fun AppSettings.withColorOverride(day: Boolean, role: ColorRole, argb: Int?): AppSettings {
    val updated = colorOverrides(day).toMutableMap().apply { if (argb == null) remove(role) else put(role, argb) }
    return if (day) copy(dayColors = updated) else copy(nightColors = updated)
}

fun AppSettings.activeWidgetIds(): Set<String> = visibleWidgets.mapTo(mutableSetOf()) { it.id }

fun AppSettings.withWidgetVisible(type: WidgetType, visible: Boolean): AppSettings =
    copy(visibleWidgets = if (visible) visibleWidgets + type else visibleWidgets - type)

/** The rules for this settings' grid. */
val AppSettings.grid: WidgetGrid get() = WidgetGrid(gridSize)

/**
 * Changes the grid size and fits the layout to it. Widgets that no longer have room are switched off (their saved
 * position stays, so they come back from the widget library if the grid grows again).
 */
fun AppSettings.withGridSize(size: GridSize): AppSettings {
    val fit = WidgetGrid(size).fit(widgetLayout, activeWidgetIds())
    return copy(
        gridSize = size,
        widgetLayout = fit.layout,
        visibleWidgets = visibleWidgets.filterTo(mutableSetOf()) { it.id !in fit.overflow },
    )
}
