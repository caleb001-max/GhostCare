package com.ghostcare.app

import android.graphics.drawable.Drawable

/**
 * One installed app and its real storage numbers, measured by the system
 * through StorageStatsManager — the same figures shown in
 * Settings > Apps > Storage. Nothing here is estimated.
 */
data class AppInfo(
    val packageName: String,
    val appName: String,
    val cacheBytes: Long,
    val dataBytes: Long,
    val appIcon: Drawable?
)
