<div align="center">
  <img src="docs/assets/soodoh-logo.svg" alt="soodoh-browse logo" width="112" height="112" />
  <h1>soodoh-browse</h1>
  <p>
    Fast, minimal Android browser built on the full <strong>Chromium 158</strong> engine (via <strong>Cefrium</strong>),
    pure <strong>Jetpack Compose</strong> UI, and native Rust <strong>adblock-rust</strong> content blocking.
  </p>
  <p>
    <strong>v0.7-beta</strong> &middot; Android 10+ (<code>arm64-v8a</code>) &middot; Chromium 158 + Rust Shields
  </p>
</div>

---

## Engine Architecture

`soodoh-browse` embeds a **full Chromium 158 rendering engine** through **Cefrium 0.24.1** (`minSdk 29`, `targetSdk 37`, `arm64-v8a`), paired with a pure Jetpack Compose interface (zero Material3 overhead) and native Rust content blocking via `adblock-rust` `0.14.0`.

## What's New in v0.7-beta

### Cohra Mascot Icons & Adaptive Pixel Widgets
* Added 3 new **Mascot launcher icon** options (**Mascot Dark**, **Mascot Brand**, **Mascot Light**) with full Android adaptive safe-zone geometry and Material You monochrome icon support (12-icon 4×3 picker grid).
* Redesigned all 3 Home widgets (**Ad shield**, **Digital clock**, **Calendar**) across all sizes (**Compact**, **Square**, **Wide** — 9 adaptive layouts) on clean paper/obsidian surfaces with crisp pixel-snapped mascots, a flat-top `11×12` tactical shield, time-of-day skies (Morning/Day/Evening/Night with sun/moon & twinkling stars), tear-off calendar pegs, weekend sparkles, and exact next-midnight wakeups.
* Removed wasted off-screen animations, deduplicated lifecycle observers, hoisted shapes/labels, and optimized dark-mode contrast.

### Redesigned Internal Pages (`/info` & `/offline`)
* Larger, smoother, battery-safe animated `12×10` pixel mascot (tap-to-hop physics, double-blink, subtle gaze, stepped signal bars on `/offline`, pauses when hidden, respects reduced motion) with minimal duplicate-free layouts.

### Engine Speed, Preloading Fixes & ART Baseline Profile
* Fixed `PrefService.hasPrefPath` skipping default-valued Chromium prefs on cold start (`async_dns.enabled`, `net.network_prediction_options`, `worker.service_worker_auto_preload_enabled`, `safebrowsing.enabled`/`enhanced`) and persisted **Preload Pages** / **Safe Browsing** choices reliably across restarts via `.commit()`.
* Removed non-existent Chromium 158 flags and enabled verified-present switches/features (`ignore-gpu-blocklist`, `CacheControlNoStoreEnterBackForwardCache`, `Prerender2FallbackPrefetchSpecRules`, `Prerender2WarmUpCompositor`, `PreconnectFromKeyedService`, `PrewarmDefaultSearchEngine`, `HttpDiskCachePrewarming`, `HappyEyeballsV3`, `UseDnsHttpsSvcb`, `CompressionDictionaryTransport`, and `SpareRendererForSitePerProcess` on 4 GB+ devices) plus `WarmupManager` preconnect predictor warm-up.
* Reduced per-request allocations in `AdBlockFilterManager.isChallengeInfrastructure`.
* Generated fresh real-device **ART Baseline & Startup Profiles** (`22,104` rules each) on Android 17, baked directly into `assets/dexopt/baseline.prof` for faster cold starts on all Android devices.

### Previous (v0.6-beta)

