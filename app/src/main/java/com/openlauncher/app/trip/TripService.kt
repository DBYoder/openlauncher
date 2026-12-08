package com.openlauncher.app.trip

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.openlauncher.app.MainActivity

/**
 * Foreground service that feeds GPS fixes to [TripStore] while a trip is running, so the trip keeps recording when the
 * launcher is not on screen (Android Auto, a navigation app, ...). It asks for a fix every second with no minimum
 * distance, because a stop (no movement) must produce readings too; the launcher's own location manager only reports
 * every 5 m, so a stationary car would look like it was still doing its last speed.
 */
class TripService : Service(), LocationListener {
    private var listening = false

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Trip tracking", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Open Launcher")
            .setContentText("Recording your trip")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, n)
        } catch (e: Exception) {
            Log.w(TAG, "cannot run as a foreground service now", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TripStore.init(this) // after a system restart the process is fresh: reload the stored trip first
        if (!listening) {
            try {
                val lm = getSystemService(LocationManager::class.java)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
                listening = true
            } catch (e: SecurityException) {
                Log.w(TAG, "no location permission", e); stopSelf()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "no GPS provider on this device", e); stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onLocationChanged(loc: Location) {
        if (SimulatedDrive.running.value) return // the simulation feeds TripStore itself
        TripStore.onFix(
            Fix(
                timeMs = System.currentTimeMillis(), // one clock for every event: head-unit clocks can disagree with GPS time
                lat = loc.latitude,
                lon = loc.longitude,
                speedMps = if (loc.hasSpeed()) loc.speed.toDouble() else null,
                accuracyM = if (loc.hasAccuracy()) loc.accuracy.toDouble() else null,
            ),
        )
    }

    // Must be overridden: the interface only gained default implementations in API 30 (same reason as the launcher's own listener).
    @Deprecated("Required on API < 29")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onDestroy() {
        try { getSystemService(LocationManager::class.java).removeUpdates(this) } catch (_: SecurityException) {}
        listening = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "TripService"
        private const val CHANNEL = "trip_tracking"

        /** Safe anywhere: a refused background start is logged, not fatal. */
        fun start(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, TripService::class.java)) }
            catch (e: Exception) { Log.w(TAG, "cannot start trip service now", e) }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, TripService::class.java)) }
    }
}
