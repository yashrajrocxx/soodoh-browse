<div align="center">
  <img src="docs/assets/cohra-logo.svg" alt="Cohra browser logo" width="112" height="112" />
  <h1>Cohra</h1>
  <p>
    Fast, minimal, privacy-first Android browser built on the full <strong>Chromium 158</strong> engine (via <strong>Cefrium</strong>),
    pure <strong>Jetpack Compose</strong> UI, and native Rust <strong>adblock-rust</strong> content blocking.
  </p>
  <p>
    <strong>v0.7-beta</strong> &middot; Android 10+ (<code>arm64-v8a</code>) &middot; Chromium 158 + Rust Shields
  </p>
</div>

---

## Engine Architecture

**Cohra** (`com.cohra.browser`) embeds a **full Chromium 158 rendering engine** through **Cefrium 0.24.1** (`minSdk 29`, `targetSdk 37`, `arm64-v8a`), paired with a pure Jetpack Compose interface (zero Material3 overhead) and native Rust content blocking via `adblock-rust` `0.14.0`.

## What's New in v0.7-beta

### Cohra Rebrand & 12 Dynamic App Icons
* Completed the full rebrand from `soodoh-browse` to **Cohra** (`com.cohra.browser`, `cohra://` internal URLs, `libcohra_adblock.so`, updated wordmark and launcher assets).
* Added a dynamic **App Icon picker** (**Settings → Appearance**) in a balanced 4×3 grid with 12 adaptive icons and Material You monochrome support: **Cohra**, **Obsidian**, **Alabaster**, **Adaptive**, **Dot Matrix**, **Blocks**, **Eclipse**, **Blueprint**, **Cyber**, plus 3 new **Mascot** editions (**Mascot Dark**, **Mascot Brand**, **Mascot Light**).

### Adaptive Pixel-Diorama Home Widgets (All 9 Layouts)
* Redesigned **Ad shield**, **Digital clock**, and **Calendar** across all three sizes (**Compact**, **Square**, **Wide**) on crisp paper/obsidian surfaces with zero muddy background washes.
* **Ad shield:** pixel-snapped `12×10` mascot alongside a flat-top `11×12` two-tone tactical shield, live blocked count, rule count, active shimmer rail (Wide), and sleepy paused state.
* **Digital clock:** dynamic time-of-day skies (**Morning**, **Day**, **Evening**, **Night**) with an animated pixel sun or crescent moon + twinkling stars, horizon ridge (Wide), `AM`/`PM` badge, pulsing colon, and stepped seconds rail.
* **Calendar:** bound tear-off orange header with cream binding pegs, weekend sparkle stars, peeking brand mascot, month progress rail, `M–S` weekday strip, and full numbered month grid (Wide).
* Performance & polish: removed off-screen infinite animations on non-animated sizes, switched Calendar updates to exact next-midnight wakeups, deduplicated lifecycle observers, hoisted shapes/labels, reused clock `Calendar` + zero-alloc `TWO_DIGITS` lookup, and elevated dark-mode inner stage contrast.

### Smart Native Dark Webpages
* Added a zero-site-list native **Dark webpages** engine (`CohraDarkWebEngine`) powered by Chromium 158's CIELAB Auto Dark (`Emulation.setAutoDarkModeOverride`) with an isolated-world multi-signal viewport probe.
* Automatically skips native dark sites, `color-scheme: only light` pages, and interactive canvas apps; supports persisted per-site **Auto / On / Off** overrides from the page menu.

### Reader Mode & Typography Controls
* Added built-in **Reader Mode** (`CohraReaderEngine` + bundled `Readability.js`) with clean article sanitization and a dedicated `ReaderModeOverlay`.
* Supports **Dark / Light / Sepia** themes, **Sans / Serif / Mono** typefaces, and adjustable text size (`85%`–`140%`).

### Per-Site Controls, Site Info Sheet & Desktop Mode
* Added a unified **Site Info sheet** (`SiteInfoSheet`) exposing connection status, per-site **Shields** toggle, **Dark webpages** override, **Desktop/Mobile** mode, **Permissions** (`CohraSitePermissions`), and **Zoom** (`CohraZoomManager` + global force-enable zoom override).
* Reworked **Desktop site** mode to be mobile-first and per-site persistent (saving explicit desktop/mobile overrides cleanly per domain without hardcoded site rewrites, reloading bypassing cache with proper Client Hints).

