package com.openlauncher.app.trip

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The one trip, shared by the widget and the tracking service, and kept on disk.
 *
 * Every start / pause / GPS fix is appended to an event log; after the app is killed the log is replayed, so the trip
 * carries on where it was. The widget only reads [snapshot]; [TripService] feeds it GPS fixes.
 */
object TripStore {
    private val tracker = ArrayList<TripTracker>(1).apply { add(TripTracker()) }
    private val _snapshot = MutableStateFlow(current().snapshot(0L))
    val snapshot: StateFlow<TripSnapshot> = _snapshot

    private var appContext: Context? = null
    private var loaded = false

    private val _loading = MutableStateFlow(false)
    /** True while the stored trip is being read back (a week-long trip takes a second or two on a head unit). */
    val loading: StateFlow<Boolean> = _loading
    private var out: FileOutputStream? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "trip-log").also { it.isDaemon = true } }

    // Power gaps (see PowerGap): the last moment the app is known to have been running, kept on disk so a gap that
    // spans a full power-off is found too. Saved at most once a minute.
    private const val PREFS = "trip_store"
    private const val KEY_ALIVE = "last_alive_ms"
    private const val KEY_AUTO_PAUSE = "auto_pause_when_off"
    private var autoPause = true
    private var autoPauseFromSettings = false
    private var lastAliveMs = 0L
    private var savedAliveMs = 0L
    private val heartbeat = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "trip-alive").also { it.isDaemon = true }
    }

    private fun current() = tracker[0]
    private fun file() = File(appContext!!.filesDir, "trip_events.log")

    /**
     * Idempotent. Loads the stored trip on the log's own thread (not the caller's: a long trip would freeze the
     * screen); if it was running when the app died, tracking resumes. Until it is loaded, controls and fixes are
     * ignored.
     */
    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val f = file()
        _loading.value = true
        io.execute {
            val restored = try { if (f.isFile) f.useLines { EventLog.replay(it) } else null } catch (_: Exception) { null }
            val p = prefs()
            synchronized(this) {
                if (restored != null) tracker[0] = restored
                // The saved copy covers a start before the launcher's settings have loaded (e.g. by TripService)
                if (!autoPauseFromSettings) autoPause = p.getBoolean(KEY_AUTO_PAUSE, true)
                lastAliveMs = maxOf(lastAliveMs, p.getLong(KEY_ALIVE, 0L))
                loaded = true
                _loading.value = false
                alive() // a trip left running when the unit was switched off skips the hours it was off
                publish()
                if (current().status == TripStatus.RUNNING) TripService.start(appContext!!)
            }
        }
        heartbeat.scheduleWithFixedDelay({ synchronized(this) { if (ready()) { alive(); publish() } } }, 60, 60, TimeUnit.SECONDS)
    }

    /** Recompute "as of now" so clocks tick between GPS fixes. */
    @Synchronized fun tick() { if (ready()) alive(); publish() }

    /** Whether a running trip skips the time the head unit is switched off (Settings > Trip). */
    @Synchronized fun setAutoPause(enabled: Boolean) {
        autoPause = enabled
        autoPauseFromSettings = true
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_AUTO_PAUSE, enabled)?.apply()
    }

    @Synchronized fun start() { if (ready()) { alive(); record(TrackEvent.Start(now())); TripService.start(appContext!!) } }
    @Synchronized fun pause() { if (ready()) { record(TrackEvent.Pause(now())); TripService.stop(appContext!!) } }
    @Synchronized fun resume() { if (ready()) { alive(); record(TrackEvent.Resume(now())); TripService.start(appContext!!) } }
    @Synchronized fun finish() { if (ready()) { record(TrackEvent.Finish(now())); TripService.stop(appContext!!) } }

    /** Throw the trip away and start from zero. */
    @Synchronized fun reset() {
        if (!ready()) return
        TripService.stop(appContext!!)
        tracker[0] = TripTracker()
        val f = file()
        io.execute { try { out?.close() } catch (_: Exception) {}; out = null; f.delete() }
        publish()
    }

    /** From [TripService]. Ignored unless the trip is running. */
    @Synchronized fun onFix(fix: Fix) {
        if (!ready()) return
        alive()
        if (current().status != TripStatus.RUNNING) return
        record(TrackEvent.Gps(fix))
    }

    /**
     * Every event of the current trip, read on the log's writer thread so writes still queued are included.
     * Blocks: call it off the main thread.
     */
    fun events(): List<TrackEvent> {
        if (appContext == null) return emptyList()
        return io.submit(Callable {
            val f = file()
            if (f.isFile) f.useLines { EventLog.decodeAll(it) } else emptyList()
        }).get()
    }

    private fun ready() = appContext != null && loaded
    private fun prefs() = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The app is running now. If it has not been since long ago, the unit was off or asleep: take that time out of a
     * running trip. A clock that went backwards (a unit that has not synced its time yet) is ignored until it
     * catches up, so the real switch-off time is kept.
     */
    private fun alive() {
        val now = now()
        if (now < lastAliveMs) return
        if (autoPause && current().status == TripStatus.RUNNING) {
            PowerGap.bridge(lastAliveMs, current().lastEventMs, now).forEach(::record)
        }
        lastAliveMs = now
        if (now - savedAliveMs >= 60_000L) {
            savedAliveMs = now
            prefs().edit().putLong(KEY_ALIVE, now).apply()
        }
    }
    private fun now() = System.currentTimeMillis()

    private fun record(e: TrackEvent) {
        current().apply(e)
        val line = EventLog.encode(e) + "\n"
        val f = file()
        io.execute {
            try {
                val o = out ?: FileOutputStream(f, true).also { out = it }
                o.write(line.toByteArray()); o.flush()
            } catch (_: Exception) { /* disk full etc.: the trip keeps going in memory */ }
        }
        publish()
    }

    private fun publish() { _snapshot.value = current().snapshot(now()) }
}
