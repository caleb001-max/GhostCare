package com.ghostcare.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Permission hub. Shows the live status of every permission Ghost Care needs
 * and deep-links to the exact system screen to grant each one.
 *
 * Note: there is NO permission that lets a third-party app clear another
 * app's cache directly — Android reserves that for the system. The
 * permissions below are the real, official way to find and clear cache.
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
            openSystemScreen(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
        findViewById<Button>(R.id.a11yButton).setOnClickListener {
            openSystemScreen(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        findViewById<Button>(R.id.batteryButton).setOnClickListener {
            // This intent is missing on some ROMs, so try the generic page too.
            if (!openSystemScreen(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            ) {
                openSystemScreen(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
        }
        findViewById<Button>(R.id.startButton).setOnClickListener {
            if (!Permissions.usageAccessGranted(this)) {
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

        showCrashLogIfAny()
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    private fun updateStatuses() {
        setStatus(usageStatus, Permissions.usageAccessGranted(this))
        setStatus(a11yStatus, Permissions.accessibilityEnabled(this))
        setStatus(batteryStatus, Permissions.ignoringBatteryOptimizations(this))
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

    /**
     * Opens a system settings screen. Returns false instead of crashing when
     * a ROM does not expose that screen (Samsung varies here).
     */
    private fun openSystemScreen(action: String, data: Uri? = null): Boolean {
        return try {
            val intent = if (data != null) Intent(action, data) else Intent(action)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Your phone doesn't expose that screen.", Toast.LENGTH_LONG).show()
            false
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open that screen.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** If the app crashed last time, offer the real stack trace. */
    private fun showCrashLogIfAny() {
        val log = GhostCareApp.lastCrashLog(this) ?: return
        AlertDialog.Builder(this)
            .setTitle("Ghost Care crashed last time")
            .setMessage(
                "Sorry about that. This is what happened — sharing it helps " +
                    "fix it:\n\n" + log.take(900)
            )
            .setPositiveButton("Got it") { d, _ ->
                GhostCareApp.clearCrashLog(this)
                d.dismiss()
            }
            .setNegativeButton("Dismiss") { d, _ -> d.dismiss() }
            .show()
    }
}
