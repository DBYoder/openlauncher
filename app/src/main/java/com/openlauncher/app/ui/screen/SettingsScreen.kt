package com.openlauncher.app.ui.screen

import com.openlauncher.app.ui.theme.LauncherTheme
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.input.pointer.pointerInput
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openlauncher.app.data.AppFont
import com.openlauncher.app.data.AppSettings
import com.openlauncher.app.data.DayNightMode
import com.openlauncher.app.data.SidebarPosition
import com.openlauncher.app.data.ShortcutConfig
import com.openlauncher.app.data.GradientDirection
import com.openlauncher.app.data.UnitSystem
import com.openlauncher.app.data.GridSize
import com.openlauncher.app.data.withGridSize
import com.openlauncher.app.data.ColorRole
import com.openlauncher.app.data.ThemeJson
import com.openlauncher.app.data.SettingsBackup
import com.openlauncher.app.data.SettingsRepository
import com.openlauncher.app.util.appVersionName
import com.openlauncher.app.util.CrashLog
import com.openlauncher.app.OpenLauncherApp
import com.openlauncher.app.data.colorOverrides
import com.openlauncher.app.data.withColorOverride
import androidx.compose.ui.graphics.compositeOver
import com.openlauncher.app.ui.theme.LocalDayMode
import com.openlauncher.app.util.SunriseSunset
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.openlauncher.app.trip.Gpx
import com.openlauncher.app.trip.TripStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import com.openlauncher.app.ui.components.ColorPickerDialog
import com.openlauncher.app.ui.components.ConfirmDialog

// Resolved at call site via LocalDayMode — see SettingsDivider / SettingsSection

