<div align="center">
  <img src="docs/assets/soodoh-logo.svg" alt="soodoh-browse logo" width="112" height="112" />
  <h1>soodoh-browse</h1>
  <p>
    Fast, minimal Android browser built on the full <strong>Chromium 158</strong> engine (via <strong>Cefrium</strong>),
    pure <strong>Jetpack Compose</strong> UI, and native Rust <strong>adblock-rust</strong> content blocking.
  </p>
  <p>
    <strong>v0.5-beta</strong> &middot; Android 10+ (<code>arm64-v8a</code>) &middot; Zero Android <code>WebView</code>
  </p>
</div>

---

## Engine Note

`soodoh-browse` runs a **full Chromium 158 rendering engine** embedded through **Cefrium 0.24.1** (`minSdk 29`, `targetSdk 37`, `arm64-v8a` only). It does **not** use Gecko and does **not** use Android System `WebView`.

## What's New in v0.5-beta

### Redesigned Settings
* Replaced the long single-scroll settings wall with a clean, single-screen category hub (**Personalize**, **Browsing & shield**, **System**) with live summaries of your active choices.
* Added smooth horizontal slide transitions into focused nested sub-pages (**Appearance**, **Search & homepage**, **Privacy & shield**, **Tabs & performance**, **Data & storage**), with hardware and gesture Back stepping cleanly back to the Settings home first.

### Smoother Animations & Lower Idle Battery/GPU Use
* Moved button press scales, bottom sheet drags, dropdown blooms, tab switcher swipes, segmented control thumbs, switches, and Speed Dial drag-and-drop offsets into Compose draw/layout phases so they run without recomposing the UI tree on every frame.
* Paused the Home shimmer wallpaper and digital clock ticker whenever Home is covered by a webpage, tab switcher, settings, extensions, or backgrounded — bringing idle frame rendering on overlays down to 0 frames.
* Paced the ambient Home shimmer wave cleanly after its full-refresh intro reveal, cutting idle GPU work in half while keeping the exact visual look.
* Fixed the snap-back flash when swiping bottom sheets down to dismiss, added velocity flick dismissal to every sheet, and removed per-move drag jitter on the address sheet.

### Link Redirects & Engine Reliability
* Fixed `intent://` self-redirect loops on Android 11+ using `FLAG_ACTIVITY_REQUIRE_NON_BROWSER`, restricted `browser_fallback_url` to safe `http(s)` links, and added clean in-tab `http(s)` and Play Store fallbacks when a native app isn't installed.
* Scoped `$removeparam` URL rewrites strictly to `GET`/`HEAD` requests so OAuth callbacks, logins, and `POST` checkout redirects are never disrupted.
* Fixed extension (`chrome-extension://`) and internal (`soodoh://`) tab URL syncing, cached native `adblock-rust` readiness to avoid redundant JNI/lock overhead on every subresource, and isolated Cefrium profile preference setup so live engine diagnostics in About always report accurately.

## What's New in v0.4-beta

### Added
* Adaptive top tab bar that smoothly matches dark, light, and colored websites with translucent frosted tab chips, a matching new tab button, and soft edge fades when tabs overflow.
* Drag and drop reordering across every Speed Dial layout, including 3, 4, and 5 column grids and List view, for both shortcuts and widgets.
* Continuous cross folder drag and drop: hold a dragged shortcut or widget at the left or right edge to switch to the adjacent folder while keeping the drag alive until you place it where you want.
* Smooth spring animations when resizing widgets across 1x2, 2x2, and 2x4 sizes in both Grid and List views.
* Side panel extension fallback so extensions without a standard popup can still open.
* Native popup bridge so extension options, dashboards, and external links open reliably as full tabs, and closing an extension popup dismisses the sheet smoothly.

### Improved
* Redesigned floating bottom bar with larger, bolder Home, Search, and menu icons and a cleaner unified floating shape.
* Smoother swipe down dismissal for the address sheet with velocity flick support.
* Minimal redesigned shortcut editor with a compact inline preview, full width Name and URL fields, folder chips, and automatic tile styling (removed manual tile color swatches).
* Redesigned offline screen without a harsh background box, featuring a calm sleepy companion animation and pulsing signal arcs.
* Smaller and faster release app after tightening code shrinking (single 8.89 MB DEX, zero Kotlin warnings, zero R8 warnings).

