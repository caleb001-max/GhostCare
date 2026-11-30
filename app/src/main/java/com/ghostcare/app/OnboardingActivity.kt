package com.ghostcare.app

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Permission hub. Shows the live status of every permission Ghost Care
 * needs and deep-links to the exact system screen to grant each one.
 *
 * Note: there is NO permission that lets a third-party app clear another
 * app's cache directly — Android reserves that for the system. The two
 * permissions below (Usage Access + Accessibility) are the real, official
 * way to find and clear cache.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var usageStatus: TextView
    private lateinit var a11yStatus: TextView
    private lateinit var batteryStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        usageStatus = findViewById(R.id.usageStatus)
        a11yStatus = findViewById(R.id.a11yStatus)
        batteryStatus = findViewById(R.id.batteryStatus)

        findViewById<Button>(R.id.usageButton).setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        findViewById<Button>(R.id.a11yButton).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.batteryButton).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
        findViewById<Button>(R.id.startButton).setOnClickListener {
            if (!hasUsageStatsPermission()) {
                Toast.makeText(
                    this,
                    "Please grant Usage Access first (Step 1).",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    private fun updateStatuses() {
        setStatus(usageStatus, hasUsageStatsPermission())
        setStatus(a11yStatus, isAccessibilityEnabled())
        setStatus(batteryStatus, isIgnoringBatteryOptimizations())
    }

    private fun setStatus(view: TextView, granted: Boolean) {
        if (granted) {
            view.text = "● Granted"
            view.setTextColor(ContextCompat.getColor(this, R.color.granted))
        } else {
            view.text = "● Not granted"
            view.setTextColor(ContextCompat.getColor(this, R.color.warning))
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        // OPSTR_GET_PACKAGE_USAGE_STATS is not exposed in the public SDK,
        // so use the underlying op string directly.
        val mode = appOps.checkOpNoThrow(
            "android:get_package_usage_stats",
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        return enabled != null && enabled.contains(packageName)
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }
}
