package com.openlauncher.app

import android.app.Application
import android.os.Build
import com.openlauncher.app.util.CrashLog
import com.openlauncher.app.util.appVersionName
import java.io.File

class OpenLauncherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashLog()
    }

    /** Saves each crash for Settings → Crash Log, then lets Android handle it as before (crash dialog, restart). */
    private fun installCrashLog() {
        val log = crashLog(this)
        val version = appVersionName()
        val device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})"
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            log.record(System.currentTimeMillis(), version, device, thread.name, error)
            if (previous != null) previous.uncaughtException(thread, error)
            else { android.os.Process.killProcess(android.os.Process.myPid()); kotlin.system.exitProcess(10) }
        }
    }

    companion object {
        fun crashLog(app: android.content.Context) = CrashLog(File(app.filesDir, "crashes.txt"))
    }
}
