package com.openlauncher.app.util

import android.content.Context

/** The installed build's version name, e.g. "0.0.5-trip.42 (1a2b3c4)" for a CI build. */
fun Context.appVersionName(): String = runCatching {
    @Suppress("DEPRECATION")
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull() ?: "?"
