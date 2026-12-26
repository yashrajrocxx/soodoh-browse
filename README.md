<div align="center">
  <img src="docs/assets/soodoh-logo.svg" alt="soodoh-browse logo" width="112" height="112" />
  <h1>soodoh-browse</h1>
  <p>
    Fast, minimal Android browser built on the full <strong>Chromium 158</strong> engine (via <strong>Cefrium</strong>),
    pure <strong>Jetpack Compose</strong> UI, and native Rust <strong>adblock-rust</strong> content blocking.
  </p>
  <p>
    <strong>v0.1-beta</strong> &middot; Android 10+ (<code>arm64-v8a</code>) &middot; Zero Android <code>WebView</code>
  </p>
</div>

---

## Engine Note

`soodoh-browse` runs a **full Chromium 158 rendering engine** embedded through **Cefrium 0.23.0** (`minSdk 29`, `targetSdk 37`, `arm64-v8a` only). It does **not** use Gecko and does **not** use Android System `WebView`.

## Key Features

- **Full Chromium 158 runtime**: Independent rendering, media codecs, HTTP/3 (QUIC), BackForwardCache, DNS-over-HTTPS (automatic), WebRTC LAN IP leak protection, and hardware-accelerated compositing (`--in-process-gpu`).
- **Pure Jetpack Compose UI**: Custom design tokens (`Inter`, hairline borders, light and dark themes), zero Material3 bloat, and draw-phase animations synced to display refresh.
- **Compact top tab bar**: Symmetric tab strip with favicon-only or icon + name modes, `200 ms` hold dropdown (Pin, Duplicate, New tab, Close others, Close), and vertical swipe-to-close.
- **Speed Dial homepage**: 4-column grid with disk-persistent favicon caching (`cacheDir/favicons`), automatic luminance inversion for monochrome logos, `220 ms` hold dropdown, drag-to-reorder, and a floating `+ Add` pill.
- **Floating bottom bar**: Taut rubber-band swipe physics with velocity fling switching, non-overlapping gutter chevrons, and VSYNC-locked compositor scroll hide/show.
- **Omnibox bottom sheet**: Auto-selects the current URL for instant overwrite typing, active-page strip with Copy/Share/Lock, search engine switching, and live suggestions.
- **Built-in ad and tracker shields (`adblock-rust 0.14.0`)**:
  - Network-level request blocking and `$removeparam` URL tracking parameter stripping directly on Chromium's IO thread.
  - Page-specific and generic CSS cosmetic element hiding injected via `document.adoptedStyleSheets`.
  - Configurable **Filter Lists** screen with built-in toggles, custom http(s) list URLs, custom ABP user rules, manual updates, and live stats.
- **RAM and battery hygiene**: RAM-tier-aware browser and renderer caps (`<= 3 GB`, `<= 5 GB`, `> 5 GB`), configurable tab hibernation timeout (`5m` to `7d`), renderer crash auto-recovery, bounded caches, and memory-trim hooks.
- **Browser essentials**: Private tabs, tab archive, bookmarks, history, downloads via `MediaStore.Downloads`, find-in-page, SSL error dialog, permission prompts, JS dialogs, context menu sheet, and an **About** screen with live runtime diagnostics.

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

## Measured Benchmarks & Footprint

All metrics below were measured directly from `v0.1-beta` release builds running on an `arm64-v8a` Android test device (`CPH2707`):