### Fixed
* Two 1x2 widgets now stack vertically beside a 2x2 widget in List view with matching top, bottom, and side alignment across pages.
* Fixed the 2x2 Clock widget bottom clipping in List view.
* Fixed List view scrolling slightly before dragging starts and stopped the dropdown menu from staying open while dragging a shortcut or widget.
* Fixed YouTube Shorts and Reels bottom bar hiding and showing smoothly on swipe up and down, and removed lag when opening Shorts.
* Fixed extension popups getting clipped behind playing videos and fixed opening nested extension pages such as the uBlock Origin Lite dashboard.
* Fixed uBlock Origin Lite showing "not a website" over active web pages so the popup now recognizes the current site.
* Fixed stale build configuration and removed unused code paths across the UI and engine.

## What's New in v0.3-beta

- **Cefrium 0.24.1 upgrade and Manifest V3 extensions**:
  - Added a dedicated **Extensions** manager (`ExtensionsScreen`) supporting local `.zip` / `.crx` archives (CRX2 and CRX3) plus direct **Chrome Web Store** installation.
  - On Chrome Web Store extension pages, the original desktop-only button is replaced with a single Trusted-Types-safe button aware of install state (`Add to Soodoh`, spinning `Installing...`, and `Remove from Soodoh`).
  - Displays real extension icons parsed from `manifest.json`, enable/disable toggles, `Open` (floating `ExtensionPopupSheet` over the active tab), `Settings` (full tab for `options_page`), and **Pin** toggles rendered as a minimal horizontally scrollable strip inside the 3-dot Menu.
- **Native Chromium downloads and notifications**:
  - Replaced the custom HTTP download manager with Chromium's native `CefriumDownloadClient` stack (cookies, POST downloads, redirects, `blob:`/`data:`, resume, and APK install flow).
  - Keyed live downloads strictly by Chromium's unique `item.id` to eliminate duplicate temp-name rows and cross-canceled handles, while loading historical completed files once from `CefriumProfile.getDownloads()`.
  - Added Android shade notifications (`DownloadNotificationHelper` + `DownloadActionReceiver`) with live progress, `Pause` / `Resume` / `Cancel` actions, and tap-to-open completion alerts.
  - Redesigned the Downloads sheet with tap-filename-to-open, compact inline `Rename` (`File` and `MediaStore`), `Share`, `Retry`, and `Delete` icons, plus a smoother curved-arc fly-into-bottom-bar animation.
- **Theme-matched internal pages with animated companion**:
  - Registered `SoodohContentServer` on `https://soodoh.internal` (`soodoh://info`, `soodoh://offline`).
  - Ported the 3D-extruded 12x10 pixel-art companion from `soodoh-ui/VoiceBlobCanvas.tsx`: warm interactive companion on `soodoh://info` and a muted signal-lost animation on `soodoh://offline`.
