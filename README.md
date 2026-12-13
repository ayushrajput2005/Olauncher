# BOlauncher

BOlauncher is a minimal, lightweight Android launcher evolved from [Olauncher](https://github.com/tanujnotes/Olauncher). It keeps the original distraction-free workflow, gestures, and performance while adding modular customization on top of the home screen.

## Features

- **Minimal Home & App Drawer**: Fast swipe-up app drawer with keyboard auto-focus and search, left/right/down gestures, double-tap to lock, and wallpaper support.
- **Customizable Widget Canvas**: Move, resize, snap to an optional responsive grid, or freely place BOlauncher Clock, Home Apps, App List, and standard Android home-screen widgets (`AppWidgetHost`).
- **Individual Widget Appearance**: Per-widget corner radius, optional borders with selectable color and thickness, live preview, and quick reset without altering third-party widget internals.
- **Configurable Bottom Hot Corners**: Assign installed apps or shortcuts to bottom-left and bottom-right corner zones with Small, Medium, Large, and Extra Large presets adapting cleanly to both gesture and three-button navigation insets.
- **Bundled Custom Fonts**: Choose from bundled open-source sans-serif, serif, monospace, rounded, condensed, and display fonts alongside existing text scale and bold settings.
- **Optional App Drawer Blur**: Smooth hardware-accelerated background blur on Android 12+ (API 31+) with a translucent scrim fallback on API 24–30, keeping app labels sharp and widget fade transitions intact.

## Building & Testing

- **Requirements**: Android SDK Platform 36 (`compileSdk 36`, `minSdkVersion 24`, `targetSdkVersion 36`) and JDK 17.
- **Run unit tests**:
  ```bash
  ./gradlew testDebugUnitTest testReleaseUnitTest
  ```
- **Build APKs**:
  ```bash
  ./gradlew assembleDebug assembleRelease
  ```
  Release signing reads from environment variables (`BOLAUNCHER_STORE_FILE`, `BOLAUNCHER_STORE_PASSWORD`, `BOLAUNCHER_KEY_ALIAS`, `BOLAUNCHER_KEY_PASSWORD`) or `~/.android/bolauncher-signing.properties` outside the repository.

## Attribution & License

- **License**: [GNU GPLv3](LICENSE) — BOlauncher is free, open-source software based on [Olauncher](https://github.com/tanujnotes/Olauncher).
- **Fonts**: Open-source bundled typefaces and their respective licenses are documented in [docs/FONTS_LICENSES.md](docs/FONTS_LICENSES.md).