| Metric | Measured Value |
| --- | --- |
| Cold launch (`am start -W`, `TotalTime`) | `424 ms - 529 ms` (latest logo rebuild: `833 ms` first cold start after install) |
| Release APK size (`arm64-v8a`, R8 full mode) | `151 MB` (`157,668,691` bytes, includes full Chromium 158 + native codecs + Rust shields) |
| Native Rust shield library (`libsoodoh_adblock.so`) | `2.9 MB` (stripped, `opt-level = 3`, `lto = "fat"`, `panic = "abort"`) |
| Compiled filter set (default enabled lists) | `~216k` rules |
| Serialized FlatBuffer cache (`compiled_engine.dat`) | `10.8 MB` (zero-copy `deserialize_from_owner`, SeaHash checksum verified) |
| Unused regex discard policy | `60 s` idle TTL, `20 s` cleanup interval |
| Per-host cosmetic cache cap | `48` hosts (LRU, cleared on memory trim) |
| Android `WebView` imports | `0` |
| HTTP / media disk cache cap (standard RAM) | `50 MB` HTTP / `20 MB` media (`25 MB` / `10 MB` on low-RAM) |
| Max live browsers / renderer cap (standard RAM) | `4` live / `3` renderers (`2` / `2` on low-RAM) |

## Architecture

```text
app/src/main/java/com/soodoh/browse/
  SoodohApplication.kt         Startup warmUp + onTrimMemory hooks
  MainActivity.kt              Single-Activity Compose host wired to CefriumTabPool
  engine/
    SoodohEngineConfig.kt      Chromium 158 flags, --in-process-gpu, RAM-tier caps
    SoodohEngine.kt            Lazy init, resource interceptor, hibernation, cleanup
    RustAdBlockNative.kt       Thread-safe JNI bridge to libsoodoh_adblock.so
    AdBlockFilterManager.kt    Filter lists, FlatBuffer cache, cosmetic CSS, stats
    SoodohAdBlocker.kt         Pluggable network-thread blocker interface + fallback
    SoodohTabSession.kt        StateFlow wrapper over CefriumBrowser + scroll listener
    SoodohEngineView.kt        Hardware-accelerated Surface host + inner-scroll fallback
    CefriumTabPool.kt          Multi-tab session pool and preview containers
    SoodohPreferences.kt       Persisted engine and privacy preferences
    SoodohTabDelegate.kt       UI delegate hooks (permissions, SSL, JS, downloads)
    CleanUrl.kt                URL normalization and tracking parameter stripping
    NetworkServices.kt         Search suggestions and RAM + disk favicon cache
    AdTrackerBlocklist.kt      Lightweight fallback host blocklist
  state/
    BrowserModels.kt           Immutable models and settings definitions
    BrowserStore.kt            Reactive StateFlow store with async JSON persistence
  ui/
    theme/                     Design tokens and theme setup
    motion/                    Spring and easing specs
    icons/                     Pixel icon vector set
    components/                Tab bar, bottom bar, URL sheet, Speed Dial, Settings,
                               Filter Lists, About, dialogs, favicon renderer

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
- Rust toolchain with the `aarch64-linux-android` target (only needed to recompile `libsoodoh_adblock.so`; a prebuilt `.so` is checked into `app/src/main/jniLibs/arm64-v8a/`)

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

## Release Notes

See [GitHub Releases](https://github.com/yashrajrocxx/soodoh-browse/releases) for prebuilt `arm64-v8a` beta APKs.

## Credits & Thanks

- **[Brave Software (`adblock-rust`)](https://github.com/brave/adblock-rust)**: Thanks to Brave for open-sourcing the fast, memory-efficient Rust ad-blocking and cosmetic filtering engine (`adblock` crate `0.14.0`, MPL-2.0) that powers Soodoh Shields.
- **[Cefrium](https://cefrium.com)**: Android Chromium 158 embedding runtime powering full desktop-grade web rendering, media codecs, and resource interception.
- **Filter list maintainers**: EasyList, EasyPrivacy, uBlock Origin (`uAssets`), AdGuard Filters, Peter Lowe's Ad and Tracking Server List, and Fanboy's Annoyance List.
- **[soodoh-ui](https://github.com/yashrajrocxx/soodoh-ui)**: Design tokens, typography, and brand identity assets.
- **[Inter](https://rsms.me/inter/)**: UI typeface.

## Versioning & License

Current release: **`v0.1-beta`** (`versionCode 102`).
The native Rust ad-block bridge (`native-adblock/`) uses `adblock-rust` under **MPL-2.0**.