### Privacy, Security & Speed Settings
* **HTTPS-Only Mode** (`CohraHttpsOnlyManager`) with a clean warning/continue fallback screen (`HttpsFallbackScreen`).
* **Secure DNS (DoH)** (`CohraDnsConfig`) with **System (Auto)**, **Cloudflare**, **Quad9**, **NextDNS**, and **Custom** template presets.
* **Safe Browsing** selector (**Off / Standard / Enhanced**, default **Standard**) wired to Chromium's `SafeBrowsingBridge` and `PrefService`.
* **Preload Pages** selector (**Off / Standard / Extended**, default **Extended**) wired to Chromium's `PreloadPagesSettingsBridge`, `PrefService`, and `WarmupManager` preconnect predictor.
* **Private Tab Lock** (`CohraPrivateLockManager`) requiring biometric/PIN unlock after backgrounding when enabled.
* Fixed `PrefService.hasPrefPath` skipping default-valued Chromium prefs on cold start (`async_dns.enabled`, `net.network_prediction_options`, `worker.service_worker_auto_preload_enabled`, `safebrowsing.enabled`/`enhanced`), committed Preload/Safe Browsing choices synchronously for restart durability, removed non-existent Chromium 158 flags, and enabled verified-present flags (`ignore-gpu-blocklist`, `CacheControlNoStoreEnterBackForwardCache`, `Prerender2FallbackPrefetchSpecRules`, `Prerender2WarmUpCompositor`, `PreconnectFromKeyedService`, `PrewarmDefaultSearchEngine`, `HttpDiskCachePrewarming`, `HappyEyeballsV3`, `UseDnsHttpsSvcb`, `CompressionDictionaryTransport`, and `SpareRendererForSitePerProcess` on 4 GB+ devices).

### Background Audio, Search Chips & Smoothness Fixes
* Added **Background audio playback** (`CohraMediaPlaybackService`) with MediaSession controls, strict Private-tab masking, and hibernation protection for active audio tabs.
* Added contextual **Quick Search Chips** (`CohraSearchChips`) and restored instant tab opening/switching/closing animations matching `v0.6-beta`.
* Refined the **1 dp hairline loading line**, wired live `WindowInsetsAnimationCompat` IME composer resizing smoothly into Chromium's viewport, and fixed `theme-color` sampling below default page margins.
* Added reduced-allocation challenge checks in `AdBlockFilterManager` and memory-trim cleanup across `ExtensionsManager`, `FaviconCache`, and preconnect caches.

### Redesigned Internal Pages (`cohra://info` & `cohra://offline`)
* Rebuilt `/info` and `/offline` with a much larger, smoother, battery-safe animated `12×10` pixel mascot (tap-to-hop spring physics, squash & stretch, stepped pixel ripple, double-blink, subtle gaze, stepped signal bars on `/offline`, pauses when hidden, respects `prefers-reduced-motion`).
* Minimal, theme-matched alabaster/obsidian + signal-orange layouts with zero duplicate version/engine rows.

### Real-Device ART Baseline Profile & Unit Tests
* Generated fresh **ART Baseline & Startup Profiles** (`22,104` rules each) on Android 17 (`CPH2707`), baked directly into `assets/dexopt/baseline.prof` and used by R8 for DEX layout optimization across all Android 10+ devices.
* Added 9 JVM unit test suites covering Dark Web, Secure DNS, HTTPS-Only, Media Playback, Private Lock, Reader Sanitizer, Search Chips, Site Permissions, and Zoom.

## Previous Releases

<details>
<summary><strong>v0.6-beta</strong> — Pixel-Minimalism Widgets, Minimal Custom Tabs, Cloudflare Fix, Extensions Redesign</summary>

* Added pixel-minimalism Clock, Ad shield, and Calendar widgets, widget gradient toggle, and unified Widgets picker sheet.
* Redesigned `LinkViewerActivity` into minimal top-bar-only chrome with adaptive status/toolbar luminance and tap-to-copy URL pill.
* Fixed Cloudflare Turnstile / anti-bot challenge loops by preserving native `Sec-CH-UA` GREASE headers and bypassing ad-blocker/cosmetic hooks on challenge infrastructure.
* Streamlined `ExtensionsScreen` with Chrome Web Store launcher card, local `.zip`/`.crx` installs, and immediate injected install button.
* Added 4096-bit RSA PKCS12 release signing and Compose lifecycle/immutability optimizations.

