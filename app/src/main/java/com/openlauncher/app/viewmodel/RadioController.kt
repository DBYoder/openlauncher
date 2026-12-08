package com.openlauncher.app.viewmodel

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import com.openlauncher.app.model.HardwareRadioState
import com.openlauncher.app.model.NowPlayingState
import com.openlauncher.app.util.RadioText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * The radio widget's backend. Android has no public FM tuner API (the Broadcast Radio HAL is @SystemApi), so this
 * mirrors the unit's real tuner through one of two backends:
 *  1. szchoiceway MCU units — Settings.Global JSON + canbus broadcasts. Full control: seek, band switching, direct
 *     frequency tuning.
 *  2. Any other unit — the vendor radio app's MediaSession. Frequency and station are parsed from session metadata;
 *     seek maps to skip next/prev (how steering-wheel keys drive these apps). No direct tuning.
 */
class RadioController(
    private val app: Application,
    scope: CoroutineScope,
    private val nowPlaying: StateFlow<NowPlayingState?>,
    /** The radio app the user assigned, or "" to guess from package names. */
    private val assignedPackage: () -> String,
    /** Re-evaluates the session backend when the assignment changes. */
    assignmentChanges: Flow<*>,
) {
    private val mcuRadio = MutableStateFlow<HardwareRadioState?>(null)

    private fun packageInstalled(pkg: String) = runCatching { app.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    private val hasSzchoicewayMcu: Boolean by lazy {
        packageInstalled("com.szchoiceway.radio") ||
        packageInstalled("com.szchoiceway.eventcenter") ||
        runCatching { AndroidSettings.Global.getString(app.contentResolver, MCU_KEY) != null }.getOrDefault(false)
    }

    private fun readMcu(): HardwareRadioState? = try {
        AndroidSettings.Global.getString(app.contentResolver, MCU_KEY)
            ?.let { org.json.JSONObject(it).optString("mediaTitle", "") } // e.g. "FM1 90.10"
            ?.let(RadioText::parseMcuTitle)
    } catch (e: Exception) {
        android.util.Log.e("RadioMcu", "parseRadioJson error", e)
        null
    }

    private var observer: ContentObserver? = null

    private fun startMcuObserver() {
        if (observer != null) return
        mcuRadio.value = readMcu()
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { mcuRadio.value = readMcu() }
        }
        app.contentResolver.registerContentObserver(AndroidSettings.Global.getUriFor(MCU_KEY), false, o)
        observer = o
    }

    private fun isRadioSessionPackage(pkg: String): Boolean {
        val assigned = assignedPackage()
        return if (assigned.isNotEmpty()) pkg == assigned else RadioText.looksLikeRadioPackage(pkg)
    }

    private fun parseSession(np: NowPlayingState): HardwareRadioState? {
        val pkg = np.controller?.packageName ?: return null
        if (!isRadioSessionPackage(pkg)) return null
        return RadioText.parse(np.title, np.artist)
    }

    /** MCU backend wins when present; otherwise mirror the radio app's session. */
    val state: StateFlow<HardwareRadioState?> =
        combine(mcuRadio, nowPlaying, assignmentChanges) { mcu, np, _ ->
            mcu ?: np?.let { parseSession(it) }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private fun sessionController() = nowPlaying.value?.controller?.takeIf { c ->
        c.packageName?.let { isRadioSessionPackage(it) } == true
    }

    // Send a radio keyCode to the MCU via the EventService broadcast channel.
    // Permission com.szchoiceway.permission.broadcast (prot=normal) is required and declared.
    // keyCodes: 15=seek_up, 14=seek_down, 30=fm_cycle, 31=am
    private fun sendMcu(bytes: ByteArray) {
        runCatching {
            app.sendBroadcast(Intent("com.szchoiceway.eventcenter.EventUtils.ACTION_MCU_CMD_EVENT").apply {
                putExtra("EventUtils.MCU_CMD_DATA", bytes)
            })
        }
    }

    private fun sendMcuBytes(vararg bytes: Byte) = sendMcu(bytes)

    private val mcuActive get() = mcuRadio.value != null

    fun tune(band: String, freqMhz: Float) {
        if (!hasSzchoicewayMcu) return // direct tuning is MCU-only
        sendMcu(RadioText.mcuTuneFrame(band, freqMhz))
    }

    // Seek routes to the MCU when that backend is live, otherwise to the radio
    // app's MediaSession — skip next/prev is how these apps expose seek.
    fun seekUp()   { if (mcuActive) sendMcuBytes(0x02, 0x0f) else sessionController()?.transportControls?.skipToNext() }
    fun seekDown() { if (mcuActive) sendMcuBytes(0x02, 0x0e) else sessionController()?.transportControls?.skipToPrevious() }
    // Band switching and direct tuning only exist on the MCU backend
    fun cycleFm()  { if (mcuActive) sendMcuBytes(0x02, 0x1e) }
    fun switchAm() { if (mcuActive) sendMcuBytes(0x02, 0x1f) }
    fun mcuStart() { sendMcuBytes(0x01, 0x01) }
    fun mcuStop()  { sendMcuBytes(0x01, 0x63) }

    fun stop() {
        if (mcuActive) mcuStop() else sessionController()?.transportControls?.pause()
    }

    fun launch() {
        if (hasSzchoicewayMcu) mcuStart()
        val pkg = assignedPackage().ifEmpty {
            if (hasSzchoicewayMcu) "com.szchoiceway.radio" else sessionController()?.packageName ?: ""
        }
        if (pkg.isNotEmpty()) {
            runCatching {
                val intent = app.packageManager.getLaunchIntentForPackage(pkg)
                    ?: Intent(Intent.ACTION_MAIN).apply { `package` = pkg }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            }
        }
        // Resume playback if the session is just paused
        sessionController()?.transportControls?.play()
    }

    fun start() { if (hasSzchoicewayMcu) startMcuObserver() }

    fun release() {
        observer?.let { app.contentResolver.unregisterContentObserver(it) }
        observer = null
    }

    private companion object { const val MCU_KEY = "SYS_MEDIA_INFO_JSON" }
}
