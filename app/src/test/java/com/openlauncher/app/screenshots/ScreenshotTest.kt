package com.openlauncher.app.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.openlauncher.app.data.AppSettings
import com.openlauncher.app.data.ClockStyle
import com.openlauncher.app.data.defaultSoundboardPads
import com.openlauncher.app.data.GridSize
import com.openlauncher.app.data.WidgetConfig
import com.openlauncher.app.data.WidgetType
import com.openlauncher.app.model.NavDestination
import com.openlauncher.app.ui.components.Sidebar
import com.openlauncher.app.ui.screen.HomeScreen
import com.openlauncher.app.model.NowPlayingState
import com.openlauncher.app.model.WeatherState
import com.openlauncher.app.ui.screen.SettingsScreen
import com.openlauncher.app.ui.screen.OnboardingScreen
import com.openlauncher.app.ui.theme.AccentBlue
import com.openlauncher.app.ui.theme.OpenLauncherTheme
import com.openlauncher.app.ui.widget.AltimeterWidget
import com.openlauncher.app.ui.widget.ClockWidget
import com.openlauncher.app.ui.widget.NowPlayingWidget
import com.openlauncher.app.ui.widget.SoundboardWidget
import com.openlauncher.app.ui.widget.SpeedometerWidget
import com.openlauncher.app.ui.widget.TelemetryWidget
import com.openlauncher.app.ui.widget.TripTrackerWidget
import com.openlauncher.app.ui.widget.VitalsWidget
import com.openlauncher.app.ui.widget.WeatherWidget
import com.openlauncher.app.util.LocationData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders widgets and screens to PNGs (no device needed), so visual changes can be checked from CI.
 *
 * Not part of the normal test run: run with `./gradlew :app:testDebugUnitTest -Pscreenshots`. Images are written to
 * app/build/screenshots/; CI attaches them to the sideload release. They are previews, not pixel-diff assertions.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
abstract class ScreenshotTest {

    /** A compose rule allows one setContent per test, so night and day are two subclasses running the same tests. */
    protected abstract val isDayMode: Boolean


    @get:Rule val compose = createComposeRule()

    private val accent = AccentBlue
    private val moving = LocationData(latitude = 40.0, longitude = -105.0, altitude = 1600.0, accuracy = 5f, speedMps = 26.8f)

    /** One 1x1 cell of the default 3x2 grid on a 1280x720 screen, roughly. */
    private val cellW = 420.dp
    private val cellH = 310.dp