</details>

<details>
<summary><strong>v0.5-beta</strong> — Redesigned Settings, Idle GPU/Battery Cuts & Engine Reliability</summary>

* Replaced the single-scroll settings list with a categorized Settings hub (**Personalize**, **Browsing & shield**, **System**) with animated horizontal sub-page navigation.
* Moved press scales, bottom sheet drags, tab switcher swipes, switches, and Speed Dial drag offsets into draw/layout phases to eliminate per-frame recompositions.
* Paused Home shimmer wallpaper when covered by webpages or overlays and fixed swipe-down sheet dismissal velocity/snap-back.
* Fixed `intent://` self-redirect loops via `FLAG_ACTIVITY_REQUIRE_NON_BROWSER` and scoped `$removeparam` strictly to `GET`/`HEAD`.

</details>

<details>
<summary><strong>v0.4-beta</strong> — Adaptive Top Tab Bar, Cross-Folder Drag & Drop, Live Widget Resizing</summary>

* Added adaptive translucent top tab bar matching website theme colors, drag-and-drop across Grid/List layouts and across Speed Dial folders, and smooth spring widget resizing.
* Added side-panel extension fallback, native popup bridge, redesigned offline companion screen, and tightened R8 code shrinking.

</details>

<details>
<summary><strong>v0.3-beta</strong> — Cefrium 0.24.1, Manifest V3 Extensions, Native Chromium Downloads</summary>

* Upgraded to Cefrium `0.24.1` with Manifest V3 `.zip`/`.crx` + Chrome Web Store extension support, floating extension popups, and pinned menu strip.
* Switched to Chromium's native `CefriumDownloadClient` with Android shade progress notifications and inline Rename/Share/Retry/Delete controls.
* Added internal info/offline pages, runtime site permissions, Accept-Language sync, per-site Shields allowlist, and homepage wallpapers.

</details>

<details>
<summary><strong>v0.2-beta</strong> — Custom Tabs, Tab Manager, Shared Bookmarks/Speeddials, Fullscreen Video</summary>

* Added `LinkViewerActivity` + Custom Tabs service, 2-column `VerticalTabSwitcher`, shared `FolderCollectionSheet`, grouped 3-dot bottom sheet, History grouping/clear ranges, pull-to-refresh, and landscape fullscreen video.

</details>

## Core Features

- **Full Chromium 158 runtime**: Independent rendering, media codecs, HTTP/3 (QUIC), BackForwardCache, Prerender2, Zstd, DNS-over-HTTPS, WebRTC LAN IP leak protection, and hardware-accelerated compositing (`--in-process-gpu` + `ignore-gpu-blocklist`).
- **Pure Jetpack Compose UI**: Custom design tokens (`Inter`, hairline borders, light and dark themes), zero Material3 overhead, draw-phase animations, and real-device ART Baseline Profile.
- **Built-in ad & tracker shields (`adblock-rust 0.14.0`)**: Network-level blocking, `$removeparam` URL tracking stripping on Chromium's IO thread, CSS cosmetic element hiding via `document.adoptedStyleSheets`, configurable built-in lists, custom URLs, and per-line user rules.
- **RAM and battery hygiene**: RAM-tier-aware browser and renderer caps (`<= 3.5 GB`, `4–5 GB`, `6 GB+`), configurable tab hibernation timeout (`5m` to `7d`), renderer crash auto-recovery, bounded caches, and memory-trim hooks.
- **Browser essentials**: Manifest V3 extensions, Custom Tabs, Reader Mode, Smart Dark Webpages, Site Info sheet, per-site Desktop/Zoom/Permissions/Shields, Private tabs with biometric lock, background audio playback, tab archive, find-in-page, SSL error dialog, context menu sheet, link long-press peek preview, and live diagnostics in **Settings → About**.

## Default Filter Lists

Configured inside **Settings → Privacy & shield → Filter lists & rules**:

