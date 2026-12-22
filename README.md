# Soodoh Browse — Pure Cefrium Engine (`0.2.0-engine`)

Standalone Android browser engine powered purely by **Cefrium** (`0.23.0` / Chromium `158.0.8127.18`), targeting `arm64-v8a` (`minSdk 29`, `targetSdk 37`, `applicationId = com.soodoh.browse`). Ready to attach a new UI layer directly to `SoodohEngine`, `SoodohTabSession`, and `SoodohEngineView`.

## Project Layout
- `app/src/main/java/com/soodoh/browse/engine/`
  - `SoodohEngineConfig.kt` — Pre-init, post-init, and per-browser performance/privacy flags
  - `SoodohEngine.kt` — Zero-I/O startup warm-up, lazy Chromium init, LRU tab cap (`4`), hibernation, idle renderer reaping (`reapUnusedRenderers()`), `preconnect()`, diagnostics
  - `SoodohTabSession.kt` — Reactive `StateFlow<TabState>` tab wrapper over `CefriumBrowser`
  - `SoodohEngineView.kt` — Hardware-accelerated `FrameLayout` host for XML or Compose `AndroidView`
  - `SoodohPreferences.kt` — Live `StateFlow` toggles for AdBlock, website Dark Mode, and Desktop UA
- `app/src/main/java/com/soodoh/browse/`
  - `SoodohApplication.kt` — Application entry point (`warmUp` + `onTrimMemory`)
  - `EngineShellActivity.kt` — Minimal single-Activity host until the new UI is attached
- `scripts/update-cefrium.sh` — Check or bump the upstream Cefrium engine version

## Build & Engine Updates

```bash
JAVA_HOME=~/.local/jdk-25 ./gradlew :app:assembleRelease
./scripts/update-cefrium.sh check
./scripts/update-cefrium.sh <version>
```
