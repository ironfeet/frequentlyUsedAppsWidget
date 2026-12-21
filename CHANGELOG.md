# Changelog

All notable changes to this project will be documented in this file.

## [0.0.1] - 21-12-2026

### Added
- **Frequently Used Apps Widget:** Microsoft Launcher–style widget with recency-decayed launch-frequency ranking (`UsageStatsManager` + persisted local history + instant widget-tap feedback), optional launcher-only counting mode, scrollable and non-scrollable static grid modes, show more / show less, reverse order, hidden apps filtering, auto (`3–7`) or fixed columns, light/dark/system theme, adjustable card opacity, and inline overflow menu.
- **Orientation-Independent Static Widget:** Builds both portrait and landscape `RemoteViews` with `SizeF` mapping and compact WebP icons so background refreshes during landscape apps never shrink the portrait home screen widget.
- **App Drawer:** Standalone 6-dot `App Drawer` launcher icon with isolated `taskAffinity`, A–Z quick-jump index bar, real-time search, A–Z / Most used / Install date sorting, custom folders with 2×2 preview icons, hidden apps vault with optional Biometric/PIN lock, long-press app actions, Android 15+ Private Space integration, and a toggle to open either the built-in drawer or Pixel UI's / default launcher's native app drawer.
- **CI & Security:** CodeQL (`java-kotlin`, `security-extended,security-and-quality`), automated build/unit-test checks (`check-build.yml`), and tag-driven GitHub Releases (`release.yml`).