| List | Default | Purpose |
| --- | --- | --- |
| EasyList | Enabled | Primary international ad-blocking rules |
| EasyPrivacy | Enabled | Trackers, analytics, and telemetry beacons |
| uBlock Origin Filters | Enabled | Core ads, anti-adblock, and cosmetic fixes |
| uBlock Origin Privacy | Enabled | Extra tracking parameter and privacy rules |
| AdGuard Mobile Ads | Enabled | Mobile banners, sticky bars, and interstitials |
| Peter Lowe's List | Enabled | Compact curated ad and tracker host list |
| Fanboy's Annoyance List | Disabled | Cookie notices, newsletter popups, and widgets |

Custom ABP/uBlock filter list URLs and per-line custom user rules are supported alongside an offline baseline list bundled in `app/src/main/assets/adblock_baseline.txt`.

## Benchmarks & Footprint

Measured from `v0.7-beta` release builds on an `arm64-v8a` Android test device (`CPH2707`):

| Metric | Measured Value |
| --- | --- |
| Cold launch (`am start -W`, `TotalTime`, `speed-profile`) | **`337 ms`** (`376 ms` pre-bump, down from `932 ms`) |
| Janky frames (`dumpsys gfxinfo`) | **`0.29%`** (`8 / 2,773` frames) |
| Frame / GPU latency (50th / 99th) | `14 ms / 21 ms` (GPU: **`8 ms / 12 ms`**) |
| Settled memory (`TOTAL PSS`) | `127 MB` (Home) / `165 MB` (engine warm) |
| Release APK size (`arm64-v8a`, R8 full mode) | `117 MB` (Chromium 158 + native codecs + Rust shields) |
| Native Rust shield library (`libcohra_adblock.so`) | `2.9 MB` (stripped, `opt-level = 3`, `lto = "fat"`, `panic = "abort"`) |
| Embedded ART Baseline Profile (`assets/dexopt/baseline.prof`) | `15.7 KB` (`22,104` rules, portable across all Android 10+ devices) |
| Compiled filter set (default enabled lists) | `~164k` rules |
| Per-host cosmetic cache cap | `48` hosts (LRU, cleared on memory trim) |
| HTTP disk cache cap (6 GB+ / 4–5 GB / ≤ 3.5 GB) | `100 MB` / `64 MB` / `48 MB` |
| Max live browsers / renderer cap (6 GB+ / 4–5 GB / ≤ 3.5 GB) | `6 / 4` · `3 / 2` · `2 / 2` |

## Build & Install

Prerequisites:
- JDK 17 or newer (release built with JDK 25)
- Android SDK with `compileSdk 37.2`, Build Tools `37.0.0`, and NDK `28.2.13676358`
- Optional: `keystore.properties` in the project root pointing to your PKCS12 release keystore (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
- Optional: Rust toolchain with `aarch64-linux-android` target (only needed to recompile `libcohra_adblock.so`; a prebuilt `.so` is checked into `app/src/main/jniLibs/arm64-v8a/`)

```bash
# Optional: regenerate ART Baseline & Startup Profiles on a connected Android 10+ device
./gradlew :app:generateReleaseBaselineProfile

# Run unit tests & build arm64-v8a release APK (merges committed Baseline Profile)
./gradlew :app:testDebugUnitTest :app:assembleRelease

# Install via adb
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Releases

Prebuilt `arm64-v8a` beta APKs are published on [GitHub Releases](https://github.com/yashrajrocxx/cohra-browser/releases).

## Credits & Thanks

- **[Brave Software (`adblock-rust`)](https://github.com/brave/adblock-rust)**: Fast, memory-efficient Rust ad-blocking and cosmetic filtering engine (`adblock` crate `0.14.0`, MPL-2.0) powering Cohra Shields.
- **[Cefrium](https://cefrium.com)**: Android Chromium 158 embedding runtime powering full desktop-grade web rendering, media codecs, and resource interception.
- **Filter list maintainers**: EasyList, EasyPrivacy, uBlock Origin (`uAssets`), AdGuard Filters, Peter Lowe's Ad and Tracking Server List, and Fanboy's Annoyance List.
- **[Mozilla Readability](https://github.com/mozilla/readability)**: Article extraction library powering Reader Mode.
- **[Inter](https://rsms.me/inter/)**: UI typeface.

## Versioning & License

`Cohra` is currently in active beta (`v0.7-beta`).
