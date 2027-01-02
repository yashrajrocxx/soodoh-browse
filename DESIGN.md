# Cohra Design System & Motion Constitution (`DESIGN.md`)

Distilled from `pbakaus/impeccable` (Operate mode) and `emilkowalski/skills` (`apple-design`, `gestures`, `improve-animations`, `break-ui`, `learn-taste`) for Cohra's pure Jetpack Compose UI (zero Material 3 / Material You).

---

## 1. Core Principles
- **Operate Mode First**: Every screen is a daily-driver browser utility. Scanability, restraint, mathematical alignment, and instant response beat decorative chrome.
- **Native Display Refresh Rate**: Never hardcode or override display refresh rate (`preferredDisplayModeId` / `preferredRefreshRate`). Let Android's native compositor drive 60 / 90 / 120 / 144Hz automatically.
- **Zero Material 3**: All surfaces, typography, controls, and sheets use `Cohra.colors`, `CohraType`, `CohraMetrics`, `CohraRadii`, and `MotionTokens`.
- **Matte Instrument Aesthetic**: Clean matte surfaces (`bgMenu`, `bgCard`, `bgInputSoft`) with hairline borders (`CohraMetrics.HairlineThin`) and vermilion accent (`#FF4E20`) reserved strictly for live focal signals. No boxy double-nested cards.

## 2. Motion & Gesture Laws (`MotionTokens` / `CohraMotion`)
- **Springs Only for Spatial Motion**: Translation, scale, width/height expansion, sheet drag, and swipe-to-close MUST use `MotionTokens` springs (`PushPopSpring`, `SheetOpenSpring`, `SheetDismissSpring`, `PressScaleSpring`, `SwipeCancelSpring`). Never use `tween()` for spatial movement.
- **Tweens Only for Pure Opacity / Color**: Keep opacity/color fades between `120ms` and `180ms` (`MotionTokens.fadeInSpec` / `fadeOutSpec`). High-frequency controls (tab chips, toggles) use `<= 120ms`.
- **Draw-Phase Only**: Read drag offsets, scales, alphas, and elevations inside `Modifier.graphicsLayer { ... }` or `Modifier.offset { ... }`. Never trigger per-frame recomposition during gestures.
- **Interruptible Everything**: Every drag start (`onDragStart` or `NestedScrollConnection` handoff) MUST immediately call `animatable.stop()` and seed from the current animated value. Fling exits MUST pass `VelocityTracker` release velocity into `SheetDismissSpring`.
- **No Stretch Overscroll Distortion**: Provide `LocalOverscrollFactory provides null` on Home (`HorizontalPager` + scroll containers) and inside `GestureBottomSheet` so Android 12+ stretch/zoom overscroll never distorts widgets or fights sheet drag.
- **Reduced Motion**: Respect `LocalCohraReducedMotion.current` (`ANIMATOR_DURATION_SCALE == 0f`) by snapping spatial transitions via `snap()`.
- **Micro-Haptics Only**: Trigger `HapticFeedbackType.TextHandleMove` only on intentional state transitions (sheet dismiss detent, toggle switch, segmented pill snap, resize snap, drag pickup). Never vibrate on ordinary taps.

## 3. Unified Bottom Sheets & Headers
- **Single Container (`GestureBottomSheet` / `CohraBottomSheet`)**:
  - Centered `36.dp × 4.dp` drag handle pill (`textDefault` @ 22% alpha) in a `30.dp` full-width drag target.
  - No `X` close icon buttons on dismissible sheets (swipe down, tap scrim, or press Back). Keep explicit text actions (`Cancel` / `Save` or `Cancel` / `Remove`) only for unsaved input or destructive confirmations.
  - Instant `BackHandler` dismiss (no predictive-back scrub jitter) and non-swallowing scrim while dismissing.
- **Unified `44.dp` Sticky Header**:
  - Settings, Extensions, Filter Lists, About, Widgets, Downloads, Bookmarks, History, Archive, and Speed Dials share a `44.dp` header + `CohraMetrics.HairlineThin` divider and consistent horizontal content inset.
- **Nested Settings Push/Pop**:
  - Full-width incoming sub-page (`+width -> 0f`) at `zIndex = 1f` over `26%` parent parallax (`0f -> -0.26 * width`) with solid `bgMenu` surfaces (zero crossfade bleed) and preserved `homeScrollState`.

## 4. Home Screen & Widgets
- **Scroll Performance**: Place `.verticalScroll(...)` *inside* `BoxWithConstraints` (never on `BoxWithConstraints`) so scrolling never triggers subcomposition.
- **Single-Sheet Widget Picker**: Show all widgets (Clock, Ad shield, Calendar) across all sizes in one scrollable sheet — tap to add or long-press and drag straight onto Home.
- **1-Tap Dismissal**: Long-pressing a Home widget shows its dropdown + resize bar; a single tap on empty space or a single Back press dismisses both cleanly.
- **Font-Scale Resilience (`break-ui`)**:
  - Fixed-height Home widgets (`84.dp`, `178.dp`, `144.dp`) clamp `LocalDensity.fontScale` to `<= 1.05f` so `1.15x–1.3x` system font scales never clip or collide.
  - All dynamic rows (`CohraSheetRow`, `SettingsSection`, `ManagedDownloadCard`, `SlidingSegmentedControl`) enforce explicit `maxLines`, `TextOverflow.Ellipsis`, and flexible `weight(1f)` layouts so long filenames, unbroken URLs, and large font scales never break alignment.

## 5. Downloads Reliability
- `CohraDownloadForegroundService` MUST always reset `running = false` in `stopSelfCleanly()` and `onDestroy()` so every download (not just the first) gets foreground-service protection.
- `CohraTabSession.onBeforeDownload` stages files in persistent `filesDir/dl_stage` (never evictable `cacheDir`) and falls back to `CohraDownloadManager.appContextOrNull()` if `attachedActivity` is null.
- Completed-file MediaStore publishing (`moveStagedFileToPublicDownloads`) runs strictly on `CohraEngine.ioScope` (`Dispatchers.IO`) with deduplication so UI and active media playback never freeze on completion.
