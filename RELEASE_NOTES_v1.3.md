## 👻 Ghost Care v1.3 — force-close fixed

**v1.2 force-closed on every launch. v1.3 fixes it.** If you installed v1.2, install this build over the top — your permissions are kept.

### ⬇️ Install

Download **`Ghost-Care-v1.3.apk`** below, then on your phone:

1. Open the file → allow **"Install unknown apps"** for your browser / file manager
2. Tap **Install** (updates over v1.2 in place)
3. Grant permissions on the first-run screen → **Start Scanning**

| Property | Value |
|---|---|
| Package | `com.ghostcare.app` |
| Version | 1.3 (versionCode 4) |
| Min Android | 8.0 (API 26) |
| Target Android | 14 (API 34) |
| Size | 5,608,042 bytes (5.3 MB) |
| SHA-256 | `60e0098a125fa7a60ec184cfefac9b536d87161232414cdb0420decf7301a7a3` |

### 🐛 The crash, and the fix

v1.2 checked the Usage Access permission like this:

```kotlin
appOps.checkOpNoThrow("android:get_package_usage_stats", Process.myUid(), packageName)
```

That string is wrong. The Usage Access **permission** is `android.permission.PACKAGE_USAGE_STATS`, but the AppOps **op string** is `android:get_usage_stats`. Android's `AppOpsManager.strOpToOp()` does not return an error code for an unknown op — it **throws**:

```
java.lang.IllegalArgumentException: Unknown operation string: android:get_package_usage_stats
    at android.app.AppOpsManager.strOpToOp(AppOpsManager.java:8172)
    at com.ghostcare.app.OnboardingActivity.hasUsageStatsPermission(OnboardingActivity.kt:92)
    at com.ghostcare.app.OnboardingActivity.updateStatuses(OnboardingActivity.kt:73)
    at com.ghostcare.app.OnboardingActivity.onResume(OnboardingActivity.kt:69)
```

Because that call sits in the **launcher activity's `onResume()`**, the app died before drawing a single frame — on every open, every time. `MainActivity.onCreate()` had the same call, so there was no way to reach any screen.

**Fix:** correct op string, moved into one shared `Permissions` helper, and every permission check is now wrapped so a check can never crash the app again.

### 🧪 How it was found and verified

I couldn't get your logcat, so I ran the real activity code on a JVM under **Robolectric** — `onCreate()` executes, layouts inflate, `findViewById` resolves, click listeners wire up. It reproduced the crash immediately with the stack trace above. v1.3 ships with **11 tests, all passing**:

```
[PASS] usageAccessOpStringIsKnownToAndroid      <- pins this exact bug
[PASS] permissionChecksNeverThrow
[PASS] onboardingActivityOpensWithoutCrashing
[PASS] onboardingStatusBadgesRenderAndSurviveResume
[PASS] mainActivityOpensWithoutCrashing
[PASS] mainActivityScansWhenUsageAccessIsGranted
[PASS] mainActivitySurvivesRepeatedResume
[PASS] appRowInflatesAndBindsRealData
[PASS] emptyListDoesNotCrashAdapter
[PASS] formatSizeHandlesEveryMagnitude
[PASS] crashLogIsAbsentUntilSomethingCrashes
```

I also verified the shipped binary itself: the APK's dex string table contains `android:get_usage_stats` and **zero** occurrences of the bad string.

### 🛡️ Other hardening in v1.3

- **Crash logger** — if the app ever does crash, the full stack trace plus device/Android version is written to a log, and the next launch offers to show it. Sideloaded apps have no Play Console crash reporting, so this makes "it just closes" diagnosable.
- **Every `startActivity` is guarded** — some Samsung ROMs don't expose certain Settings screens; those now show a toast instead of crashing. The battery-optimization button falls back to the generic battery page.
- **Scan is crash-proof** — a failure reading any app's storage stats can no longer kill the scan or the UI.
- **No overlapping scans** — `onResume()` after `onCreate()` no longer launches two scans at once.
- **Pending taps cancelled** on destroy, so Auto-Clean can't fire after you leave.
- **Locale-fixed sizes** — `1.5 MB` renders identically on every device locale.

### ⚠️ Still true

Android does not let any third-party app clear another app's cache directly — the permissions for it are signature-only, reserved for the system. Ghost Care measures the real cache, then lets the system's own Settings delete it, with Auto-Clean tapping the button for you.