    @Test fun clock() = shootEach("clock", cellW, cellH) { day ->
        ClockWidget(style = ClockStyle.DIGITAL, accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun weather() = shootEach("weather", cellW, cellH) { day ->
        WeatherWidget(
            state = WeatherState(18.4, 2, 12.0, isDay = true, fetchedAtMs = System.currentTimeMillis() - 2 * 3_600_000L),
            accent = accent, metric = false, isDayMode = day, modifier = Modifier.fillMaxSize()
        )
    }

    /** Stands in for Zlink's icon: Robolectric has no installed apps. */
    private val zlink = com.openlauncher.app.model.AppInfo(
        "com.zjinnova.zlink", "Zlink",
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(0xFF2E7D32.toInt())
        }
    )

    @Test fun appShortcut() = shootEach("app_shortcut", cellW, cellH) { _ ->
        com.openlauncher.app.ui.widget.AppShortcutWidget(
            app = zlink, accent = accent, isEditing = false, onLaunch = {}, onChoose = {}, modifier = Modifier.fillMaxSize()
        )
    }

    private val vendorEq = com.openlauncher.app.model.EqualizerTarget(zlink.copy(packageName = "com.vendor.eq", appName = "EQ"), "EQ")

    @Test fun equalizer() = shootEach("equalizer", cellW, cellH) { _ ->
        com.openlauncher.app.ui.widget.EqualizerWidget(
            target = vendorEq, accent = accent, isEditing = false, onOpen = {}, onChoose = {}, modifier = Modifier.fillMaxSize()
        )
    }

    @Test fun equalizerUnset() = shootEach("equalizer_unset", cellW, cellH) { _ ->
        com.openlauncher.app.ui.widget.EqualizerWidget(
            target = null, accent = accent, isEditing = false, onOpen = {}, onChoose = {}, modifier = Modifier.fillMaxSize()
        )
    }

    @Test fun appShortcutUnset() = shootEach("app_shortcut_unset", cellW, cellH) { _ ->
        com.openlauncher.app.ui.widget.AppShortcutWidget(
            app = null, accent = accent, isEditing = false, onLaunch = {}, onChoose = {}, modifier = Modifier.fillMaxSize()
        )
    }

    @Composable private fun NowPlaying(state: NowPlayingState?, radio: com.openlauncher.app.model.HardwareRadioState?, day: Boolean) =
        com.openlauncher.app.ui.widget.NowPlayingWidget(
            state = state, accent = accent, carPlayPackage = "", androidAutoPackage = "",
            onPlayPause = {}, onNext = {}, onPrev = {}, onLaunchCarPlay = {}, onLaunchAndroidAuto = {}, onTapToOpenApp = {},
            modifier = Modifier.fillMaxSize(), isDayMode = day, hardwareRadio = radio
        )

    /** The Now Playing tile at its default 2x1 size on a 9-inch (1024x600) screen. */
    private val npW = 600.dp
    private val npH = 265.dp

    @Test fun nowPlaying9inch() = shootEach("now_playing_9in", npW, npH) { day ->
        NowPlaying(NowPlayingState("Night Drive", "Open Road", albumArt = null, isPlaying = true, controller = null), null, day)
    }

    @Test fun radioTunable() = shootEach("radio_mcu", npW, npH) { day ->
        NowPlaying(null, com.openlauncher.app.model.HardwareRadioState("FM1", "98.10", "WXYZ", canTune = true), day)
    }

    @Test fun radioSession() = shootEach("radio_session", npW, npH) { day ->
        NowPlaying(null, com.openlauncher.app.model.HardwareRadioState("FM", "101.9", "Classic Rock"), day)
    }

    /** Nothing playing and no notification access (the test device has none): the tile asks for it. */
    @Test fun nowPlayingNoAccess() = shootEach("now_playing_no_access", npW, npH) { day -> NowPlaying(null, null, day) }

    @Test fun speedometer() = shootEach("speedometer", cellW, cellH) { day ->
        SpeedometerWidget(location = moving, isMetric = false, accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun compass() = shootEach("compass", cellW, cellH * 2) { day ->
        TelemetryWidget(location = moving, bearing = 52f, accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun altimeter() = shootEach("altimeter", cellW, cellH) { day ->
        AltimeterWidget(location = moving, isMetric = false, accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun vitals() = shootEach("vitals", cellW, cellH) { day ->
        VitalsWidget(accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun tripTracker() = shootEach("trip_tracker", cellW * 2, cellH) { day ->
        TripTrackerWidget(location = moving, isMetric = false, accent = accent, isDayMode = day, modifier = Modifier.fillMaxSize())
    }

    @Test fun soundboard() = shootEach("soundboard", cellW, cellH) { day ->
        SoundboardWidget(pads = defaultSoundboardPads(), accent = accent, isDayMode = day, onUpdatePad = { _, _ -> }, modifier = Modifier.fillMaxSize())
    }

    @Test fun nowPlaying() = shootEach("now_playing", cellW * 2, cellH) { day ->
        NowPlayingWidget(
            state = NowPlayingState("Night Drive", "Open Road", albumArt = null, isPlaying = true, controller = null),
            accent = accent, carPlayPackage = "", androidAutoPackage = "",
            onPlayPause = {}, onNext = {}, onPrev = {}, onLaunchCarPlay = {}, onLaunchAndroidAuto = {}, onTapToOpenApp = {},
            isDayMode = day, modifier = Modifier.fillMaxSize()
        )
    }

    @Test fun home() = shootEach("home", 1280.dp, 720.dp) { day -> Home(AppSettings(), day) }

    /** A 9-inch 1024x600 head unit at the default text scale, and at a larger one. */
    @Test fun home9inch() = shootEach("home_9in", 1024.dp, 600.dp) { day -> Home(AppSettings(), day) }

    @Test fun home9inchLargeText() = shootEach("home_9in_text160", 1024.dp, 600.dp, textScale = 1.6f) { day ->
        Home(AppSettings(textScale = 1.6f), day)
    }

    @Test fun settings9inch() = shootEach("settings_9in", 960.dp, 600.dp) { _ ->
        SettingsScreen(settings = AppSettings(), accent = accent, onUpdate = {}, onReset = {}, modifier = Modifier.fillMaxSize())
    }

    @Test fun homeWide5x2() = shootEach("home_5x2", 1280.dp, 720.dp) { day ->
        val settings = AppSettings(
            gridSize = GridSize(5, 2),
            visibleWidgets = setOf(WidgetType.CLOCK, WidgetType.APP_SHORTCUT, WidgetType.NOW_PLAYING, WidgetType.TELEMETRY,
                WidgetType.SPEEDOMETER, WidgetType.TRIP_TRACKER),
            widgetLayout = listOf(
                WidgetConfig("CLOCK", 0, 0), WidgetConfig("APP_SHORTCUT", 1, 0), WidgetConfig("TELEMETRY", 4, 0, spanY = 2),
                WidgetConfig("SPEEDOMETER", 0, 1), WidgetConfig("NOW_PLAYING", 1, 1, spanX = 3),
                WidgetConfig("TRIP_TRACKER", 2, 0, spanX = 2),
            ),
        )
        Home(settings, day)
    }

    /** The home screen as MainActivity lays it out with the sidebar on the left. */
    @Composable private fun Home(settings: AppSettings, day: Boolean) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(
                currentDest = NavDestination.HOME, settings = settings, installedIconFor = { null },
                onNavigate = {}, onShortcutClick = {}, onShortcutLongPress = {}, onShortcutRemove = {},
                onShortcutSetIcon = { _, _ -> }, onReorder = { _, _ -> }
            )
            VerticalDivider(Modifier.fillMaxHeight(), color = if (day) Color(0xFFCCCCCC) else Color(0xFF1A1A1A))
            HomeScreen(
                settings = settings,
                weather = WeatherState(18.4, 2, 12.0, isDay = true, fetchedAtMs = System.currentTimeMillis()),
                nowPlaying = NowPlayingState("Night Drive", "Open Road", albumArt = null, isPlaying = true, controller = null),
                location = moving, bearing = 52f, isWifi = false, isData = false, isDayMode = day,
                onPlayPause = {}, onNext = {}, onPrev = {}, onLaunchCarPlay = {}, onLaunchAndroidAuto = {},
                onAssignCarPlay = {}, onAssignAndroidAuto = {}, onClearCarPlay = {}, onClearAndroidAuto = {},
                onAssignPip = {}, onClearPip = {}, onLaunchPip = {}, onTapNowPlaying = {},
                onUpdateWidget = { _, _, _ -> }, onMoveWidget = { _, _, _ -> }, onAddWidget = {}, onRemoveWidget = {},
                onSetClockStyle = {}, appShortcut = zlink, equalizer = vendorEq, modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
    }

    @Test fun onboarding() = shootEach("onboarding", 1280.dp, 720.dp) { _ -> OnboardingScreen(accent = accent, onComplete = {}) }

    @Test fun settings() = shootEach("settings", 900.dp, 720.dp) { _ ->
        SettingsScreen(settings = AppSettings(), accent = accent, onUpdate = {}, onReset = {}, modifier = Modifier.fillMaxSize())
    }

    private fun shootEach(
        name: String, width: Dp, height: Dp, textScale: Float = AppSettings().textScale, content: @Composable (isDayMode: Boolean) -> Unit,
    ) {
        compose.mainClock.autoAdvance = false // widgets run clock loops; never wait for them to go idle
        compose.setContent {
            // Text Scale works through the font scale, as in MainActivity
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, base.fontScale * textScale)) {
            OpenLauncherTheme(accent = accent, isDayMode = isDayMode) {
                Box(
                    Modifier.size(width, height)
                        .background(if (isDayMode) Color(0xFFEEEEEE) else Color.Black)
                        .testTag("shot")
                ) { content(isDayMode) }
            }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("shot")
            .captureRoboImage("build/screenshots/${name}_${if (isDayMode) "day" else "night"}.png")
    }
}

class NightScreenshotTest : ScreenshotTest() { override val isDayMode = false }
class DayScreenshotTest : ScreenshotTest() { override val isDayMode = true }