- **Site permissions, Accept-Language, and shields**:
  - Declared `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `POST_NOTIFICATIONS`, and `NFC` in `AndroidManifest.xml`, and wired Android runtime permission prompts in both `MainActivity` and `LinkViewerActivity`.
  - Auto-syncs `CefriumProfile.setAcceptLanguages` from Android's system locale list (for example `en-IN,en`).
  - Added per-site Shields allowlist (`setAdBlockExceptions`), tab mute/unmute, Save as PDF, Print, and YouTube cosmetic plus video-ad auto-skip injected via `addDocumentStartJavaScript`.
- **Speed Dial, widgets, wallpapers, and UX fixes**:
  - Added homepage wallpapers (`Solid`, native AGSL/Canvas monochromatic `Shimmer`, and custom photo picker).
  - Added `1x2`, `2x2`, and `2x4` **Ad shield** and **Clock** widgets on a pixel-aligned 3/4/5-column invisible packing grid, with Grid/List layout and Show titles settings.
  - Fixed widget long-hold dropdown and resize bar dismissal (outer click bubbling guard), fixed `3 cols` segmented control clamping, fixed Settings logo tap triggering keyboard focus, and redesigned `Clear browsing data` as a grouped Settings row.
  - Fixed bottom-bar hiding on YouTube Shorts, Instagram Reels, and inner-container feeds, fixed Desktop site User-Agent switching (`m.` to `www.`), removed the 3-dot Menu header title, and updated fresh-install defaults (`System` theme, `Icon + name` tab bar, `Shimmer` wallpaper, `Grid` 4 cols with titles, `2x2` Ad shield widget).

## What's New in v0.2-beta

- **Android Custom Tabs and standalone link viewer (`LinkViewerActivity` + `SoodohCustomTabsService`)**:
  - Advertises `android.support.customtabs.action.CustomTabsService` (`ColorSchemeCustomization` and `NavBarColorCustomization`) and `android.intent.category.APP_BROWSER` on `MainActivity`.
  - Pre-warms Chromium (`warmup`) and preconnects URLs (`mayLaunchUrl`) for host apps, reports navigation lifecycle events, honors host toolbar and navigation bar colors, and supports draggable Partial Custom Tabs.
  - Uses an isolated `taskAffinity=""` with `excludeFromRecents="true"` and `autoRemoveFromRecents="true"` so external `ACTION_VIEW` links stay out of Recents when a caller sends `FLAG_ACTIVITY_NEW_TASK`, while Custom Tab launches without `FLAG_ACTIVITY_NEW_TASK` embed directly inside the caller's task.
  - Added one-tap handoff to `MainActivity` (`Open in soodoh-browse`) and direct handoff to the Downloads panel from completed download banners.
- **Multi-threaded download manager (`SoodohDownloadManager`)**:
  - Parallel HTTP `Range` downloads with selectable `1x / 2x / 4x / 8x` connections (default `4x`), single-stream fallback, chunk resume metadata, smoothed speed, ETA, active thread count, Pause / Resume / Retry / Cancel / Remove / Open / Share actions, and `MediaStore.Downloads` + `FileProvider` output.
  - Cookies, `Referer`, and desktop/mobile `User-Agent` headers are forwarded from the active Chromium profile.
- **Popup and redirect fix**:
  - Real `popupBrowser` instances from `onCreateWindow` are now adopted directly into the new tab session instead of closing and re-navigating, preserving `window.opener` and redirect/sign-in chains without duplicating pages on the opener tab.
  - Added URL deduplication against rapid duplicate popup fires and deferred native browser teardown/renderer reaping by `220 ms` + `120 ms` so closing tabs to Home stays smooth.
- **Redesigned Tab Manager (`VerticalTabSwitcher`)**:
  - 2-column domain-tinted card grid with centered favicon wells, active accent ring, inline loading hairline, pinned tab chip strip, swipe-left/right to close, inline `Close all` confirmation, Archive button, search bar when more than 6 tabs are open, and a floating `+ New tab` / `Private` dock.
- **Shared folder-first Bookmarks and Speeddials (`FolderCollectionSheet`)**:
  - Both **Bookmarks** and **Speeddials** now share the same calm monochrome folder cards (removed the loud orange active border/dot), vertical drag-and-drop reordering with zero up/down chevron icons, inline rename, inline delete confirmation, top-left Back button, and system Back gesture support when drilled into a folder.
  - Bookmarks support custom folders (with backwards-compatible JSON persistence) plus direct root bookmarks when you do not want a folder.
  - Single compact **`+`** button in both headers: **Bookmarks** root opens an anchored `Add bookmark` / `New folder` dropdown, and **Speeddials** root toggles a collapsible inline folder form.
  - Added one-tap **`Bookmark <site>`** and **`Add <site> to Speeddials`** rows (with expandable folder picker chips) when browsing a webpage.
  - Removed the redundant floating `+ Add` pill from the Speed Dial homepage.
- **Redesigned 3-dot bottom sheet**:
  - Grouped tonal cards for both Home and websites: 3-tile quick row (`New tab`, `Private`, `Shortcut`) on Home, 5-button navigation bar (`Back`, `Forward`, `Reload`, `Bookmark`, `Share`) + page controls on websites, unified **Library** card (`All tabs`, `Bookmarks`, `History`, `Downloads`, `Speeddials`), and **Appearance / Settings** card.
  - Downloads badge tracks real active and saved items from `SoodohDownloadManager`.
- **History upgrades**:
  - Search/filter input, **Today / Yesterday / Earlier** grouping, and an anchored **Clear** time-range dropdown (`Last 1 hour`, `Last 24 hours`, `Last 2 days`, `Last 7 days`, `All time`).
- **Pull-to-refresh, fullscreen video, share sheet, and gesture polish**:
  - Fixed pull-to-refresh after diagnosing Chromium 158 terminating `OverscrollRefreshHandler.pull()` early at `~26 DIP`: pull-to-refresh now responds immediately from the top edge (including while loading) with an `88.dp` arming threshold, `tanh` rubber-band damping, haptic tick, slide-back cancel, and reliable reload on `ACTION_UP`.
  - Wired `onFullscreenChanged` from `CefriumChromeClient` to `MainActivity` and `LinkViewerActivity`: fullscreen videos hide browser chrome, rounded corners, and system bars, rotate with `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`, and exit cleanly on Back.
  - Fixed blank background behind the Android Share Sheet by removing `FLAG_ACTIVITY_NEW_TASK` from Activity-launched choosers and deferring `CefriumBrowser.onPause()` to `onStop()`.
  - Fixed bottom-bar swipe hiding on inner-container SPAs (Reels, YouTube Shorts, YouTube Mix playlists) by removing the `!isRootScrollable()` block from passive touch fallback tracking.
  - Unified all press-and-hold delays across tabs, Speed Dial tiles, and folder rows onto `SoodohMotion.HOLD_GESTURE_DELAY_MS` (`260 ms`).

## Core Features

- **Full Chromium 158 runtime**: Independent rendering, media codecs, HTTP/3 (QUIC), BackForwardCache, DNS-over-HTTPS (automatic), WebRTC LAN IP leak protection, and hardware-accelerated compositing (`--in-process-gpu`).
- **Pure Jetpack Compose UI**: Custom design tokens (`Inter`, hairline borders, light and dark themes), zero Material3 bloat, and draw-phase animations synced to display refresh.
- **Built-in ad and tracker shields (`adblock-rust 0.14.0`)**: Network-level request blocking, `$removeparam` URL tracking stripping on Chromium's IO thread, page-specific and generic CSS cosmetic element hiding via `document.adoptedStyleSheets`, configurable built-in lists, custom URLs, and per-line user rules.
- **RAM and battery hygiene**: RAM-tier-aware browser and renderer caps (`<= 3 GB`, `<= 5 GB`, `> 5 GB`), configurable tab hibernation timeout (`5m` to `7d`), renderer crash auto-recovery, bounded caches, and memory-trim hooks.
- **Browser essentials**: Private tabs, tab archive, find-in-page, SSL error dialog, permission prompts, JS dialogs, context menu sheet, link long-press peek preview, and an **About** screen with live runtime diagnostics.

## Default Filter Lists

Configured inside **Settings -> Privacy & shield -> Filter lists & rules**:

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
| Cold launch (`am start -W`, `TotalTime`, `v0.1-beta`) | `424 ms - 529 ms` (`833 ms` first cold start after install) |
| Release APK size (`v0.4-beta`, `arm64-v8a`, R8 full mode) | `115 MB` (single `8.89 MB` DEX, Chromium 158 + native codecs + Rust shields) |
| Native Rust shield library (`libsoodoh_adblock.so`) | `2.9 MB` (stripped, `opt-level = 3`, `lto = "fat"`, `panic = "abort"`) |
| Compiled filter set (default enabled lists) | `~216k` rules |
| Serialized FlatBuffer cache (`compiled_engine.dat`) | `10.8 MB` (zero-copy `deserialize_from_owner`, SeaHash checksum verified) |
| Unused regex discard policy | `60 s` idle TTL, `20 s` cleanup interval |
| Per-host cosmetic cache cap | `48` hosts (LRU, cleared on memory trim) |
| Android `WebView` imports | `0` |
| HTTP / media disk cache cap (standard RAM) | `50 MB` HTTP / `20 MB` media (`25 MB` / `10 MB` on low-RAM) |
| Max live browsers / renderer cap (standard RAM) | `4` live / `3` renderers (`2` / `2` on low-RAM) |

## Project Structure

```text
app/src/main/java/com/soodoh/browse/
  SoodohApplication.kt         Startup warmUp + onTrimMemory hooks
  MainActivity.kt              Single-Activity Compose host, fullscreen, 3-dot sheet
  LinkViewerActivity.kt        Custom Tabs and standalone external link viewer
  customtabs/
    SoodohCustomTabsService.kt Exported CustomTabsService (warmup, newSession, mayLaunchUrl)
  engine/
    SoodohEngineConfig.kt      Chromium 158 flags, --in-process-gpu, RAM-tier caps
    SoodohEngine.kt            Lazy init, resource interceptor, hibernation, cleanup
    SoodohDownloadManager.kt   Multi-threaded HTTP Range downloader with resume and ETA
    RustAdBlockNative.kt       Thread-safe JNI bridge to libsoodoh_adblock.so
    AdBlockFilterManager.kt    Filter lists, FlatBuffer cache, cosmetic CSS, stats
    SoodohAdBlocker.kt         Pluggable network-thread blocker interface + fallback
    SoodohTabSession.kt        StateFlow wrapper over CefriumBrowser, popups, overscroll
    SoodohEngineView.kt        Surface host, pull-to-refresh, hybrid bottom-bar tracking
    CefriumTabPool.kt          Multi-tab session pool, popup adoption, preview containers
    SoodohPreferences.kt       Persisted engine and privacy preferences
    SoodohTabDelegate.kt       UI delegate hooks (permissions, SSL, JS, fullscreen, popups)
    CleanUrl.kt                URL normalization and tracking parameter stripping
    NetworkServices.kt         Search suggestions and RAM + disk favicon cache
    AdTrackerBlocklist.kt      Lightweight fallback host blocklist
  state/
    BrowserModels.kt           Immutable state models (bookmarks/speed dial folders, tabs)
    BrowserStore.kt            Reactive StateFlow store with async JSON persistence
  ui/
    theme/                     Design tokens and light/dark palettes
    motion/                    Spring/easing specs and shared HOLD_GESTURE_DELAY_MS
    icons/                     Pixel-grid icon vector set
    components/
      MenuAndUtilities.kt      Bookmarks, Speeddials, History, Downloads, Archive, Pin editor
      BottomBarScrollController.kt VSYNC-locked compositor scroll hide/show controller
      soodoh/
        FolderCollectionSheet.kt Shared folder cards, drag-reorder, headers, quick-add rows
        TopTabBar.kt           Compact top tab bar with hold menu and swipe-to-close
        FloatingBottomBar.kt   3-piece bottom bar with rubber-band swipe switching
        SpeedDialHomepage.kt   4-column Speed Dial grid with cached favicons
        VerticalTabSwitcher.kt 2-column Tab Manager grid with pinned strip and search
        UrlBottomSheet.kt      Omnibox bottom sheet with auto-select overwrite
        SettingsDialog.kt      Grouped settings screen
        FilterListsScreen.kt   adblock-rust lists and custom rule manager
        AboutScreen.kt         Runtime diagnostics and credits
        SoodohBottomSheet.kt   Swipe-dismissable animated sheet container
        TactileButton.kt       Press-scaled button primitives (with fillWidth option)

