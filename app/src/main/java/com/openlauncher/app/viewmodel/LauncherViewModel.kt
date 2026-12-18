package com.openlauncher.app.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openlauncher.app.data.AppSettings
import com.openlauncher.app.data.DayNightMode
import com.openlauncher.app.data.DefaultShortcutIcon
import com.openlauncher.app.data.SettingsRepository
import com.openlauncher.app.data.ShortcutConfig
import com.openlauncher.app.data.SoundPadConfig
import com.openlauncher.app.data.activeWidgetIds
import com.openlauncher.app.data.grid
import com.openlauncher.app.data.WidgetType
import com.openlauncher.app.data.chooseShortcutApp
import com.openlauncher.app.data.DefaultApps
import com.openlauncher.app.data.InstalledApp
import com.openlauncher.app.data.withWidgetVisible
import com.openlauncher.app.data.defaultShortcuts
import com.openlauncher.app.util.SunriseSunset
import com.openlauncher.app.model.AppInfo
import com.openlauncher.app.model.EqualizerTarget
import com.openlauncher.app.model.NavDestination
import com.openlauncher.app.model.NowPlayingState
import com.openlauncher.app.model.WeatherState
import com.openlauncher.app.model.HardwareRadioState
import com.openlauncher.app.service.MediaListenerService
import com.openlauncher.app.trip.SimulatedDrive
import com.openlauncher.app.util.LocationCompassManager
import com.openlauncher.app.util.LocationData
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    private val locationMgr  = LocationCompassManager(application)

    // ── Settings ──────────────────────────────────────────────────────────────
    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .onEach { _settingsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun updateSettings(block: AppSettings.() -> AppSettings) {
        viewModelScope.launch { settingsRepo.updateSettings { it.block() } }
    }

    fun resetSettings() {
        viewModelScope.launch { settingsRepo.resetToDefaults() }
    }

    // ── Navigation ────────────────────────────────────────────────────────────
    private val _nav = MutableStateFlow(NavDestination.HOME)
    val nav: StateFlow<NavDestination> = _nav

    fun navigate(dest: NavDestination) { _nav.value = dest }

    // ── Shortcut picker ───────────────────────────────────────────────────────
    private val _shortcutPickerSlot = MutableStateFlow<Int?>(null)
    val shortcutPickerSlot: StateFlow<Int?> = _shortcutPickerSlot

    fun startShortcutPicker(slot: Int) {
        _shortcutPickerSlot.value = slot
        _nav.value = NavDestination.APP_LIBRARY
    }

    /**
     * Opens a sidebar button. Assigned: its app. A default button (Radio, Music, Phone, Camera, Navigation) not
     * assigned yet: the head unit's app for it, found by [DefaultApps]. Nothing found, or an empty slot: the app picker.
     */
    fun openShortcut(slot: Int) {
        val shortcut = settings.value.shortcuts.getOrNull(slot) ?: return
        if (shortcut.packageName.isNotEmpty()) { launchApp(shortcut.packageName); return }
        val kind = shortcut.defaultIcon
        if (!shortcut.isDefault || !DefaultApps.supports(kind)) { startShortcutPicker(slot); return }
        val pm = getApplication<Application>().packageManager
        val installed = _apps.value.map { InstalledApp(it.packageName, it.appName, it.isSystemApp) }
        val preferred = if (kind == DefaultShortcutIcon.RADIO) settings.value.radioPackage else ""
        val pkg = DefaultApps.candidates(kind, installed, preferred).firstOrNull { p ->
            pm.getLaunchIntentForPackage(p) != null ||
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).setPackage(p), 0).isNotEmpty()
        }
        when {
            pkg == null -> startShortcutPicker(slot)
            // The MCU radio also needs its tuner started, which the radio controller does
            kind == DefaultShortcutIcon.RADIO && pkg.startsWith("com.szchoiceway") -> radio.launch()
            else -> launchApp(pkg)
        }
    }

    fun assignShortcut(slot: Int, app: AppInfo) {
        updateSettings {
            copy(shortcuts = shortcuts.toMutableList().also { list ->
                while (list.size <= slot) list.add(ShortcutConfig())
                list[slot] = ShortcutConfig(packageName = app.packageName, label = app.appName)
            })
        }
        _shortcutPickerSlot.value = null
        _nav.value = NavDestination.HOME
    }

    fun removeShortcut(slot: Int) {
        updateSettings {
            copy(shortcuts = shortcuts.toMutableList().also { list ->
                if (slot in list.indices) {
                    list[slot] = defaultShortcuts().getOrNull(slot) ?: ShortcutConfig()
                }
            })
        }
    }

    fun reorderShortcut(from: Int, to: Int) {
        updateSettings {
            copy(shortcuts = shortcuts.toMutableList().also { list ->
                val item = list.removeAt(from)
                list.add(to.coerceIn(0, list.size), item)
            })
        }
    }

    fun setShortcutIcon(slot: Int, icon: DefaultShortcutIcon?) {
        updateSettings {
            copy(shortcuts = shortcuts.toMutableList().also { list ->
                if (slot in list.indices) list[slot] = list[slot].copy(customIconOverride = icon)
            })
        }
    }

    fun cancelShortcutPicker() {
        _shortcutPickerSlot.value = null
    }

    // ── CarPlay / Android Auto picker ─────────────────────────────────────────
    enum class AppPickerTarget { CARPLAY, ANDROID_AUTO, PIP, RADIO, APP_SHORTCUT, EQUALIZER }

    private val _appPickerTarget = MutableStateFlow<AppPickerTarget?>(null)
    val carPlayPickerActive: StateFlow<Boolean> = MutableStateFlow(false) // kept for compat
    val appPickerTarget: StateFlow<AppPickerTarget?> = _appPickerTarget

    fun startCarPlayPicker() {
        _appPickerTarget.value = AppPickerTarget.CARPLAY
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun startAndroidAutoPicker() {
        _appPickerTarget.value = AppPickerTarget.ANDROID_AUTO
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun startPipPicker() {
        _appPickerTarget.value = AppPickerTarget.PIP
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun startAppShortcutPicker() {
        _appPickerTarget.value = AppPickerTarget.APP_SHORTCUT
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun startEqualizerPicker() {
        _appPickerTarget.value = AppPickerTarget.EQUALIZER
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun startRadioPicker() {
        _appPickerTarget.value = AppPickerTarget.RADIO
        _nav.value = NavDestination.APP_LIBRARY
    }

    fun assignPickerApp(app: AppInfo) {
        when (_appPickerTarget.value) {
            AppPickerTarget.CARPLAY      -> updateSettings { copy(carPlayPackage = app.packageName) }
            AppPickerTarget.ANDROID_AUTO -> updateSettings { copy(androidAutoPackage = app.packageName) }
            AppPickerTarget.PIP          -> updateSettings { copy(pipAppPackage = app.packageName) }
            AppPickerTarget.RADIO        -> updateSettings { copy(radioPackage = app.packageName) }
            AppPickerTarget.APP_SHORTCUT -> updateSettings { copy(appShortcutPackage = app.packageName) }
            AppPickerTarget.EQUALIZER    -> updateSettings { copy(eqPackage = app.packageName) }
            null -> {}
        }
        _appPickerTarget.value = null
        _nav.value = NavDestination.HOME
    }

    fun clearCarPlayApp()      { updateSettings { copy(carPlayPackage = "") } }
    fun clearAndroidAutoApp()  { updateSettings { copy(androidAutoPackage = "") } }
    fun clearPipApp()          { updateSettings { copy(pipAppPackage = "") } }
    fun clearRadioApp()        { updateSettings { copy(radioPackage = "") } }

    fun updateWidgetConfig(id: String, spanX: Int, spanY: Int) {
        updateSettings { copy(widgetLayout = grid.resize(widgetLayout, activeWidgetIds(), id, spanX, spanY)) }
    }

    fun moveWidgetConfig(id: String, gridX: Int, gridY: Int) {
        updateSettings { copy(widgetLayout = grid.move(widgetLayout, activeWidgetIds(), id, gridX, gridY)) }
    }

    fun addWidget(id: String) {
        val type = WidgetType.fromId(id) ?: return
        updateSettings {
            val layout = grid.add(widgetLayout, activeWidgetIds(), id) ?: return@updateSettings this
            withWidgetVisible(type, true).copy(widgetLayout = layout)
        }
    }

    fun removeWidget(id: String) {
        val type = WidgetType.fromId(id) ?: return
        updateSettings { withWidgetVisible(type, false) }
    }

    fun updateSoundboardPad(index: Int, pad: SoundPadConfig) {
        updateSettings {
            // Persisted lists from older versions may be shorter than the 6 pads
            // the widget displays — pad before assigning to avoid IndexOutOfBounds
            val padded = soundboardPads.toMutableList()
            while (padded.size <= index) padded.add(SoundPadConfig("+", synthType = ""))
            padded[index] = pad
            copy(soundboardPads = padded)
        }
    }

    fun cancelCarPlayPicker() {
        _appPickerTarget.value = null
    }

    // ── Rearrange mode ────────────────────────────────────────────────────────
    private val _rearrangeMode = MutableStateFlow(false)
    val rearrangeMode: StateFlow<Boolean> = _rearrangeMode

    fun toggleRearrangeMode() { _rearrangeMode.value = !_rearrangeMode.value }
    fun exitRearrangeMode()   { _rearrangeMode.value = false }

    // ── Installed apps ────────────────────────────────────────────────────────
    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps

    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading

    fun loadInstalledApps() {
        if (_appsLoading.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _appsLoading.value = true
            val pm = getApplication<Application>().packageManager

            // Use getInstalledApplications — same source Android Settings uses,
            // catches apps with no launcher/ACTION_MAIN activity (e.g. CarPlay companions)
            _apps.value = pm.getInstalledApplications(0)
                .mapNotNull { appInfo ->
                    try {
                        val label = pm.getApplicationLabel(appInfo).toString()
                        if (label.isBlank()) return@mapNotNull null
                        AppInfo(
                            packageName = appInfo.packageName,
                            appName     = label,
                            icon        = pm.getApplicationIcon(appInfo),
                            isSystemApp = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        )
                    } catch (_: Exception) { null }
                }
                .distinctBy { it.packageName }
                .sortedBy { it.appName }
            _appsLoading.value = false
        }
    }

    /** The app the APP shortcut tile opens (see [chooseShortcutApp]), or null when none is chosen or found. */
    val appShortcut: StateFlow<AppInfo?> = combine(settings, apps) { s, list ->
        chooseShortcutApp(s.appShortcutPackage, s.androidAutoPackage, list.map { it.packageName to it.appName })
            ?.let { pkg -> list.firstOrNull { it.packageName == pkg } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * What the EQ tile opens: the app picked for it, else the head unit's equalizer app ([DefaultApps.equalizer]),
     * else Android's own equalizer screen if the unit has one; null when there is none of these.
     */
    val equalizer: StateFlow<EqualizerTarget?> = combine(settings, apps) { s, list ->
        val installed = list.map { InstalledApp(it.packageName, it.appName, it.isSystemApp) }
        DefaultApps.equalizer(installed, s.eqPackage).firstOrNull()
            ?.let { pkg -> list.firstOrNull { it.packageName == pkg } }
            ?.let { EqualizerTarget(it, it.appName) }
            ?: if (systemEqualizerIntent().resolveActivity(getApplication<Application>().packageManager) != null)
                EqualizerTarget(null, "Android equalizer") else null
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun openEqualizer() {
        val target = equalizer.value
        when {
            target == null -> startEqualizerPicker()
            target.app != null -> launchApp(target.app.packageName)
            else -> runCatching {
                getApplication<Application>().startActivity(systemEqualizerIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { startEqualizerPicker() }
        }
    }

    /** Android's standard "show the equalizer" screen, for the whole system's music (session 0). */
    private fun systemEqualizerIntent() = Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
        .putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, getApplication<Application>().packageName)
        .putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, 0)
        .putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)

    fun launchApp(packageName: String) {
        val app = getApplication<Application>()
        val pm  = app.packageManager
        // Try standard launch intent first; fall back to first ACTION_MAIN activity in package
        val intent = pm.getLaunchIntentForPackage(packageName)
            ?: pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).setPackage(packageName), 0
            ).firstOrNull()?.activityInfo?.let { ai ->
                Intent(Intent.ACTION_MAIN).apply {
                    setClassName(ai.packageName, ai.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        intent?.let { app.startActivity(it) }
    }

    // ── Now Playing ───────────────────────────────────────────────────────────
    val nowPlaying: StateFlow<NowPlayingState?> = MediaListenerService.nowPlaying
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun playPause() { nowPlaying.value?.controller?.also { ctrl ->
        val state = ctrl.playbackState?.state
        if (state == android.media.session.PlaybackState.STATE_PLAYING)
            ctrl.transportControls?.pause()
        else
            ctrl.transportControls?.play()
    }}

    fun skipNext() { nowPlaying.value?.controller?.transportControls?.skipToNext() }
    fun skipPrev() { nowPlaying.value?.controller?.transportControls?.skipToPrevious() }

    // ── Location & Compass ────────────────────────────────────────────────────
    val location: StateFlow<LocationData?> = locationMgr.location
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val compassBearing: StateFlow<Float> = locationMgr.bearing
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0f)

    // Re-evaluated every minute: a parked car produces no location updates
    // (minDistance filters), so AUTO mode must also flip on time alone.
    private val minuteTicker = flow { while (true) { emit(Unit); delay(60_000L) } }

    val isDayMode: StateFlow<Boolean> = combine(settings, locationMgr.location, minuteTicker) { s, loc, _ ->
        when (s.dayNightMode) {
            DayNightMode.DARK   -> false
            DayNightMode.LIGHT  -> true
            DayNightMode.AUTO   -> if (loc != null) SunriseSunset.isDay(loc.latitude, loc.longitude) else false
            DayNightMode.SYSTEM -> false // placeholder — overridden in MainActivity via isSystemInDarkTheme()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun startLocationUpdates() = locationMgr.start()
    fun stopLocationUpdates()  = locationMgr.stop()

    // ── Simulated drive (developer option) ────────────────────────────────────
    val simulatingDrive: StateFlow<Boolean> = SimulatedDrive.running

    /** Plays [SimulatedDrive] from the current position (or a default one when there has been no fix). */
    fun startSimulatedDrive() {
        val here = locationMgr.location.value
        SimulatedDrive.start(here?.latitude ?: 38.4496, here?.longitude ?: -78.8689)
    }

    fun stopSimulatedDrive() = SimulatedDrive.stop()

    private fun followSimulatedDrive() {
        viewModelScope.launch { SimulatedDrive.running.collect { locationMgr.simulating = it } }
        viewModelScope.launch {
            SimulatedDrive.fixes.collect { locationMgr.feedSimulated(it.lat, it.lon, it.speedMps, it.accuracyM) }
        }
    }

    /** Hands the trip its "skip the time the unit is off" setting, once the saved settings have loaded. */
    private fun followTripSettings() {
        viewModelScope.launch {
            settingsRepo.settingsFlow.map { it.tripAutoPause }.distinctUntilChanged()
                .collect { com.openlauncher.app.trip.TripStore.setAutoPause(it) }
        }
    }

    // ── Weather ───────────────────────────────────────────────────────────────
    // Declared after minuteTicker: properties initialise in order.
    // Fetches only while the weather widget is switched on: no data use for a widget that isn't shown
    private val weatherController = WeatherController(application, viewModelScope, locationMgr.location, minuteTicker) {
        WidgetType.WEATHER in settings.value.visibleWidgets
    }
    val weather: StateFlow<WeatherState?> = weatherController.weather
    val weatherError: StateFlow<String?> = weatherController.error

    fun fetchWeather(lat: Double, lon: Double, @Suppress("UNUSED_PARAMETER") metric: Boolean) =
        weatherController.fetch(lat, lon)

    // ── Time zone from GPS ────────────────────────────────────────────────────
    private val timeZoneController = TimeZoneController(
        application, viewModelScope, locationMgr.location, settings.map { it.timeZoneFromGps }
    )
    /** The zone GPS says the car is in, or null before the first fix. */
    val gpsTimeZone: StateFlow<String?> = timeZoneController.zone

    // ── Connectivity ──────────────────────────────────────────────────────────
    private val _isWifi = MutableStateFlow(false)
    private val _isData = MutableStateFlow(false)
    val isWifi: StateFlow<Boolean> = _isWifi
    val isData: StateFlow<Boolean> = _isData

    fun refreshMedia() {
        MediaListenerService.requestRefresh()
    }

    // ── Radio ─────────────────────────────────────────────────────────────────
    private val radio = RadioController(
        app = application,
        scope = viewModelScope,
        nowPlaying = nowPlaying,
        assignedPackage = { settings.value.radioPackage },
        assignmentChanges = settings
    )
    val hardwareRadio: StateFlow<HardwareRadioState?> = radio.state

    fun radioTune(band: String, freqMhz: Float) = radio.tune(band, freqMhz)
    fun radioSeekUp()   = radio.seekUp()
    fun radioSeekDown() = radio.seekDown()
    fun radioCycleFm()  = radio.cycleFm()
    fun radioSwitchAm() = radio.switchAm()
    fun radioStart()    = radio.mcuStart()
    fun radioStop()     = radio.mcuStop()
    fun stopHardwareRadioApp()   = radio.stop()
    fun launchHardwareRadioApp() = radio.launch()

    fun refreshConnectivity() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            _isWifi.value = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            _isData.value = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        } else {
            // activeNetwork requires API 23 — legacy path for Android 5.x head units
            @Suppress("DEPRECATION")
            val info = cm.activeNetworkInfo
            @Suppress("DEPRECATION")
            val connected = info?.isConnected == true
            @Suppress("DEPRECATION")
            val type = info?.type
            _isWifi.value = connected && type == ConnectivityManager.TYPE_WIFI
            _isData.value = connected && type == ConnectivityManager.TYPE_MOBILE
        }
    }

    override fun onCleared() {
        super.onCleared()
        locationMgr.stop()
        radio.release()
    }

    init {
        loadInstalledApps()
        refreshConnectivity()
        radio.start()
        weatherController.start()
        timeZoneController.start()
        followSimulatedDrive()
        followTripSettings()
    }
}
