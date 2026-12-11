# Olauncher Architecture

This document summarizes the baseline architecture of Olauncher (`versionCode 117`, `v6.11.5`) prior to the custom feature expansion.

## Module & Build Configuration

- **Single-module Android app** (`:app`), namespace `app.olauncher`, `applicationId "app.olauncher"` (`.debug` suffix for debug builds).
- **SDK / Toolchain**:
  - `compileSdk 36`, `minSdkVersion 24`, `targetSdkVersion 36`
  - Java / Kotlin JVM target 17 (`kotlin-android`, ViewBinding, BuildConfig)
  - Gradle `8.11.1`, Android Gradle Plugin `8.9.1`, Kotlin `2.1.20`
- **Key dependencies**: `androidx.appcompat`, `androidx.core:core-ktx`, `androidx.recyclerview`, `androidx.lifecycle:lifecycle-viewmodel-ktx`, `androidx.navigation:navigation-fragment-ktx`, `androidx.work:work-runtime-ktx`, `com.google.android.material:material`, `junit`.

## Manifest & System Integration (`AndroidManifest.xml`)

- **`MainActivity`**: Registered with `ACTION_MAIN` and categories `HOME`, `DEFAULT`, and `LAUNCHER`. Uses `launchMode="singleTask"`, `excludeFromRecents="true"`, `configChanges="uiMode"`, and `windowSoftInputMode="stateAlwaysHidden"`.
- **`PinItemActivity`**: Translucent activity handling `CONFIRM_PIN_SHORTCUT` and `CONFIRM_PIN_APPWIDGET` (shortcuts supported via `LauncherApps.PinItemRequest`).
- **`FakeHomeActivity`**: Disabled by default; temporarily toggled in `resetDefaultLauncher()` to prompt the system home chooser.
- **`DeviceAdmin`**: Legacy device-admin screen-lock receiver (`BIND_DEVICE_ADMIN`) for pre-Android 9 devices.
- **`MyAccessibilityService`**: Runs in `:serviceProcess` (`BIND_ACCESSIBILITY_SERVICE`) to perform `GLOBAL_ACTION_LOCK_SCREEN` on Android 9+ when double-tap-to-lock is enabled.

## Activity, ViewModel & Navigation

- **`MainActivity`** (`activity_main.xml`) hosts a `NavHostFragment` (`nav_graph.xml`) with three destinations:
  1. `mainFragment` (`HomeFragment`) — start destination
  2. `appListFragment` (`AppDrawerFragment`)
  3. `settingsFragment` (`SettingsFragment`)
- **`MainActivity` lifecycle responsibilities**:
  - Applies `Prefs.textSizeScale` via `Configuration.fontScale` in `attachBaseContext`.
  - Applies `AppCompatDelegate.setDefaultNightMode(prefs.appTheme)`, `R.style.BoldFontOverlay`, and `R.style.NoAnimationOverlay` (on e-ink devices or when system animations are disabled).
  - Enforces portrait orientation on phones (`setupOrientation()`), sets `FLAG_LAYOUT_NO_LIMITS`, registers `LauncherApps.Callback` for shortcut updates and `ACTION_PROFILE_AVAILABLE`/`UNAVAILABLE` on Android 15+ for Private Space.
  - Pops back to `mainFragment` on `onStop()`, `onUserLeaveHint()`, and `onNewIntent()`.
  - Periodically recreates the activity every 4 hours or on theme mismatch (`restartLauncherOrCheckTheme()`).
- **`MainViewModel`** (`AndroidViewModel`):
  - Loads installed apps, pinned shortcuts, and Private Space apps on `Dispatchers.IO` via `Utils.kt` (`getAppsList`, `getPrivateSpaceApps`).
  - Launches apps and pinned shortcuts via `LauncherApps`.
  - Computes daily Digital Wellbeing foreground usage on `Dispatchers.IO` via `EventLogWrapper`.
  - Enqueues/cancels periodic `WallpaperWorker` (`WorkManager`, 4-hour interval).
  - Coordinates UI events via `MutableLiveData` and `SingleLiveEvent`.

## Home Screen (`HomeFragment` / `fragment_home.xml`)

`HomeFragment` uses a transparent `FrameLayout` (`mainLayout`) rendered directly over the system wallpaper (`windowShowWallpaper = true`, `windowBackground = @android:color/transparent`):

- **`lock`**: `1dp` `FrameLayout` target clicked programmatically for accessibility screen locking.
- **`dateTimeLayout`**: Contains `TextClock` (`clock`) and `TextView` (`date`, showing `"EEE, d MMM"` plus battery percentage when status bar is hidden). Tap launches configured clock/calendar apps; long-press reassigns them via `AppDrawerFragment`.
- **`tvScreenTime`**: Top corner Digital Wellbeing usage label (`PACKAGE_USAGE_STATS`).
- **`homeAppsLayout`**: Centered or bottom-aligned vertical list of `0..8` pinned home app/shortcut slots (`homeApp1`..`homeApp8`), aligned via `prefs.homeAlignment` and `prefs.homeBottomAlignment`.
- **`firstRunTips` / `setDefaultLauncher`**: Bottom onboarding and default-launcher prompts.

## Gesture System

- **`OnSwipeTouchListener`**: Attached to `binding.mainLayout`. Wraps `GestureDetector.SimpleOnGestureListener` (`SWIPE_THRESHOLD = 100`, `SWIPE_VELOCITY_THRESHOLD = 100`) to detect:
  - Swipe left / right → configurable swipe apps (default Camera / Dialer)
  - Swipe up → opens `AppDrawerFragment`
  - Swipe down → expands notification drawer (`StatusBarManager` reflection)
  - Double tap → locks screen
  - Long press → opens `SettingsFragment`
  - Single tap → triggers message checks (`MainViewModel.checkForMessages`)
- **`ViewSwipeTouchListener`**: Attached to `homeApp1..homeApp8` so directional swipes on pinned home apps still work while taps launch the item and long presses open `AppDrawerFragment` to reassign or rename the slot.

## Application Drawer & Search (`AppDrawerFragment`, `AppDrawerAdapter`)

- Displays sorted `AppModel` items (`AppModel.App`, `AppModel.PinnedShortcut`, and Android 15+ `AppModel.PrivateSpaceHeader`).
- Uses `AppSearchMatcher.appLabelMatches()` for case-insensitive substring matching with diacritic and separator normalization.
- Supports auto-launch on single match (suppressed for leading space, `!` DuckDuckGo search, and CJK IME composition), inline long-press actions (Uninstall/Remove, Rename, Hide/Show, App Info), and pull-down overscroll at top to return home.

## Settings & Persistence (`Prefs`, `SettingsFragment`, `styles.xml`)

- **`Prefs`**: Backed by `SharedPreferences("app.olauncher", 0)`. Stores home app slots (1–8), swipe apps, clock/calendar/screen-time app shortcuts, alignment, date/time visibility, theme, `textSizeScale`, `boldFont`, `dailyWallpaper`, `hiddenApps`, and rename labels.
- **`SettingsFragment`**: Renders translucent grouped cards (`Home screen`, `Appearance`, `Gestures`) with `PopupMenu`s and `OlDialog` (with Android 12+ `WindowBlur`).
- **Typography**: `textSizeScale` scales `Configuration.fontScale`; `boldFont` applies `R.style.BoldFontOverlay` (`mainFontFamily = sans-serif` instead of `sans-serif-light`), both recreating `MainActivity`.