@Composable
fun SettingsScreen(
    settings: AppSettings,
    accent: Color,
    onUpdate: (AppSettings.() -> AppSettings) -> Unit,
    onReset: () -> Unit,
    simulatingDrive: Boolean = false,
    onSimulatedDrive: (Boolean) -> Unit = {},
    gpsTimeZone: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showResetDialog       by remember { mutableStateOf(false) }
    var showAccentPicker      by remember { mutableStateOf(false) }
    var showBgPicker          by remember { mutableStateOf(false) }
    var showGradientEndPicker by remember { mutableStateOf(false) }
    var showFontColorPicker   by remember { mutableStateOf(false) }
    var showColorRoles        by remember { mutableStateOf(false) }
    var editingRole           by remember { mutableStateOf<ColorRole?>(null) }
    var showCrashLog          by remember { mutableStateOf(false) }
    var crashLogVersion       by remember { mutableStateOf(0) }
    // Developer options stay hidden until the version line is tapped 7 times (like Android's build number)
    var versionTaps           by remember { mutableStateOf(0) }
    val showDeveloper = versionTaps >= 7 || simulatingDrive

    val scope = rememberCoroutineScope()
    var pendingGpx by remember { mutableStateOf<String?>(null) }
    val gpxExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        val gpx = pendingGpx
        pendingGpx = null
        if (uri == null || gpx == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(gpx.toByteArray()) } }.isSuccess
            }
            Toast.makeText(context, if (ok) "Trip saved" else "Couldn't save the trip", Toast.LENGTH_SHORT).show()
        }
    }
    val settingsRepo = remember { SettingsRepository(context) }
    var pendingRestore by remember { mutableStateOf<Map<String, Any>?>(null) }
    val backupExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = settingsRepo.exportBackup(context.appVersionName())
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
                }.isSuccess
            }
            Toast.makeText(context, if (ok) "Settings backed up" else "Couldn't save the backup", Toast.LENGTH_SHORT).show()
        }
    }
    val backupImporter = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        val bytes = input.readNBytesCompat(2 * 1024 * 1024 + 1)
                        if (bytes.size > 2 * 1024 * 1024) null else SettingsBackup.decode(bytes.decodeToString())
                    }
                }.getOrNull()
            }
            when (result) {
                is SettingsBackup.Result.Loaded -> pendingRestore = result.values
                is SettingsBackup.Result.Rejected -> Toast.makeText(context, result.reason, Toast.LENGTH_SHORT).show()
                null -> Toast.makeText(context, "Couldn't read that file", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val themeExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(ThemeJson.export(settings).toByteArray()) }
        }.isSuccess
        Toast.makeText(context, if (ok) "Theme saved" else "Couldn't save the theme", Toast.LENGTH_SHORT).show()
    }
    val themeImporter = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                // A theme is a couple of KB; refuse anything large rather than reading it all
                val bytes = input.readNBytesCompat(256 * 1024 + 1)
                if (bytes.size > 256 * 1024) null else bytes.decodeToString()
            }
        }.getOrNull()
        val message = when (val result = text?.let { ThemeJson.import(it, settings) }) {
            is ThemeJson.Result.Loaded -> {
                onUpdate { (ThemeJson.import(text, this) as? ThemeJson.Result.Loaded)?.settings ?: this }
                "Loaded theme: ${result.name}"
            }
            is ThemeJson.Result.Rejected -> result.reason
            null -> "Couldn't read that file"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // OpenDocument (not GetContent): only SAF document URIs carry a persistable
    // grant, so this is what actually keeps the wallpaper readable after reboot
    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onUpdate { copy(wallpaperUri = it.toString()) }
        }
    }

    val isDayMode = LocalDayMode.current
    val screenBg  = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ── Title ────────────────────────────────────────────────────────────
        Text(
            text          = "SETTINGS",
            style         = MaterialTheme.typography.titleLarge,
            color         = if (isDayMode) Color(0xFF111111) else accent,
            letterSpacing = 3.sp,
            fontSize      = 14.sp
        )

        Spacer(Modifier.height(4.dp))

        // ── Permissions ──────────────────────────────────────────────────────
        SettingsSection("Permissions") {
            val isMediaConnected by com.openlauncher.app.service.MediaListenerService.isConnected.collectAsState()

            // Bumped on ON_RESUME so statuses refresh when the user returns from
            // system settings (recomposition alone doesn't re-run these checks)
            var permissionRefresh by remember { mutableIntStateOf(0) }
            val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permissionRefresh++
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // canDrawOverlays requires API 23 — on Android 5.x the permission
            // model doesn't exist, so treat it as granted
            val canDrawOverlays = remember(permissionRefresh) {
                android.os.Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)
            }
            val hasLocation = remember(permissionRefresh) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.ACCESS_FINE_LOCATION
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            val isDefaultLauncher = remember(permissionRefresh) {
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                context.packageManager.resolveActivity(
                    home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
                )?.activityInfo?.packageName == context.packageName
            }

            val homeRoleLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { permissionRefresh++ }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { permissionRefresh++ }

            SettingsButton(
                label    = "Set as Default Launcher",
                sublabel = if (isDefaultLauncher) "Active — Open Launcher is the home app"
                           else "Required so the head unit boots into Open Launcher",
                icon     = Icons.Default.Home,
                accent   = if (isDefaultLauncher) accent else Color(0xFF993333),
                onClick  = {
                    // Preferred: the system home-role dialog (API 29+). Vendor ROMs
                    // sometimes ship without it, so fall through to the home-settings
                    // screen, then the default-apps screen.
                    var launched = false
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        val rm = context.getSystemService(android.app.role.RoleManager::class.java)
                        if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) &&
                            !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
                        ) {
                            launched = runCatching {
                                homeRoleLauncher.launch(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME))
                            }.isSuccess
                        }
                    }
                    if (!launched) {
                        launched = runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess
                    }
                    if (!launched) {
                        runCatching {
                            context.startActivity(
                                Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsButton(
                label    = "Notification Access",
                sublabel = if (isMediaConnected) "Granted — media controls active" else "Required for Now Playing widget",
                icon     = if (isMediaConnected) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                accent   = if (isMediaConnected) accent else Color(0xFF993333),
                onClick  = {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            )
            SettingsDivider()
            SettingsButton(
                label    = "Draw Over Other Apps",
                sublabel = if (canDrawOverlays) "Granted — PIP overlay enabled" else "Required for PIP floating window",
                icon     = if (canDrawOverlays) Icons.Default.Layers else Icons.Default.LayersClear,
                accent   = if (canDrawOverlays) accent else Color(0xFF993333),
                onClick  = {
                    if (android.os.Build.VERSION.SDK_INT >= 23) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            )
            SettingsDivider()
            SettingsButton(
                label    = "Location Access",
                sublabel = if (hasLocation) "Granted — GPS, compass & weather active" else "Required for compass, speed & weather",
                icon     = if (hasLocation) Icons.Default.LocationOn else Icons.Default.LocationOff,
                accent   = if (hasLocation) accent else Color(0xFF993333),
                onClick  = {
                    if (!hasLocation) {
                        // Ask in-app first — previously the only grant path was the
                        // onboarding flow; skipping it left GPS features dead forever
                        locationPermissionLauncher.launch(arrayOf(
                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION
                        ))
                    } else {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            )
        }

        // ── Vehicle Name ─────────────────────────────────────────────────────
        SettingsSection("Vehicle") {
            var nameInput by remember(settings.vehicleName) { mutableStateOf(settings.vehicleName) }
            SettingsRow(
                label    = "Vehicle Name",
                sublabel = "",
                icon     = Icons.Default.DirectionsCar
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value         = nameInput,
                        onValueChange = { nameInput = it },
                        placeholder   = { Text("MY CAR", color = LauncherTheme.colors.label, fontSize = 12.sp) },
                        singleLine    = true,
                        textStyle     = LocalTextStyle.current.copy(fontSize = 12.sp, color = LauncherTheme.colors.content),
                        colors        = outlinedFieldColors(accent),
                        modifier      = Modifier.width(140.dp)
                    )
                    if (nameInput != settings.vehicleName) {
                        IconButton(onClick = { onUpdate { copy(vehicleName = nameInput) } }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Check, "Save", tint = accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }


            SettingsDivider()

            SettingsRow(
                label    = "Sidebar Position",
                sublabel = when (settings.sidebarPosition) {
                    SidebarPosition.LEFT   -> "Left side"
                    SidebarPosition.RIGHT  -> "Right side"
                    SidebarPosition.BOTTOM -> "Bottom"
                },
                icon     = Icons.Default.SwapHoriz
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SidebarPosition.entries.forEach { pos ->
                        FilterChip(
                            selected = settings.sidebarPosition == pos,
                            onClick  = { onUpdate { copy(sidebarPosition = pos) } },
                            label    = {
                                Text(
                                    when (pos) {
                                        SidebarPosition.LEFT   -> "Left"
                                        SidebarPosition.RIGHT  -> "Right"
                                        SidebarPosition.BOTTOM -> "Bottom"
                                    },
                                    fontSize = 9.sp,
                                    letterSpacing = 0.5.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor     = Color.Black
                            )
                        )
                    }
                }
            }

            if (settings.sidebarPosition == SidebarPosition.BOTTOM) {
                SettingsDivider()
                SettingsRow(
                    label    = "Shortcuts Side",
                    sublabel = if (settings.bottomBarShortcutsRight) "Right — nav buttons on left" else "Left — nav buttons on right",
                    icon     = Icons.Default.FormatAlignRight
                ) {
                    Switch(
                        checked         = settings.bottomBarShortcutsRight,
                        onCheckedChange = { onUpdate { copy(bottomBarShortcutsRight = it) } },
                        colors          = switchColors(accent)
                    )
                }
            }

            SettingsDivider()

            SettingsRow(label = "Unit System", sublabel = if (settings.unitSystem == UnitSystem.METRIC) "Metric (°C, km)" else "Imperial (°F, mi)", icon = Icons.Default.Straighten) {
                Row {
                    FilterChip(
                        selected = settings.unitSystem == UnitSystem.METRIC,
                        onClick  = { onUpdate { copy(unitSystem = UnitSystem.METRIC) } },
                        label    = { Text("Metric", fontSize = 11.sp) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor     = Color.Black
                        )
                    )
                    Spacer(Modifier.width(6.dp))
                    FilterChip(
                        selected = settings.unitSystem == UnitSystem.IMPERIAL,
                        onClick  = { onUpdate { copy(unitSystem = UnitSystem.IMPERIAL) } },
                        label    = { Text("Imperial", fontSize = 11.sp) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor     = Color.Black
                        )
                    )
                }
            }
        }

        // ── Sidebar Shortcuts ─────────────────────────────────────────────────
        SettingsSection("Sidebar") {
            Column {
                SettingsRow(
                    label    = "Sidebar Size",
                    sublabel = "${"%.0f".format(settings.sidebarScale * 100)}%  — larger buttons are easier to hit while driving",
                    icon     = Icons.Default.ZoomIn
                ) {}
                Slider(
                    value         = settings.sidebarScale,
                    onValueChange = { v -> onUpdate { copy(sidebarScale = (v * 10).roundToInt() / 10f) } },
                    valueRange    = 1.0f..2.0f,
                    steps         = 9,
                    colors        = sliderColors(accent),
                    modifier      = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }

            SettingsDivider()

            settings.shortcuts.forEachIndexed { index, shortcut ->
                if (index > 0) SettingsDivider()
                SettingsRow(
                    label    = "Slot ${index + 1}",
                    sublabel = when {
                        shortcut.label.isNotEmpty()       -> shortcut.label
                        shortcut.packageName.isNotEmpty() -> shortcut.packageName
                        else                              -> "Empty"
                    },
                    icon     = Icons.Default.Apps
                ) {
                    if (settings.shortcuts.size > 1) {
                        IconButton(
                            onClick  = {
                                onUpdate {
                                    copy(shortcuts = shortcuts.toMutableList().also { it.removeAt(index) })
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Close, null, tint = Color(0xFF993333), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            SettingsDivider()

            SettingsButton(
                label    = "Add Slot",
                sublabel = "Append an empty shortcut to the sidebar",
                icon     = Icons.Default.Add,
                accent   = accent,
                onClick  = { onUpdate { copy(shortcuts = shortcuts + ShortcutConfig()) } }
            )
        }

        // ── Appearance ───────────────────────────────────────────────────────
        SettingsSection("Appearance") {
            // Display Mode
            SettingsRow(
                label    = "Display Mode",
                sublabel = when (settings.dayNightMode) {
                    DayNightMode.DARK   -> "Always dark"
                    DayNightMode.LIGHT  -> "Always light"
                    DayNightMode.AUTO   -> "Sunrise / sunset"
                    DayNightMode.SYSTEM -> "Follows system theme"
                },
                icon = when (settings.dayNightMode) {
                    DayNightMode.DARK   -> Icons.Default.NightlightRound
                    DayNightMode.LIGHT  -> Icons.Default.LightMode
                    DayNightMode.AUTO   -> Icons.Default.Brightness4
                    DayNightMode.SYSTEM -> Icons.Default.PhoneAndroid
                }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayNightMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.dayNightMode == mode,
                            onClick  = { onUpdate { copy(dayNightMode = mode) } },
                            label    = {
                                Text(
                                    text      = when (mode) {
                                        DayNightMode.DARK   -> "Dark"
                                        DayNightMode.LIGHT  -> "Light"
                                        DayNightMode.AUTO   -> "Sunset"
                                        DayNightMode.SYSTEM -> "System"
                                    },
                                    fontSize  = 9.sp,
                                    letterSpacing = 0.5.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor     = Color.Black
                            )
                        )
                    }
                }
            }

            SettingsDivider()

            // Accent color
            SettingsRow(
                label    = "Accent Color",
                sublabel = "UI highlight color",
                icon     = Icons.Default.Palette
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(settings.accentColor))
                        .clickable { showAccentPicker = true }
                )
            }

            SettingsDivider()

            // Background color + gradient
            SettingsRow(
                label    = "Background",
                sublabel = if (settings.useGradient) "Gradient" else "Solid color",
                icon     = Icons.Default.FormatColorFill
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    // Start color swatch
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(settings.backgroundColor))
                            .clickable { showBgPicker = true }
                    )
                    if (settings.useGradient) {
                        androidx.compose.material3.Icon(
                            Icons.Default.ArrowForward, null,
                            tint = LauncherTheme.colors.icon, modifier = Modifier.size(14.dp)
                        )
                        // End color swatch
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(settings.gradientEndColor))
                                .clickable { showGradientEndPicker = true }
                        )
                    }
                    if (settings.useCustomBackgroundColor) {
                        TextButton(
                            onClick = {
                                onUpdate {
                                    copy(
                                        useCustomBackgroundColor = false,
                                        backgroundColor = Color.Black.toArgb(),
                                        useGradient = false
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("DEFAULT", color = accent, fontSize = 9.sp, letterSpacing = 1.sp)
                        }
                    }
                }
            }

            SettingsDivider()

            // Font Color row
            SettingsRow(
                label    = "Font Color",
                sublabel = "Custom text color in dark mode",
                icon     = Icons.Default.FormatSize
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(settings.fontColor))
                        .clickable { showFontColorPicker = true }
                )
            }

            SettingsDivider()

            // Color Engine: per-role overrides for the current mode
            val overrides = settings.colorOverrides(isDayMode)
            SettingsRow(
                label    = "Colour Roles",
                sublabel = (if (isDayMode) "Day" else "Night") + " mode · " +
                           if (overrides.isEmpty()) "theme defaults" else "${overrides.size} of ${ColorRole.entries.size} changed",
                icon     = Icons.Default.Tune
            ) {
                if (overrides.isNotEmpty()) {
                    TextButton(
                        onClick = { onUpdate { if (isDayMode) copy(dayColors = emptyMap()) else copy(nightColors = emptyMap()) } },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.height(28.dp)
                    ) { Text("RESET ALL", color = accent, fontSize = 9.sp, letterSpacing = 1.sp) }
                }
                IconButton(onClick = { showColorRoles = !showColorRoles }) {
                    Icon(
                        if (showColorRoles) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (showColorRoles) "Hide colour roles" else "Show colour roles",
                        tint = LauncherTheme.colors.contentSecondary
                    )
                }
            }
            if (showColorRoles) {
                ColorRoleList(
                    overrides = overrides,
                    accent = accent,
                    onEdit = { editingRole = it },
                    onClear = { role -> onUpdate { withColorOverride(isDayMode, role, null) } }
                )
            }

            SettingsDivider()

            // Theming Engine: save / load the look as a JSON file
            SettingsButton(
                label    = "Export Theme",
                sublabel = "Save colours, background, font and colour roles to a file",
                icon     = Icons.Default.Upload,
                accent   = accent,
                onClick  = { themeExporter.launch("openlauncher-theme.json") }
            )

            SettingsDivider()

            SettingsButton(
                label    = "Import Theme",
                sublabel = "Load a theme file; layout and shortcuts stay as they are",
                icon     = Icons.Default.Download,
                accent   = accent,
                onClick  = { themeImporter.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            )

            SettingsDivider()

            SettingsRow(label = "Use Gradient", sublabel = "Blend two colors as background", icon = Icons.Default.Gradient) {
                Switch(checked = settings.useGradient,
                    onCheckedChange = { onUpdate { copy(useGradient = it) } },
                    colors = switchColors(accent))
            }

            if (settings.useGradient) {
                SettingsDivider()
                SettingsRow(
                    label    = "Gradient Direction",
                    sublabel = when (settings.gradientDirection) {
                        GradientDirection.TOP_TO_BOTTOM -> "Top to Bottom"
                        GradientDirection.LEFT_TO_RIGHT -> "Left to Right"
                        GradientDirection.DIAGONAL      -> "Diagonal (Linear)"
                        GradientDirection.RADIAL        -> "Radial (Circular)"
                    },
                    icon     = Icons.Default.TrendingFlat
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        GradientDirection.entries.forEach { dir ->
                            FilterChip(
                                selected = settings.gradientDirection == dir,
                                onClick  = { onUpdate { copy(gradientDirection = dir) } },
                                label    = {
                                    Text(
                                        text      = when (dir) {
                                            GradientDirection.TOP_TO_BOTTOM -> "Vertical"
                                            GradientDirection.LEFT_TO_RIGHT -> "Horizontal"
                                            GradientDirection.DIAGONAL      -> "Diagonal"
                                            GradientDirection.RADIAL        -> "Radial"
                                        },
                                        fontSize  = 9.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent,
                                    selectedLabelColor     = Color.Black
                                )
                            )
                        }
                    }
                }
            }

            SettingsDivider()

            // Wallpaper
            SettingsButton(
                label    = "Set Wallpaper",
                sublabel = if (settings.wallpaperUri.isNotEmpty()) "Custom wallpaper active" else "Choose image from gallery",
                icon     = Icons.Default.Wallpaper,
                accent   = accent,
                onClick  = { wallpaperPicker.launch(arrayOf("image/*")) }
            )
            if (settings.wallpaperUri.isNotEmpty()) {
                Column {
                    SettingsRow(
                        label    = "Wallpaper Dim",
                        sublabel = "${"%.0f".format(settings.wallpaperDim * 100)}%",
                        icon     = Icons.Default.BrightnessLow
                    ) {}
                    Slider(
                        value         = settings.wallpaperDim,
                        onValueChange = { onUpdate { copy(wallpaperDim = it) } },
                        valueRange    = 0f..0.95f,
                        steps         = 18,
                        colors        = sliderColors(accent),
                        modifier      = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick  = { onUpdate { copy(wallpaperUri = "") } },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("REMOVE WALLPAPER", color = Color(0xFF993333), fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
            }
        }

        // ── Typography ───────────────────────────────────────────────────────
        SettingsSection("Typography") {
            SettingsRow(label = "Font", sublabel = fontDisplayName(settings.appFont), icon = Icons.Default.FontDownload) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.openlauncher.app.data.AppFont.entries.forEach { font ->
                        FilterChip(
                            selected = settings.appFont == font,
                            onClick  = { onUpdate { copy(appFont = font) } },
                            label    = { Text(fontDisplayName(font), fontSize = 9.sp, letterSpacing = 0.5.sp) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor     = Color.Black
                            )
                        )
                    }
                }
            }

            SettingsDivider()

            SettingsRow(label = "Bold Font", sublabel = "Heavier weight across all text", icon = Icons.Default.FormatBold) {
                Switch(
                    checked         = settings.fontBold,
                    onCheckedChange = { onUpdate { copy(fontBold = it) } },
                    colors          = switchColors(accent)
                )
            }

            SettingsDivider()

            Column {
                SettingsRow(
                    label    = "Text Scale",
                    sublabel = "${"%.0f".format(settings.textScale * 100)}%",
                    icon     = Icons.Default.TextFields
                ) {}
                Slider(
                    value         = settings.textScale,
                    onValueChange = { onUpdate { copy(textScale = (it * 10).roundToInt() / 10f) } },
                    valueRange    = 0.8f..2.0f,
                    steps         = 11,
                    colors        = sliderColors(accent),
                    modifier      = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }

            SettingsDivider()

            Column {
                SettingsRow(
                    label    = "UI Scale",
                    sublabel = "${"%.0f".format(settings.uiScale * 100)}%  — scales all elements",
                    icon     = Icons.Default.ZoomIn
                ) {}
                Slider(
                    value         = settings.uiScale,
                    onValueChange = { onUpdate { copy(uiScale = it) } },
                    valueRange    = 0.7f..1.5f,
                    steps         = 7,
                    colors        = sliderColors(accent),
                    modifier      = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }

            SettingsDivider()

            // Wide head units (e.g. 1920×720) have room for more columns than the 3×2 default.
            // Shrinking the grid moves widgets into the space left; those with no room are switched off.
            val grid = settings.gridSize
            SettingsRow(
                label    = "Home Grid",
                sublabel = "${grid.cols} × ${grid.rows}  — columns × rows",
                icon     = Icons.Default.GridView
            ) {
                GridStepper(
                    label   = "COLS",
                    value   = grid.cols,
                    range   = GridSize.COLS,
                    accent  = accent,
                    onValue = { c -> onUpdate { withGridSize(GridSize.clamped(c, gridSize.rows)) } }
                )
                Spacer(Modifier.width(12.dp))
                GridStepper(
                    label   = "ROWS",
                    value   = grid.rows,
                    range   = GridSize.ROWS,
                    accent  = accent,
                    onValue = { r -> onUpdate { withGridSize(GridSize.clamped(gridSize.cols, r)) } }
                )
            }
        }

        // ── GPS & Calibration ───────────────────────────────────────────────
        SettingsSection("GPS & Calibration") {
            SettingsRow(
                label    = "Time Zone From GPS",
                sublabel = timeZoneSummary(settings.timeZoneFromGps, gpsTimeZone),
                icon     = Icons.Default.Schedule
            ) {
                Switch(
                    checked         = settings.timeZoneFromGps,
                    onCheckedChange = { on -> onUpdate { copy(timeZoneFromGps = on) } },
                    colors          = switchColors(accent)
                )
            }

            SettingsDivider()

            // The launcher can only change its own clocks; the status bar and other apps follow Android's setting
            SettingsButton(
                label    = "Head Unit Clock",
                sublabel = systemClockSummary(context),
                icon     = Icons.Default.AccessTime,
                accent   = accent,
                onClick  = {
                    val opened = listOf(Settings.ACTION_DATE_SETTINGS, Settings.ACTION_SETTINGS).any { action ->
                        runCatching {
                            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
                        }.getOrDefault(false)
                    }
                    if (!opened) Toast.makeText(context, "This head unit has no Date & time settings screen", Toast.LENGTH_SHORT).show()
                }
            )

            SettingsDivider()

            var calibrationStatus by remember { mutableStateOf<String?>(null) }
            val coroutineScope = rememberCoroutineScope()
            var isCalibratingCompass by remember { mutableStateOf(false) }
            var compassCountdown by remember { mutableIntStateOf(0) }

            // 1. Reset A-GPS Button
            SettingsButton(
                label    = "Reset A-GPS Assistance Data",
                sublabel = calibrationStatus ?: "Forces cold start to download fresh satellite orbits entirely offline",
                icon     = Icons.Default.MyLocation,
                accent   = accent,
                onClick  = {
                    calibrationStatus = "Clearing A-GPS cache..."
                    val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
                    var success = false
                    try {
                        // "delete_aiding_data" is the command AOSP's GPS provider
                        // actually recognizes (requires ACCESS_LOCATION_EXTRA_COMMANDS)
                        success = lm.sendExtraCommand(android.location.LocationManager.GPS_PROVIDER, "delete_aiding_data", android.os.Bundle())
                        lm.sendExtraCommand(android.location.LocationManager.GPS_PROVIDER, "force_xtra_injection", null)
                        lm.sendExtraCommand(android.location.LocationManager.GPS_PROVIDER, "force_time_injection", null)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }

                    calibrationStatus = if (success) {
                        "Cold start forced — go outdoors for a fresh satellite lock (2–3 min)"
                    } else {
                        "Not supported by this device's GPS driver — no data was cleared"
                    }
                }
            )
            
            SettingsDivider()
            
            // 2. Drive-in-circles magnetometer sweep. Android's sensor stack
            // self-calibrates the magnetometer continuously — the circles feed it
            // diverse readings. The timer guides the sweep; it does not (and
            // cannot) apply offsets itself, so the message must not claim it did.
            SettingsButton(
                label    = "Magnetometer Sweep (Parking Lot)",
                sublabel = if (isCalibratingCompass) {
                    "Sweep active: Drive slowly in two 360° circles... (${compassCountdown}s remaining)"
                } else {
                    "Guided sweep — Android self-calibrates the compass while you circle"
                },
                icon     = Icons.Default.Navigation,
                accent   = if (isCalibratingCompass) Color.Green else accent,
                onClick  = {
                    if (!isCalibratingCompass) {
                        isCalibratingCompass = true
                        compassCountdown = 30
                        coroutineScope.launch {
                            while (compassCountdown > 0) {
                                delay(1000)
                                compassCountdown--
                            }
                            isCalibratingCompass = false
                            calibrationStatus = "Sweep complete — check the compass widget; if heading is still off, use the manual offset below"
                        }
                    }
                }
            )

            SettingsDivider()

            // 4. Manual Compass Heading Offset Slider
            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                SettingsRow(
                    label    = "Compass Heading Offset",
                    sublabel = "Manual Alignment: ${if (settings.compassOffset >= 0) "+" else ""}${settings.compassOffset.toInt()}°  — aligns compass with vehicle front",
                    icon     = Icons.Default.Explore
                ) {}
                Slider(
                    value         = settings.compassOffset,
                    onValueChange = { onUpdate { copy(compassOffset = it) } },
                    valueRange    = -180f..180f,
                    steps         = 71, // 5 degree steps: 360 / 5 - 1 = 71 steps
                    colors        = sliderColors(accent),
                    modifier      = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }
        }

        // ── Trip ─────────────────────────────────────────────────────────────
        SettingsSection("Trip") {
            SettingsRow(
                label    = "Skip Time Parked With Power Off",
                sublabel = if (settings.tripAutoPause)
                    "On: if the head unit is off for over 30 minutes, the trip pauses at switch-off and carries on at switch-on"
                else
                    "Off: a running trip counts every hour, including nights parked with the head unit off",
                icon     = Icons.Default.PowerSettingsNew
            ) {
                Switch(
                    checked         = settings.tripAutoPause,
                    onCheckedChange = { on -> onUpdate { copy(tripAutoPause = on) } },
                    colors          = switchColors(accent)
                )
            }
            SettingsDivider()
            SettingsButton(
                label    = "Export Trip (GPX)",
                sublabel = "Save the current trip's route for Google Earth, Strava or any map app",
                icon     = Icons.Default.Map,
                accent   = accent,
                onClick  = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val gpx = withContext(Dispatchers.IO) {
                            val events = TripStore.events()
                            val start = events.firstOrNull()?.timeMs ?: now
                            Gpx.build(events, "Trip " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(start)))
                                ?.let { it to start }
                        }
                        if (gpx == null) {
                            Toast.makeText(context, "The current trip has no GPS points yet", Toast.LENGTH_SHORT).show()
                        } else {
                            pendingGpx = gpx.first
                            gpxExporter.launch("trip-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date(gpx.second)) + ".gpx")
                        }
                    }
                }
            )
        }

        // ── Updates ──────────────────────────────────────────────────────────
        SettingsSection("Updates") {
            SettingsButton(
                label    = "Check for Updates",
                sublabel = "Latest trip-dashboard build on GitHub",
                icon     = Icons.Default.SystemUpdate,
                accent   = accent,
                onClick  = {
                    // This fork's sideload builds, not upstream's releases (which would not install over them)
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/DBYoder/openlauncher/releases/tag/trip-dashboard-latest"))
                    context.startActivity(intent)
                }
            )
        }

        // ── Maintenance ──────────────────────────────────────────────────────
        SettingsSection("Maintenance") {
            val crashes = remember(crashLogVersion) { OpenLauncherApp.crashLog(context).read() }
            SettingsButton(
                label    = "Crash Log",
                sublabel = if (crashes.isEmpty()) "No crashes recorded"
                           else "${crashes.size} saved · last ${CrashLog.format(crashes.last().timeMs)}",
                icon     = Icons.Default.BugReport,
                accent   = accent,
                onClick  = { showCrashLog = true }
            )
            SettingsDivider()
            SettingsButton(
                label    = "Back Up Settings",
                sublabel = "Save layout, widgets, shortcuts, soundboard and look to a file",
                icon     = Icons.Default.Save,
                accent   = accent,
                onClick  = {
                    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    backupExporter.launch("openlauncher-backup-$day.json")
                }
            )
            SettingsDivider()
            SettingsButton(
                label    = "Restore Settings",
                sublabel = "Replace all settings with a backup (the wallpaper stays)",
                icon     = Icons.Default.Restore,
                accent   = accent,
                onClick  = { backupImporter.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            )
            SettingsDivider()
            Spacer(Modifier.height(8.dp))
            Button(
                onClick  = { showResetDialog = true },
                shape    = RoundedCornerShape(4.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A0000)),
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Icon(Icons.Default.RestartAlt, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Reset to Defaults", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, letterSpacing = 1.sp)
            }
            Spacer(Modifier.height(8.dp))
        }

        if (showDeveloper) {
            SettingsSection("Developer") {
                SettingsRow(
                    label    = "Simulated Drive",
                    sublabel = "Plays a 9-minute fake drive (town, a red light, highway) through the speedometer " +
                        "and trip. Real GPS is ignored until it ends.",
                    icon     = Icons.Default.DirectionsCar
                ) {
                    Switch(checked = simulatingDrive, onCheckedChange = onSimulatedDrive, colors = switchColors(accent))
                }
            }
        }

        Spacer(Modifier.height(32.dp))

        Text(
            text          = "v${context.appVersionName()}  ·  Made by David Lam  ·  2026",
            color         = LauncherTheme.colors.label,
            fontSize      = 10.sp,
            letterSpacing = 1.sp,
            modifier      = Modifier
                .align(Alignment.CenterHorizontally)
                .clickable {
                    versionTaps++
                    if (versionTaps == 7) Toast.makeText(context, "Developer options shown", Toast.LENGTH_SHORT).show()
                }
                .padding(bottom = 16.dp)
        )
    }
    } // end Box

    // ── Dialogs ──────────────────────────────────────────────────────────────
    if (showResetDialog) {
        ConfirmDialog(
            title        = "Reset Settings",
            message      = "Are you sure you want to reset all settings to default? This cannot be undone.",
            confirmLabel = "Reset",
            onConfirm    = { onReset(); showResetDialog = false },
            onDismiss    = { showResetDialog = false }
        )
    }

    if (showAccentPicker) {
        ColorPickerDialog(
            title           = "Accent Color",
            initialColor    = Color(settings.accentColor),
            onColorSelected = { c -> onUpdate { copy(accentColor = c.toArgb()) } },
            onDismiss       = { showAccentPicker = false }
        )
    }

    if (showBgPicker) {
        ColorPickerDialog(
            title           = "Background Color",
            initialColor    = Color(settings.backgroundColor),
            onColorSelected = { c -> 
                onUpdate { 
                    copy(
                        backgroundColor = c.toArgb(),
                        useCustomBackgroundColor = true
                    ) 
                } 
            },
            onDismiss       = { showBgPicker = false }
        )
    }

    if (showGradientEndPicker) {
        ColorPickerDialog(
            title           = "Gradient End Color",
            initialColor    = Color(settings.gradientEndColor),
            onColorSelected = { c -> 
                onUpdate { 
                    copy(
                        gradientEndColor = c.toArgb(),
                        useCustomBackgroundColor = true
                    ) 
                } 
            },
            onDismiss       = { showGradientEndPicker = false }
        )
    }

    if (showFontColorPicker) {
        ColorPickerDialog(
            title           = "Font Color",
            initialColor    = Color(settings.fontColor),
            onColorSelected = { c -> onUpdate { copy(fontColor = c.toArgb()) } },
            onDismiss       = { showFontColorPicker = false }
        )
    }

    pendingRestore?.let { values ->
        ConfirmDialog(
            title        = "Restore Settings",
            message      = "Replace all current settings with the ${values.size} saved in this backup? Your wallpaper stays as it is.",
            confirmLabel = "Restore",
            onConfirm    = {
                pendingRestore = null
                scope.launch {
                    val error = runCatching { settingsRepo.restoreBackup(values) }.exceptionOrNull()
                    Toast.makeText(context, error?.message ?: "Settings restored", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss    = { pendingRestore = null }
        )
    }

    if (showCrashLog) {
        val log = remember { OpenLauncherApp.crashLog(context) }
        val report = remember(crashLogVersion) { log.report() }
        CrashLogDialog(
            report    = report,
            accent    = accent,
            onShare   = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Open Launcher crash log")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "Share crash log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
            onCopy    = {
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Open Launcher crash log", report))
                Toast.makeText(context, "Crash log copied", Toast.LENGTH_SHORT).show()
            },
            onClear   = { log.clear(); crashLogVersion++; showCrashLog = false },
            onDismiss = { showCrashLog = false }
        )
    }

    editingRole?.let { role ->
        val day = LocalDayMode.current
        // Night roles are often translucent; start the picker from the colour as it actually appears
        val shown = LauncherTheme.colors[role].compositeOver(MaterialTheme.colorScheme.background)
        ColorPickerDialog(
            title           = role.title,
            initialColor    = shown,
            onColorSelected = { c -> onUpdate { withColorOverride(day, role, c.toArgb()) } },
            onDismiss       = { editingRole = null }
        )
    }
}

@Composable
private fun CrashLogDialog(
    report: String,
    accent: Color,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LauncherTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor   = colors.surface,
        title = { Text("Crash Log", color = colors.content, fontSize = 15.sp) },
        text = {
            if (report.isEmpty()) {
                Text("No crashes recorded.", color = colors.contentSecondary, fontSize = 12.sp)
            } else {
                Text(
                    report,
                    color      = colors.contentSecondary,
                    fontSize   = 9.sp,
                    lineHeight = 12.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier   = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = {
            Row {
                if (report.isNotEmpty()) {
                    TextButton(onClick = onShare) { Text("SHARE", color = accent, fontSize = 11.sp, letterSpacing = 1.sp) }
                    TextButton(onClick = onCopy)  { Text("COPY", color = accent, fontSize = 11.sp, letterSpacing = 1.sp) }
                    TextButton(onClick = onClear) { Text("CLEAR", color = colors.danger, fontSize = 11.sp, letterSpacing = 1.sp) }
                }
                TextButton(onClick = onDismiss) { Text("CLOSE", color = colors.contentSecondary, fontSize = 11.sp, letterSpacing = 1.sp) }
            }
        }
    )
}

/** One row per colour role: its current colour, a reset when overridden, tap to change. */
@Composable
private fun ColorRoleList(
    overrides: Map<ColorRole, Int>,
    accent: Color,
    onEdit: (ColorRole) -> Unit,
    onClear: (ColorRole) -> Unit
) {
    val colors = LauncherTheme.colors
    val background = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth().padding(start = 32.dp, bottom = 6.dp)) {
        ColorRole.entries.forEach { role ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEdit(role) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(colors[role].compositeOver(background))
                        .border(0.5.dp, colors.border, RoundedCornerShape(5.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(role.title, color = colors.content, fontSize = 12.sp)
                    Text(role.description, color = colors.label, fontSize = 10.sp)
                }
                if (role in overrides) {
                    TextButton(
                        onClick = { onClear(role) },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.height(26.dp)
                    ) { Text("DEFAULT", color = accent, fontSize = 9.sp, letterSpacing = 1.sp) }
                }
            }
        }
    }
}

// ── Helpers ─────────────────────────────────────────────────────────────────

@Composable
private fun GridStepper(label: String, value: Int, range: IntRange, accent: Color, onValue: (Int) -> Unit) {
    val isDayMode = LocalDayMode.current
    val textColor = LauncherTheme.colors.content
    val dimColor  = LauncherTheme.colors.disabled
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = dimColor, fontSize = 10.sp, letterSpacing = 1.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onValue(value - 1) }, enabled = value > range.first, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Remove, "Fewer", tint = if (value > range.first) accent else dimColor, modifier = Modifier.size(16.dp))
            }
            Text("$value", color = textColor, fontSize = 14.sp, modifier = Modifier.widthIn(min = 16.dp))
            IconButton(onClick = { onValue(value + 1) }, enabled = value < range.last, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Add, "More", tint = if (value < range.last) accent else dimColor, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDayMode     = LocalDayMode.current
    val sectionColor  = LauncherTheme.colors.label
    val dividerColor  = LauncherTheme.colors.border
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Text(
            text          = title.uppercase(),
            style         = MaterialTheme.typography.labelSmall,
            color         = sectionColor,
            letterSpacing = 2.sp,
            modifier      = Modifier.padding(top = 16.dp, bottom = 6.dp)
        )
        HorizontalDivider(color = dividerColor)
        Column(modifier = Modifier.fillMaxWidth(), content = content)
        HorizontalDivider(color = dividerColor)
    }
}

@Composable
private fun SettingsRow(
    label: String,
    sublabel: String = "",
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable RowScope.() -> Unit
) {
    val isDayMode   = LocalDayMode.current
    val labelColor  = LauncherTheme.colors.content
    val subColor    = LauncherTheme.colors.label
    val iconTint    = if (isDayMode) Color(0xFF777777) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 0.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = labelColor, fontSize = 13.sp)
            if (sublabel.isNotEmpty())
                Text(sublabel, style = MaterialTheme.typography.labelSmall, color = subColor, fontSize = 11.sp)
        }
        content()
    }
}

@Composable
private fun ColumnScope.SettingsButton(
    label: String,
    sublabel: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    val isDayMode  = LocalDayMode.current
    val labelColor = LauncherTheme.colors.content
    val subColor   = LauncherTheme.colors.label
    val chevronC   = LauncherTheme.colors.border
    val iconTint   = if (isDayMode) Color(0xFF777777) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 0.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = labelColor, fontSize = 13.sp)
            if (sublabel.isNotEmpty())
                Text(sublabel, style = MaterialTheme.typography.labelSmall, color = subColor, fontSize = 11.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = chevronC, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ColumnScope.SettingsDivider() {
    val isDayMode = LocalDayMode.current
    HorizontalDivider(color = LauncherTheme.colors.divider)
}

@Composable
private fun outlinedFieldColors(accent: Color): androidx.compose.material3.TextFieldColors {
    val isDayMode = LocalDayMode.current
    val textColor = LauncherTheme.colors.content
    val borderU   = LauncherTheme.colors.border
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor   = accent,
        unfocusedBorderColor = borderU,
        focusedTextColor     = textColor,
        unfocusedTextColor   = textColor,
        cursorColor          = accent,
        focusedLabelColor    = accent,
        unfocusedLabelColor  = LauncherTheme.colors.contentSecondary
    )
}

@Composable
private fun switchColors(accent: Color): androidx.compose.material3.SwitchColors {
    val isDayMode = LocalDayMode.current
    return SwitchDefaults.colors(
        checkedThumbColor    = if (isDayMode) Color.White else Color.Black,
        checkedTrackColor    = accent,
        uncheckedThumbColor  = LauncherTheme.colors.contentSecondary,
        uncheckedTrackColor  = LauncherTheme.colors.divider,
        uncheckedBorderColor = LauncherTheme.colors.border
    )
}

@Composable
private fun sliderColors(accent: Color): androidx.compose.material3.SliderColors {
    val isDayMode = LocalDayMode.current
    return SliderDefaults.colors(
        thumbColor         = accent,
        activeTrackColor   = accent,
        inactiveTrackColor = LauncherTheme.colors.border
    )
}


private fun fontDisplayName(font: AppFont): String = when (font) {
    AppFont.SYSTEM          -> "System"
    AppFont.JETBRAINS_MONO  -> "JetBrains Mono"
    AppFont.SOURCE_CODE_PRO -> "Source Code Pro"
}

/** Reads at most [limit] bytes (InputStream.readNBytes needs API 33; minSdk is 21). */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/** e.g. "Central Standard Time (UTC-6), from GPS. Works offline." */
/** Whether Android sets the head unit's own time zone by itself (what the status bar and other apps show). */
private fun systemClockSummary(context: android.content.Context): String {
    val auto = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE) == 1
    }.getOrNull()
    return when (auto) {
        true -> "Android sets the time zone by itself. Tap to open Date & time"
        false -> "Status bar and other apps keep a fixed time zone. Tap to turn on automatic time zone or pick yours"
        null -> "Status bar and other apps use Android's own time zone. Tap to open Date & time"
    }
}

private fun timeZoneSummary(fromGps: Boolean, gpsZone: String?): String {
    fun describe(tz: java.util.TimeZone): String {
        val now = System.currentTimeMillis()
        val name = tz.getDisplayName(tz.inDaylightTime(java.util.Date(now)), java.util.TimeZone.LONG, java.util.Locale.getDefault())
        val mins = tz.getOffset(now) / 60_000
        val offset = "UTC" + (if (mins < 0) "-" else "+") + (kotlin.math.abs(mins) / 60) +
            (if (mins % 60 != 0) ":%02d".format(kotlin.math.abs(mins) % 60) else "")
        return "$name ($offset)"
    }
    return when {
        !fromGps -> "Off: clocks use the head unit's zone, set in Android Settings > Date & time"
        gpsZone == null -> "Waiting for a GPS fix. Works offline."
        else -> describe(java.util.TimeZone.getTimeZone(gpsZone)) + ", from GPS. Works offline."
    }
}
