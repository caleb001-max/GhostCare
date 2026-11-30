package com.ghostcare.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

/**
 * Permission checks shared by every screen.
 *
 * IMPORTANT — the v1.2 force-close:
 * The Usage Access *permission* is named `android.permission.PACKAGE_USAGE_STATS`,
 * but the AppOps *op string* is `android:get_usage_stats`. They are different.
 * Passing the permission name to checkOpNoThrow() makes
 * `AppOpsManager.strOpToOp()` throw
 * `IllegalArgumentException: Unknown operation string`, and because that call
 * runs from the launcher activity's onResume(), the app force-closed on every
 * single launch before anything was drawn.
 *
 * Every check here is also wrapped defensively: a permission check must never
 * be able to crash the app, whatever an OEM ROM or future Android version does.
 */
object Permissions {

    /** The correct AppOps op string for Usage Access. Do not change. */
    const val OPSTR_GET_USAGE_STATS = "android:get_usage_stats"

    fun usageAccessGranted(context: Context): Boolean {
        try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = appOps.checkOpNoThrow(
                OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
            return when (mode) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_ERRORED -> usageStatsFallback(context)
                else -> false
            }
        } catch (e: Exception) {
            // OEM/Android-version difference — fall back, never crash.
            return usageStatsFallback(context)
        }
    }

    /**
     * Fallback check: without Usage Access the system returns null/empty from
     * queryUsageStats, so a non-empty result means we really do have it.
     */
    private fun usageStatsFallback(context: Context): Boolean {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val hourAgo = end - 3_600_000L
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, hourAgo, end)
            !stats.isNullOrEmpty()
        } catch (e: Exception) {
            false
        }
    }

    fun accessibilityEnabled(context: Context): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            enabled != null && enabled.contains(context.packageName)
        } catch (e: Exception) {
            false
        }
    }

    fun ignoringBatteryOptimizations(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (e: Exception) {
            false
        }
    }
}