### Pixel-Minimalism Home Widgets & Calendar
* Redesigned **Digital clock** and **Ad shield** widgets across all three sizes (**Compact**, **Square**, **Wide**) with a custom 5×7 dot-matrix renderer, monospace micro-labels, and layered warm accent atmospheric gradients.
* Added a new **Calendar** widget in all three sizes (**Compact** 7-dot week progress strip, **Square** 7-column pixel month grid with pulsing today dot, **Wide** full numbered month calendar with ISO week & day-of-year counters).
* Replaced the Ad shield equalizer visual with security-native pixel animations: a scanning 9×10 **Pixel Shield Crest** (Compact), a **Pixel Packet Firewall** that intercepts incoming tracker dots against an orange shield wall (Square & Wide), and a 24-dot **Protective Perimeter Ring** (Wide).
* Removed all top-right accent dots from widgets, fixed ISO-8601 week numbering (`WeekFields.ISO`), and fixed the Wide Clock seconds ring spacing.
* Added **Settings → Appearance → Homepage → Widget gradients** to toggle widget atmospheric glows on or off (with `drawWithCache` GPU shader caching and render-thread alpha modulation).
* Rebuilt the **Widgets** bottom sheet with an Appearance-matched neutral sliding segmented selector (**Compact · Square · Wide**) and full-size, unclipped widget preview stages.
* Strictly gated all widget animations and 1-second clock/calendar ticks on Home visibility, Activity `RESUMED` lifecycle, and reduced-motion settings—zero background ticks or frame callbacks behind webpages or overlays.

### Minimal External Link Viewer & Cloudflare CAPTCHA Fix
* Redesigned `LinkViewerActivity` (Android Custom Tabs / external link viewer) into a minimal **top-bar-only** chrome with adaptive status/toolbar luminance, tap-to-copy URL identity pill + floating toast, and clean edge-to-edge padding.
* Fixed Cloudflare Turnstile / "Verify you are human" verification loops by preserving Chromium's native `Sec-CH-UA` GREASE brand on mobile tabs, removing synthetic GREASE overrides on desktop tabs, and bypassing ad-blocker/cosmetic hooks on challenge infrastructure (`challenges.cloudflare.com`, `/cdn-cgi/challenge-platform/`, `hcaptcha.com`, `recaptcha.net`).

### Redesigned Extensions Manager & Instant Chrome Web Store Installs
* Streamlined `ExtensionsScreen`: removed the cluttered header Install button and manual URL text field, added a direct **Chrome Web Store** launcher card, kept local `.zip`/`.crx` archive loading pinned at the bottom, and replaced the cramped inline delete buttons with a full-width 50/50 **Cancel / Remove** confirmation bar.
* Fixed the injected Chrome Web Store **Add to Soodoh** button so it renders immediately (via `onDocumentAvailable` + `requestAnimationFrame`-throttled `MutationObserver`) whether signed in or signed out of Google.

### Compose & UI Polish
* Removed the orange accent border from the floating bottom bar center pill, cleaned up recessed non-active top tab styling, and verified Grid/List drag-and-drop & live widget resizing.
* Applied Compose & Kotlin performance optimizations: `collectAsStateWithLifecycle()` on engine flows, atomic `StateFlow.update` mutations, `@Immutable` state annotations, and `contentType` hints across lazy lists.
* Signed release builds with a dedicated 4096-bit RSA PKCS12 release keystore and stripped extraneous APK metadata for a leaner release package.

## Previous Releases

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
* Added `soodoh://info` and `soodoh://offline` internal pages, runtime site permissions, Accept-Language sync, per-site Shields allowlist, and homepage wallpapers.

</details>

<details>
<summary><strong>v0.2-beta</strong> — Custom Tabs, Tab Manager, Shared Bookmarks/Speeddials, Fullscreen Video</summary>

* Added `LinkViewerActivity` + `SoodohCustomTabsService`, 2-column `VerticalTabSwitcher`, shared `FolderCollectionSheet`, grouped 3-dot bottom sheet, History grouping/clear ranges, pull-to-refresh, and landscape fullscreen video.

</details>

## Core Features

