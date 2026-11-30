package com.ghostcare.app

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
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
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = applyFilter(s)
            override fun afterTextChanged(s: Editable?) = Unit
        })

        if (!hasUsageStatsPermission()) {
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
        if (hasUsageStatsPermission()) loadApps()
    }

    /** True when the user granted Usage Access (needed to read cache sizes). */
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

    private fun loadApps() {
        progressBar.visibility = View.VISIBLE
        emptyView.visibility = View.GONE
        lifecycleScope.launch(Dispatchers.IO) {
            val result = queryAppsWithCache()
            withContext(Dispatchers.Main) {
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
        val statsManager = getSystemService(Context.STORAGE_SERVICE) as StorageStatsManager
        val pm = packageManager
        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val out = ArrayList<AppInfo>()
        for (info in installed) {
            val pkg = info.packageName
            if (pkg == packageName) continue // never list ourselves
            try {
                // queryStatsForUid is the public-SDK way to get one app's
                // storage stats (queryStatsOfPackage is not in the SDK stubs).
                val stats = statsManager.queryStatsForUid(
                    StorageManager.UUID_DEFAULT,
                    info.uid
                )
                if (stats.cacheBytes > 0) {
                    out.add(
                        AppInfo(
                            packageName = pkg,
                            appName = pm.getApplicationLabel(info).toString(),
                            cacheBytes = stats.cacheBytes,
                            dataBytes = stats.dataBytes,
                            appIcon = info.loadIcon(pm)
                        )
                    )
                }
            } catch (e: Exception) {
                // A few protected system packages throw here — skip them.
            }
        }
        return out.sortedByDescending { it.cacheBytes }
    }

    /** Opens the app's real Settings page: Apps > [app] > Storage. */
    private fun openAppSettings(pkg: String) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$pkg")
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun cleanAll() {
        if (apps.isEmpty()) return
        // Remember the total so we can report exactly what was freed.
        cacheBeforeClean = apps.sumOf { it.cacheBytes }
        val autoClean = isAccessibilityEnabled()

        if (!autoClean) {
            // Guided mode: open the biggest offender's Settings page and
            // tell the user exactly what to tap. No fake cleaning.
            Toast.makeText(
                this,
                "Auto-Clean is off. Tap Storage, then Clear cache.",
                Toast.LENGTH_LONG
            ).show()
            openAppSettings(apps.first().packageName)
            return
        }

        // Auto-Clean mode: activate the accessibility service, then walk
        // through every app's Settings page one by one. The service taps
        // "Storage" -> "Clear cache" on each page.
        val prefs = getSharedPreferences(CacheAccessibilityService.PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(CacheAccessibilityService.KEY_ACTIVE, true).apply()

        val queue = apps.map { it.packageName }
        var index = 0

        fun openNext() {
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
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        codeCacheDir.listFiles()?.forEach { it.deleteRecursively() }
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

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        return enabled != null && enabled.contains(packageName)
    }

    private fun isAutoCleanActive(): Boolean {
        val prefs = getSharedPreferences(CacheAccessibilityService.PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean(CacheAccessibilityService.KEY_ACTIVE, false)
    }

    companion object {
        fun formatSize(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return "%.1f KB".format(kb)
            val mb = kb / 1024
            if (mb < 1024) return "%.1f MB".format(mb)
            return "%.2f GB".format(mb / 1024)
        }
    }
}
