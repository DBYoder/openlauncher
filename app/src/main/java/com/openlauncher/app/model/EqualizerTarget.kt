package com.openlauncher.app.model

/**
 * What the EQ tile opens: an app ([app] set), or Android's own equalizer screen ([app] null), shown as [label].
 */
data class EqualizerTarget(val app: AppInfo?, val label: String)
