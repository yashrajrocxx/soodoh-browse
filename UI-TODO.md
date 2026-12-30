# soodoh-browse (v0.6-beta) Roadmap

## Completed
- [x] Full Jetpack Compose UI paired with embedded Chromium 158 via Cefrium `0.24.1`
- [x] Fast cold startup (`~420-520 ms`) with lazy idle Chromium warm-up and zero-copy FlatBuffer shield loading
- [x] Adaptive translucent `TopTabBar` with recessed non-active tabs, hold menu, and swipe-to-close
- [x] `SpeedDialHomepage` with Grid/List layouts, 3/4/5 columns, cross-folder drag-and-drop, disk-cached favicons, and wallpapers (`Solid`, `Shimmer`, custom photo)
- [x] Pixel-minimalism Home widgets (**Digital clock**, **Ad shield**, **Calendar**) across **Compact**, **Square**, and **Wide** sizes with live edge resize handles, GPU-cached warm atmospheric gradients (`Widget gradients` Appearance toggle), and strict Home-only animation/tick gating
- [x] Full-size unclipped `WidgetsSheet` with Appearance-matched neutral sliding size selector (**Compact · Square · Wide**)
- [x] `FloatingBottomBar` with taut rubber-band swipe physics, velocity fling, clean neutral center pill, and VSYNC compositor scroll hide/show
- [x] Minimal top-bar-only `LinkViewerActivity` (Android Custom Tabs & external link viewer) with adaptive luminance and tap-to-copy URL pill
- [x] Native Rust `adblock-rust` `0.14.0` engine (`arm64-v8a`, fat LTO, zero-copy `.dat` cache, 60s regex discard) with per-site shield toggle/allowlist and Cloudflare/Turnstile challenge bypass
- [x] Manifest V3 `ExtensionsScreen` with Chrome Web Store launcher, instant signed-in/signed-out **Add to Soodoh** injection, local `.zip`/`.crx` bottom bar, floating popups, and full-width delete confirmation
- [x] Native Chromium downloads (`CefriumDownloadClient`) with Android shade notifications and inline Rename / Share / Retry / Delete actions
- [x] Categorized `SettingsDialog` (**Personalize**, **Browsing & shield**, **System**) and `AboutScreen` with live Chromium/Cefrium/shield diagnostics
- [x] Dedicated 4096-bit RSA PKCS12 release keystore signing & lean R8 full-mode release packaging

## Next Ideas
- [ ] Full cookie / site-data viewer per origin (`CefriumProfile.listSiteData`)
- [ ] Optional `adblock-rust` scriptlet resources package for expanded anti-adblock rules
- [ ] Adaptive tablet / foldable multi-pane layout
- [ ] In-app update checker against GitHub Releases
