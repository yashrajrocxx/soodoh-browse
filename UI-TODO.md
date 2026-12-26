# soodoh-browse (v0.1-beta) Roadmap

## Completed
- [x] Full Jetpack Compose UI merged with pure Cefrium Chromium 158 backend (zero Android `WebView`)
- [x] Fast cold startup (`~420-520 ms`) with lazy idle Chromium warm-up and zero-copy FlatBuffer shield loading
- [x] Compact `TopTabBar` with symmetric spacing, `200 ms` hold dropdown, and swipe-up/down to close
- [x] `SpeedDialHomepage` with disk-cached favicons, adaptive logo inversion, `220 ms` hold dropdown, drag reorder, and floating `+ Add` pill
- [x] `FloatingBottomBar` with taut rubber-band swipe physics, velocity fling, outside non-overlapping chevrons, and VSYNC compositor scroll hide/show
- [x] Redesigned `UrlBottomSheet` with auto-selected URL, active page strip, and site-search chip
- [x] Native Rust `adblock-rust` `0.14.0` engine (`arm64-v8a`, fat LTO, zero-copy `.dat` cache, 60s regex discard)
- [x] Network-level blocking, `$removeparam` URL rewriting, and page-specific + generic CSS cosmetic element hiding
- [x] Configurable `FilterListsScreen` (built-in lists, custom list URLs, custom ABP rules, cosmetic toggle, live counters)
- [x] Redesigned `SettingsDialog` and `AboutScreen` (`v0.1-beta` with live Chromium/Cefrium/shield diagnostics)

## Next Ideas
- [ ] Per-site shield toggle and allowlist directly inside the bottom bar menu
- [ ] Full cookie / site-data viewer per origin (`CefriumProfile.listSiteData`)
- [ ] Download manager open/share/retry actions
- [ ] Optional `adblock-rust` scriptlet resources package for expanded anti-adblock rules
- [ ] Adaptive tablet / foldable multi-pane layout
