package com.ghostcare.app

import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * Regression tests that actually execute the real activity code on a JVM:
 * onCreate() runs, every layout is inflated, every findViewById is resolved
 * and every click listener is wired. A crash here is the same crash that
 * force-closes the app on a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupCrashTest {

    private fun launch(activityClass: Class<out Activity>): Activity {
        val controller: ActivityController<out Activity> = Robolectric.buildActivity(activityClass)
        controller.setup()
        return controller.get()
    }

    // ---- The v1.2 force-close, pinned down ----

    /**
     * v1.2 called checkOpNoThrow("android:get_package_usage_stats", ...).
     * That string is not a real AppOps op, so AppOpsManager.strOpToOp threw
     * IllegalArgumentException and the app died in the launcher activity's
     * onResume() — on every single launch.
     */
    @Test
    fun usageAccessOpStringIsKnownToAndroid() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

        val mode = appOps.checkOpNoThrow(
            Permissions.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            app.packageName
        )

        val knownModes = setOf(
            AppOpsManager.MODE_ALLOWED,
            AppOpsManager.MODE_IGNORED,
            AppOpsManager.MODE_ERRORED,
            AppOpsManager.MODE_DEFAULT
        )
        assertTrue("op string resolved to an unexpected mode: $mode", mode in knownModes)
    }

    @Test
    fun permissionChecksNeverThrow() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        // Each of these must return a boolean, not explode.
        Permissions.usageAccessGranted(app)
        Permissions.accessibilityEnabled(app)
        Permissions.ignoringBatteryOptimizations(app)
    }

    // ---- OnboardingActivity is the launcher activity, so it runs first ----

    @Test
    fun onboardingActivityOpensWithoutCrashing() {
        val activity = launch(OnboardingActivity::class.java)
        assertNotNull(activity.findViewById<android.view.View>(R.id.usageStatus))
        assertNotNull(activity.findViewById<android.view.View>(R.id.a11yStatus))
        assertNotNull(activity.findViewById<android.view.View>(R.id.batteryStatus))
        assertNotNull(activity.findViewById<android.view.View>(R.id.usageButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.a11yButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.batteryButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.startButton))
    }

    @Test
    fun onboardingStatusBadgesRenderAndSurviveResume() {
        val controller = Robolectric.buildActivity(OnboardingActivity::class.java).setup()
        val activity = controller.get()
        val usage = activity.findViewById<TextView>(R.id.usageStatus)
        assertTrue("usage badge should have text, got: '${usage.text}'", usage.text.isNotBlank())

        // onResume() re-reads every permission; it must not crash.
        controller.pause().resume()
        assertTrue(usage.text.isNotBlank())
    }

    // ---- MainActivity ----

    @Test
    fun mainActivityOpensWithoutCrashing() {
        val activity = launch(MainActivity::class.java)
        assertNotNull(activity.findViewById<android.view.View>(R.id.totalCacheText))
        assertNotNull(activity.findViewById<android.view.View>(R.id.appCountText))
        assertNotNull(activity.findViewById<android.view.View>(R.id.progressBar))
        assertNotNull(activity.findViewById<android.view.View>(R.id.emptyView))
        assertNotNull(activity.findViewById<android.view.View>(R.id.appList))
        assertNotNull(activity.findViewById<android.view.View>(R.id.cleanAllButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.refreshButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.ownCacheButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.permissionsButton))
        assertNotNull(activity.findViewById<android.view.View>(R.id.searchInput))
    }

    /**
     * With Usage Access granted the scan really runs: the coroutine reads
     * storage stats, publishes to the main thread and populates the UI.
     */
    @Test
    fun mainActivityScansWhenUsageAccessIsGranted() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        shadowOf(appOps).setMode(
            Permissions.OPSTR_GET_USAGE_STATS,
            AppOpsManager.MODE_ALLOWED,
            app.packageName,
            Process.myUid()
        )

        val activity = launch(MainActivity::class.java)

        // Let the IO scan finish and the result land on the main thread.
        repeat(40) {
            Thread.sleep(25)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }

        val total = activity.findViewById<TextView>(R.id.totalCacheText)
        assertTrue("total should show a size, got: '${total.text}'", total.text.isNotBlank())
        assertNotNull(activity.findViewById<TextView>(R.id.appCountText).text)
    }

    @Test
    fun mainActivitySurvivesRepeatedResume() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        // Returning from Settings re-runs onResume() -> loadApps() every time.
        repeat(5) { controller.pause().resume() }
        assertNotNull(controller.get().findViewById<android.view.View>(R.id.appList))
    }

    // ---- List row (needs a themed context, exactly like the real RecyclerView) ----

    @Test
    fun appRowInflatesAndBindsRealData() {
        val activity = launch(MainActivity::class.java)
        val parent = FrameLayout(activity)
        val adapter = AppAdapter { }
        val holder = adapter.onCreateViewHolder(parent, 0)

        adapter.submitList(
            listOf(
                AppInfo(
                    packageName = "com.example.one",
                    appName = "Example App",
                    cacheBytes = 150_000_000,
                    dataBytes = 2_400_000_000,
                    appIcon = null
                )
            )
        )
        adapter.onBindViewHolder(holder, 0)

        assertEquals("Example App", holder.name.text.toString())
        assertEquals(1, adapter.itemCount)
        val sizeText = holder.size.text.toString()
        assertTrue("row should show cache size, got: '$sizeText'", sizeText.contains("cache"))
        assertTrue("row should show data size, got: '$sizeText'", sizeText.contains("data"))
    }

    @Test
    fun emptyListDoesNotCrashAdapter() {
        val adapter = AppAdapter { }
        adapter.submitList(emptyList())
        assertEquals(0, adapter.itemCount)
    }

    // ---- Formatting ----

    @Test
    fun formatSizeHandlesEveryMagnitude() {
        assertEquals("0 B", MainActivity.formatSize(0))
        assertEquals("512 B", MainActivity.formatSize(512))
        assertTrue(MainActivity.formatSize(2_048).endsWith("KB"))
        assertTrue(MainActivity.formatSize(5 * 1024 * 1024).endsWith("MB"))
        assertTrue(MainActivity.formatSize(3L * 1024 * 1024 * 1024).endsWith("GB"))
    }

    // ---- Crash logger ----

    @Test
    fun crashLogIsAbsentUntilSomethingCrashes() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        GhostCareApp.clearCrashLog(app)
        assertEquals(null, GhostCareApp.lastCrashLog(app))
    }
}
