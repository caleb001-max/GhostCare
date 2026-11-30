## 👻 Ghost Care v1.2 — real cache cleaner for Samsung / Android

Ghost Care finds the **real** cache size of every installed app and clears it — without ever deleting the app or your data. No fake cleaning, no fake numbers.

### ⬇️ Install

Download **`Ghost-Care-v1.2.apk`** below, then on your phone:

1. Open the file → allow **"Install unknown apps"** for your browser / file manager
2. Tap **Install** (if you have an older Ghost Care, this updates it in place and keeps your permissions)
3. Grant the 3 permissions on the first-run screen → **Start Scanning**

| Property | Value |
|---|---|
| Package | `com.ghostcare.app` |
| Version | 1.2 (versionCode 3) |
| Min Android | 8.0 (API 26) |
| Target Android | 14 (API 34) |
| Size | 5,602,382 bytes (5.3 MB) |
| SHA-256 | `d0bbc34d782730744be001e55227ce47b43e79846fe7501facafed41269d091d` |
| Signed | Debug key (see note below) |

### 🔐 Permissions (and why they exist)

There is **no permission** that lets a third-party app clear another app's cache directly — Android reserves `DELETE_CACHE` / `CLEAR_APP_CACHE` for the system itself, and no dialog exists for them. Ghost Care asks only for permissions that genuinely work:

| Permission | Purpose |
|---|---|
| **Usage Access** | Read the true cache size of every app (the same numbers Settings → Apps → Storage shows) |
| **Accessibility (Auto-Clean)** | Tap "Storage → Clear cache" for you. Active only during a cleaning session; never touches "Clear data" |
| **Battery exemption** | Stops Samsung from killing Ghost Care mid-clean |

All three have live status indicators in the in-app **🔐 Permissions** hub.

### ✨ Features

- **Real cache detection** via `StorageStatsManager.queryStatsForUid` — actual per-app cache bytes, biggest first
- **Real cache clearing** through each app's genuine Settings page (the system does the deleting)
- **Auto-Clean** — Accessibility service taps *Storage → Clear cache* for every app automatically
- **Freed-space proof** — after cleaning, a dialog reports exactly how many MB were actually freed
- **Search** to filter the app list instantly
- **Data size shown** alongside cache (e.g. `1.2 GB cache · 3.4 GB data`) so you never confuse the two
- **🧹 Clear Ghost Care's own cache** — the one cache it *can* wipe directly

### 🔧 v1.2 changes

- New **Permissions hub** with live grant status + one-tap deep links to each system screen
- **Contextual Auto-Clean prompt** — asks at the exact moment you tap "Clean all"
- **Battery optimization exemption** so Samsung doesn't kill long clean sessions

### 🔧 v1.1 changes

- Auto-Clean walks up to the nearest clickable ancestor (fixes missed taps on icon-only buttons)
- 700 ms tap debounce (no double-taps / loops)
- Full crash protection around node handling
- Handles "Clear cache? OK / Cancel" confirmation dialogs
- Added freed-space proof dialog, search box, own-cache button
- Per-app timing raised to 4 s for slower phones

### ⚠️ Known limitation

Android's cache-clearing restriction is **not fixable** by any third-party app — it's an OS security rule. Ghost Care uses the only real method: measure the true cache, then let the **system's own Settings** delete it, with Auto-Clean tapping the button for you.

### 📝 Note on signing

This build is signed with the **Android debug key**, so it's fine for installing and testing, but it is **not** a Play-Store-ready signature. If you ever install a Ghost Care build signed by a *different* key, Android will require uninstalling this one first. For distribution, generate a release keystore and build with `assembleRelease`.
