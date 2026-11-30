package com.ghostcare.app

import android.app.usage.StorageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Ghost Care main screen.
 *
 * How real cache clearing works on Android:
 *  - Android does NOT let any third-party app delete another app's cache
 *    directly (DELETE_CACHE / CLEAR_APP_CACHE are signature-only). This is
 *    an OS security rule — no app can bypass it.
 *  - Ghost Care therefore measures the REAL cache size of every app with
 *    StorageStatsManager, then opens that app's genuine Settings page
 *    (Settings > Apps > [app] > Storage) where the system itself clears
 *    the cache when "Clear cache" is tapped.
 *  - If the user enables Auto-Clean (Accessibility), the
 *    CacheAccessibilityService taps "Storage" -> "Clear cache" for each
 *    app automatically during a cleaning session.
 *  - Only cache is ever removed. Apps and user data are never touched.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var adapter: AppAdapter
    private lateinit var totalText: TextView
    private lateinit var countText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var emptyView: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var cleanAllButton: Button
    private lateinit var refreshButton: Button
    private lateinit var ownCacheButton: Button
    private lateinit var permissionsButton: Button
    private lateinit var searchInput: EditText

    private var apps: List<AppInfo> = emptyList()
    private var cacheBeforeClean: Long = -1
    private var scanning = false
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        totalText = findViewById(R.id.totalCacheText)
        countText = findViewById(R.id.appCountText)
        progressBar = findViewById(R.id.progressBar)
        emptyView = findViewById(R.id.emptyView)
        recyclerView = findViewById(R.id.appList)
        cleanAllButton = findViewById(R.id.cleanAllButton)
        refreshButton = findViewById(R.id.refreshButton)
        ownCacheButton = findViewById(R.id.ownCacheButton)
        permissionsButton = findViewById(R.id.permissionsButton)
        searchInput = findViewById(R.id.searchInput)

        adapter = AppAdapter { app -> openAppSettings(app.packageName) }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        cleanAllButton.setOnClickListener { cleanAll() }
        refreshButton.setOnClickListener { loadApps() }
        ownCacheButton.setOnClickListener { clearOwnCache() }
        permissionsButton.setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) =
                applyFilter(s)

            override fun afterTextChanged(s: Editable?) = Unit
        })

        if (!Permissions.usageAccessGranted(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        // Re-measure after returning from Settings so cleared caches
        // immediately disappear from the list.
        if (Permissions.usageAccessGranted(this)) loadApps()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun loadApps() {
        if (scanning) return
        scanning = true
        progressBar.visibility = View.VISIBLE
        emptyView.visibility = View.GONE
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching { queryAppsWithCache() }.getOrElse { emptyList() }
            withContext(Dispatchers.Main) {
                scanning = false
                progressBar.visibility = View.GONE
                apps = result
                applyFilter(searchInput.text)
                val total = result.sumOf { it.cacheBytes }
                totalText.text = formatSize(total)
                countText.text = "${result.size} apps holding cache"
                emptyView.visibility = if (result.isEmpty()) View.VISIBLE else View.GONE
                cleanAllButton.isEnabled = result.isNotEmpty()

                // Proof of cleaning: report how much was actually freed.
                if (cacheBeforeClean >= 0 && !isAutoCleanActive()) {
                    val freed = cacheBeforeClean - total
                    cacheBeforeClean = -1
                    if (freed > 0) showFreedDialog(freed)
                }
            }
        }
    }

    private fun applyFilter(query: CharSequence?) {
        val q = query?.toString()?.trim().orEmpty()
        val filtered = if (q.isEmpty()) {
            apps
        } else {
            apps.filter { it.appName.contains(q, ignoreCase = true) }
        }
        adapter.submitList(filtered)
    }

    /**
     * Asks the system for the real cache size of every installed app,
     * biggest first. Apps with zero cache are skipped.
     */
    private fun queryAppsWithCache(): List<AppInfo> {
        val statsManager =
            getSystemService(Context.STORAGE_SERVICE) as? StorageStatsManager ?: return emptyList()
        val pm = packageManager
        val installed = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (e: Exception) {
            emptyList()
        }
        val out = ArrayList<AppInfo>(installed.size)
        for (info in installed) {
            val pkg = info.packageName
            if (pkg == packageName) continue // never list ourselves
            try {
                // queryStatsForUid is the public-SDK way to get one app's
                // storage stats (queryStatsOfPackage is not in the SDK stubs).
                val stats = statsManager.queryStatsForUid(StorageManager.UUID_DEFAULT, info.uid)
                if (stats.cacheBytes > 0) {
                    out.add(
                        AppInfo(
                            packageName = pkg,
                            appName = pm.getApplicationLabel(info).toString(),
                            cacheBytes = stats.cacheBytes,
                            dataBytes = stats.dataBytes,
                            appIcon = runCatching { info.loadIcon(pm) }.getOrNull()
                        )
                    )
                }
            } catch (e: Exception) {
                // A few protected system packages throw here — skip them.
            }
        }
        return out.sortedByDescending { it.cacheBytes }
    }

    /**
     * Opens the app's real Settings page: Apps > [app] > Storage. Returns
     * false instead of crashing if a ROM does not expose that page.
     */
    private fun openAppSettings(pkg: String): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$pkg")
            )
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Couldn't open that app's page.", Toast.LENGTH_SHORT).show()
            false
        } catch (e: Exception) {
            Toast.makeText(this, "Couldn't open that app's page.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun cleanAll() {
        if (apps.isEmpty()) return
        // Remember the total so we can report exactly what was freed.
        cacheBeforeClean = apps.sumOf { it.cacheBytes }

        if (!Permissions.accessibilityEnabled(this)) {
            // Ask for the Auto-Clean permission right when it's needed —
            // this is the closest Android gets to "one-tap direct cleaning".
            AlertDialog.Builder(this)
                .setTitle("🤖 Enable Auto-Clean?")
                .setMessage(
                    "To clear cache automatically, Ghost Care needs the " +
                        "Accessibility permission. It only taps “Storage → " +
                        "Clear cache” in Settings — nothing else, and only " +
                        "while cleaning.\n\n" +
                        "Tap “Not now” to clean manually instead."
                )
                .setPositiveButton("Enable Auto-Clean") { _, _ ->
                    runCatching {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                }
                .setNegativeButton("Not now") { _, _ -> guidedClean() }
                .show()
            return
        }
        startAutoClean()
    }

    /** Manual mode: open the biggest offender's Settings page. No fake cleaning. */
    private fun guidedClean() {
        Toast.makeText(this, "Tap Storage, then Clear cache.", Toast.LENGTH_LONG).show()
        openAppSettings(apps.first().packageName)
    }

    /**
     * Auto-Clean mode: activate the accessibility service, then walk
     * through every app's Settings page one by one. The service taps
     * "Storage" -> "Clear cache" on each page.
     */
    private fun startAutoClean() {
        val prefs = getSharedPreferences(CacheAccessibilityService.PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(CacheAccessibilityService.KEY_ACTIVE, true).apply()

        val queue = apps.map { it.packageName }
        var index = 0

        fun openNext() {
            if (isFinishing || isDestroyed) {
                prefs.edit().putBoolean(CacheAccessibilityService.KEY_ACTIVE, false).apply()
                return
            }
            if (index >= queue.size) {
                prefs.edit().putBoolean(CacheAccessibilityService.KEY_ACTIVE, false).apply()
                // The list refreshes (and the "freed" dialog appears) when
                // the user returns to Ghost Care via onResume.
                return
            }
            openAppSettings(queue[index])
            index++
            // Give the service time to tap Storage -> Clear cache,
            // even on slower phones.
            mainHandler.postDelayed({ openNext() }, 4000)
        }
        openNext()
    }

    /** Clears Ghost Care's own cache folder (the one cache we CAN wipe directly). */
    private fun clearOwnCache() {
        runCatching { cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        runCatching { codeCacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        Toast.makeText(this, "Ghost Care's own cache cleared.", Toast.LENGTH_SHORT).show()
    }

    private fun showFreedDialog(freed: Long) {
        AlertDialog.Builder(this)
            .setTitle("👻 Cache cleared!")
            .setMessage(
                "Freed ${formatSize(freed)} of cache.\n" +
                    "Your apps and data are untouched."
            )
            .setPositiveButton("Nice!") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun isAutoCleanActive(): Boolean {
        val prefs = getSharedPreferences(CacheAccessibilityService.PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean(CacheAccessibilityService.KEY_ACTIVE, false)
    }

    companion object {
        /** Locale-fixed so separators never vary between devices. */
        fun formatSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return "%.1f KB".format(Locale.US, kb)
            val mb = kb / 1024
            if (mb < 1024) return "%.1f MB".format(Locale.US, mb)
            return "%.2f GB".format(Locale.US, mb / 1024)
        }
    }
}
