# 👻 Ghost Care — Real Cache Cleaner for Samsung / Android

Ghost Care finds the **real cache size** of every app on your phone and clears it —
**without deleting the app or your data**. No fake “boost” buttons. No fake numbers.

## ⬇️ Download

Grab the latest APK from the **[Releases page](https://github.com/caleb001-max/GhostCare/releases)** —
each release has full notes and the installable `.apk` attached as an asset.

Latest: **[v1.3](https://github.com/caleb001-max/GhostCare/releases/tag/v1.3)**
(`Ghost-Care-v1.3.apk`, 5.3 MB, SHA-256 `60e0098a125fa7a60ec184cfefac9b536d87161232414cdb0420decf7301a7a3`)

> **Upgrading from v1.2?** v1.2 had a bug that force-closed the app on launch.
> v1.3 fixes it — install it over the top; your permissions are kept.

Install: open the APK → allow *"Install unknown apps"* for your browser or file manager → **Install**.
It updates over any older Ghost Care build without losing your permissions.

> Signed with the Android debug key, so it's for installing and testing — not a Play-Store
> signature. See the release notes for details.

## How it really works (the honest version)

Android does **not** allow any third-party app to delete another app's cache directly.
The permissions for that (`DELETE_CACHE`, `CLEAR_APP_CACHE`) are signature-only —
only the system itself can use them. Every “one-tap cleaner” app on the Play Store
either fakes it, or does what Ghost Care does:

1. **True detection** — Ghost Care reads each app's actual cache size using
   Android's `StorageStatsManager` (the same numbers you see in
   Settings → Apps → Storage). This needs the **Usage Access** permission.
2. **Real clearing** — Ghost Care opens that app's genuine Settings page
   (`Settings → Apps → [app] → Storage`), where the **system itself** wipes the
   cache when “Clear cache” is tapped. The cache is genuinely gone — you can
   verify it in Settings afterwards.
3. **Auto-Clean (optional)** — enable the **Accessibility** service once, and
   Ghost Care taps “Storage → Clear cache” for every app automatically during a
   cleaning session. It never touches “Clear data”, and it does nothing outside
   an active cleaning session.

Only cache is ever removed. Apps, accounts, photos and chats stay untouched.

## Features

- Scans every installed app and lists real cache sizes, biggest first
- Total reclaimable cache at a glance
- Clean one app, or “Clean all” with Auto-Clean
- Re-measures automatically after cleaning, so you see the proof
- Works on Samsung One UI and stock Android (Android 8.0+)

## Build it yourself (Android Studio)

1. Open this folder in **Android Studio** (Hedgehog or newer).
2. Let it sync — it will download the Android Gradle Plugin and dependencies.
3. Connect your Samsung phone (USB debugging on) or start an emulator.
4. Press **Run ▶**. The app installs on the device.

Command line:

```bash
./gradlew assembleDebug
# APK appears at: app/build/outputs/apk/debug/app-debug.apk
```

## Install the ready-built APK on your Samsung phone

1. Copy `app-debug.apk` to your phone (USB, WhatsApp, Drive — any way).
2. Open the APK. If asked, allow **“Install unknown apps”** for your browser/files app.
3. Install **Ghost Care**.

## Permissions (the honest picture)

There is **no permission** that lets a third-party app clear another app's cache
directly. Android reserves that for the system itself (`DELETE_CACHE` /
`CLEAR_APP_CACHE` are signature-only — no app can request them). Ghost Care
therefore asks for the only two permissions that genuinely help, and shows their
live status in its **Permissions hub**:

| Permission | Why Ghost Care needs it |
|-----------|------------------------|
| **Usage Access** | Read the real cache size of every app (Settings → Apps → Storage numbers). |
| **Accessibility (Auto-Clean)** | Tap “Storage → Clear cache” for you. Only active during a cleaning session; never touches “Clear data”. |
| **Battery optimization exemption** | Stops Samsung from killing Ghost Care during long cleans. |

Ghost Care also asks for Auto-Clean **contextually** — the moment you tap
“Clean all” without it enabled, a dialog explains why and offers to enable it.

## First-run setup (one time)

1. Open Ghost Care → **Step 1: Grant Usage Access** → find *Ghost Care* → turn it **ON**.
2. **Step 2 (optional): Enable Auto-Clean** → find *Ghost Care* → turn it **ON**.
3. **Step 3 (recommended): Allow background running** (battery exemption).
4. Tap **Start Scanning**. Done — your cache list appears.

You can revisit permissions anytime via the **🔐 Permissions** button on the main screen.

## Project structure

```
GhostCare/
├── app/src/main/java/com/ghostcare/app/
│   ├── MainActivity.kt              # scan, list, clean-all logic
│   ├── OnboardingActivity.kt        # permission setup screen
│   ├── Permissions.kt               # permission checks (shared, crash-proof)
│   ├── GhostCareApp.kt              # crash logger
│   ├── AppAdapter.kt                # app list UI
│   ├── AppInfo.kt                   # data model (real cache size)
│   └── CacheAccessibilityService.kt # Auto-Clean tap automation
├── app/src/test/java/com/ghostcare/app/
│   └── StartupCrashTest.kt          # Robolectric tests: activities, layouts, scan
└── app/src/main/res/                # layouts, theme, ghost icon
```

## Tests

`StartupCrashTest` runs the real activities on a JVM via Robolectric — `onCreate()`
executes, layouts inflate, `findViewById` resolves, the scan coroutine runs. It
exists because v1.2 force-closed on launch from a bad AppOps op string, and this
suite reproduces that crash in seconds:

```
./gradlew :app:testDebugUnitTest
```

## Privacy

Ghost Care collects nothing and sends nothing anywhere. All measurements happen
on your device. The Accessibility service only watches the Settings app, only
during a cleaning session, and only to tap “Storage” and “Clear cache”.
