# Frequently Used Apps Widget & App Drawer

A standalone Android app (Android 9+ / API 28+, targeting API 35) providing a **Microsoft Launcher–style Frequently Used Apps widget** and a matching **App Drawer** for Pixel Launcher and other third-party home screens.

## Features

### Frequently Used Apps Widget
- **Recency-decayed launcher ranking**: Ranks apps by combining Android's `UsageStatsManager` history, local persisted launch history, and immediate widget-tap feedback using a 14-day exponential half-life. Optionally restricts counting to home-launcher and widget launches (`launcherLaunchesOnly`) so app-to-app switches and background automation do not skew results.
- **Scrollable & static grid modes**: Toggle between a scrollable `GridView` and a non-scrollable static row layout sized cleanly to the widget bounds without launcher swipe interception.
- **Quick controls**: Show more / show less (`2` rows vs. full list), reverse order, refresh now, and an inline overflow menu.
- **Customizable appearance**: Auto (`3–7`) or fixed column counts, show/hide icon labels, hidden apps filter, light/dark/system theme, and adjustable card opacity.

### App Drawer
- **Standalone launcher icon**: Exposes a separate `App Drawer` launcher entry (6-dot circular icon) with an isolated `taskAffinity` so pressing Back returns directly to your home screen rather than the widget settings screen. Can be configured in settings to open either the built-in Microsoft-style drawer or Pixel UI's / your default launcher's native app drawer.
- **Fast navigation**: Real-time search bar, right-edge A–Z quick-jump index bar, and A–Z, Most used, and Install date sorting.
- **Folders & grid layout**: Create custom folders with 2×2 preview icons and choose between `4`, `5`, or `6` columns.
- **Hidden apps vault**: Hide apps from the drawer (automatically hidden from the widget too) with an optional Biometric / device PIN lock.
- **Long-press app actions**: App shortcuts, add to folder, hide app, app info, and uninstall.
- **Android 15+ Private Space integration**: Natively integrates with Private Space when the app holds `ROLE_HOME`. Because Android restricts listing Private Space apps to the system's default home launcher (`ROLE_HOME`), an informational card with quick shortcuts to Private Space settings and the home screen is displayed when another launcher is active.

## Installation & Permissions

1. Build or download the APK and install it on your device (`minSdk 28`).
2. Open **Frequently Used Apps** and tap **Grant Usage Access**.
   - On Android 13+ sideloaded installs, if Usage Access is disabled under *Restricted settings*, open **App Info → ⋮ → Allow restricted settings** first, then grant Usage Access.
   - Or grant via ADB:
     ```bash
     adb shell appops set com.frequentapps.widget GET_USAGE_STATS allow
     ```
3. Long-press your home screen → **Widgets** → **Frequently Used Apps** to place the widget.
4. **Tip — Clean dock icon without a shortcut badge**: To place the unbadged 6-dot **App Drawer** icon in your dock, drag the standalone **App Drawer** icon directly from your launcher's app drawer instead of using the in-app *Pin shortcut* button (Android adds a small app badge to pinned shortcuts created via `ShortcutManager`).

## Building from Source

### Prerequisites
- JDK 17 or newer
- Android SDK Platform 35 & Build-Tools 35.0.0 (installed automatically by Gradle/AGP when `ANDROID_HOME` is configured)

### Standard Gradle build
```bash
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Helper scripts
- `./scripts/build.sh [gradle-tasks...]` — runs `./gradlew` (defaults to `assembleDebug`) and automatically applies `-Pandroid.aapt2FromMavenOverride=...` on `aarch64` Linux hosts when `AAPT2_OVERRIDE` is set.
- `./scripts/install.sh` — installs `app-debug.apk` to a connected device via `adb install -r`.
- Optional local overrides (such as custom SDK/JDK/ARM64 `aapt2` paths) can be placed in a gitignored `scripts/env.local.sh` exporting `ANDROID_ENV_DIR` or `AAPT2_OVERRIDE`.

## Project Structure

```text
app/src/main/java/com/frequentapps/widget/
├── data/      # Preferences, persisted launch history, usage repository
├── drawer/    # App Drawer UI, native Pixel drawer launcher, folders, A-Z index bar, hidden apps, Private Space helper
├── model/     # Shared data models and widget configuration
├── ranking/   # Usage event aggregation, recency-decayed ranker, widget layout calculator
├── ui/        # Widget configuration activity, preview list, hidden apps dialog
└── widget/    # AppWidgetProvider, RemoteViewsService, icon cache, WorkManager sync
```

## License

Licensed under the [MIT License](LICENSE).