- **Full Chromium 158 runtime**: Independent rendering, media codecs, HTTP/3 (QUIC), BackForwardCache, DNS-over-HTTPS (automatic), WebRTC LAN IP leak protection, and hardware-accelerated compositing (`--in-process-gpu`).
- **Pure Jetpack Compose UI**: Custom design tokens (`Inter`, hairline borders, light and dark themes), zero Material3 overhead, and draw-phase animations synced to display refresh.
- **Built-in ad and tracker shields (`adblock-rust 0.14.0`)**: Network-level request blocking, `$removeparam` URL tracking stripping on Chromium's IO thread, page-specific and generic CSS cosmetic element hiding via `document.adoptedStyleSheets`, configurable built-in lists, custom URLs, and per-line user rules.
- **RAM and battery hygiene**: RAM-tier-aware browser and renderer caps (`<= 3 GB`, `<= 5 GB`, `> 5 GB`), configurable tab hibernation timeout (`5m` to `7d`), renderer crash auto-recovery, bounded caches, and memory-trim hooks.
- **Browser essentials**: Manifest V3 extensions, Custom Tabs, Private tabs, tab archive, find-in-page, SSL error dialog, permission prompts, JS dialogs, context menu sheet, link long-press peek preview, and an **About** screen with live runtime diagnostics.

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

Measured from release builds on an `arm64-v8a` Android test device (`CPH2707`):

| Metric | Measured Value |
| --- | --- |
| Cold launch (`am start -W`, `TotalTime`) | `424 ms – 529 ms` (`833 ms` first cold start after install) |
| Release APK size (`arm64-v8a`, R8 full mode) | `~115 MB` (Chromium 158 + native codecs + Rust shields) |
| Native Rust shield library (`libsoodoh_adblock.so`) | `2.9 MB` (stripped, `opt-level = 3`, `lto = "fat"`, `panic = "abort"`) |
| Compiled filter set (default enabled lists) | `~216k` rules |
| Serialized FlatBuffer cache (`compiled_engine.dat`) | `10.8 MB` (zero-copy `deserialize_from_owner`, SeaHash checksum verified) |
| Unused regex discard policy | `60 s` idle TTL, `20 s` cleanup interval |
| Per-host cosmetic cache cap | `48` hosts (LRU, cleared on memory trim) |
| HTTP / media disk cache cap (standard RAM) | `50 MB` HTTP / `20 MB` media (`25 MB` / `10 MB` on low-RAM) |
| Max live browsers / renderer cap (standard RAM) | `4` live / `3` renderers (`2` / `2` on low-RAM) |

## Build & Install

Prerequisites:
- JDK 17 or newer (release built with JDK 25)
- Android SDK with `compileSdk 37.2`, Build Tools `37.0.0`, and NDK `28.2.13676358`
- Optional: `keystore.properties` in the project root pointing to your PKCS12 release keystore (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
- Optional: Rust toolchain with `aarch64-linux-android` target (only needed to recompile `libsoodoh_adblock.so`; a prebuilt `.so` is checked into `app/src/main/jniLibs/arm64-v8a/`)

```bash
# Build arm64-v8a release APK
./gradlew :app:assembleRelease

# Install via adb
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Releases

Prebuilt `arm64-v8a` beta APKs are published on [GitHub Releases](https://github.com/yashrajrocxx/soodoh-browse/releases).

## Credits & Thanks

- **[Brave Software (`adblock-rust`)](https://github.com/brave/adblock-rust)**: Fast, memory-efficient Rust ad-blocking and cosmetic filtering engine (`adblock` crate `0.14.0`, MPL-2.0) powering Soodoh Shields.
- **[Cefrium](https://cefrium.com)**: Android Chromium 158 embedding runtime powering full desktop-grade web rendering, media codecs, and resource interception.
- **Filter list maintainers**: EasyList, EasyPrivacy, uBlock Origin (`uAssets`), AdGuard Filters, Peter Lowe's Ad and Tracking Server List, and Fanboy's Annoyance List.
- **[soodoh-ui](https://github.com/yashrajrocxx/soodoh-ui)**: Design tokens, typography, and brand identity assets.
- **[Inter](https://rsms.me/inter/)**: UI typeface.

## Versioning & License

`cohra` is currently in active beta (`v0.7-beta`).