native-adblock/
  Cargo.toml                   adblock 0.14.0, jni 0.21, serde/serde_json, fat LTO
  src/lib.rs                   RwLock<Option<Arc<Engine>>> JNI bindings

docs/assets/
  soodoh-logo.svg              Official browser logo
```

## Build & Install

Prerequisites:
- JDK 17 or newer (release built with JDK 25)
- Android SDK with `compileSdk 37.2`, Build Tools `37.0.0`, and NDK `28.2.13676358`
- Rust toolchain with `aarch64-linux-android` target (only needed to recompile `libsoodoh_adblock.so`; a prebuilt `.so` is checked into `app/src/main/jniLibs/arm64-v8a/`)

```bash
# Optional: rebuild native Rust adblock library (arm64-v8a)
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang"
export CC_aarch64_linux_android="$CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
export AR_aarch64_linux_android="$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar"
cargo build --manifest-path native-adblock/Cargo.toml --release --target aarch64-linux-android
cp native-adblock/target/aarch64-linux-android/release/libsoodoh_adblock.so app/src/main/jniLibs/arm64-v8a/

# Build arm64-v8a release APK
./gradlew :app:assembleRelease

# Install via adb
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Releases

Prebuilt `arm64-v8a` beta APKs are published on [GitHub Releases](https://github.com/yashrajrocxx/soodoh-browse/releases).

## Credits & Thanks

- **[Brave Software (`adblock-rust`)](https://github.com/brave/adblock-rust)**: Thanks to Brave for open-sourcing the fast, memory-efficient Rust ad-blocking and cosmetic filtering engine (`adblock` crate `0.14.0`, MPL-2.0) that powers Soodoh Shields.
- **[Cefrium](https://cefrium.com)**: Android Chromium 158 embedding runtime powering full desktop-grade web rendering, media codecs, and resource interception.
- **Filter list maintainers**: EasyList, EasyPrivacy, uBlock Origin (`uAssets`), AdGuard Filters, Peter Lowe's Ad and Tracking Server List, and Fanboy's Annoyance List.
- **[soodoh-ui](https://github.com/yashrajrocxx/soodoh-ui)**: Design tokens, typography, and brand identity assets.
- **[Inter](https://rsms.me/inter/)**: UI typeface.

## Versioning & License

Current release: **`v0.5-beta`** (`versionCode 106`).
The native Rust ad-block bridge (`native-adblock/`) uses `adblock-rust` under **MPL-2.0**.
