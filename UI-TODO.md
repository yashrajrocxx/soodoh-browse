# Future UI Integration Checklist

Engine-backed settings and hooks that are already implemented in `com.soodoh.browse.engine` and ready to wire into the new UI when built:

## Settings Screen
- [ ] **Tab Hibernation Timeout** (`SoodohPreferences.tabHibernationTimeout` / `SoodohPreferences.setTabHibernationTimeout(context, timeout)`):
  - Picker options from `TabHibernationTimeout`:
    - `5 minutes` (`TabHibernationTimeout.FIVE_MINUTES`)
    - `10 minutes` (`TabHibernationTimeout.TEN_MINUTES`, default)
    - `20 minutes` (`TabHibernationTimeout.TWENTY_MINUTES`)
    - `1 day` (`TabHibernationTimeout.ONE_DAY`)
    - `7 days` (`TabHibernationTimeout.SEVEN_DAYS`)
  - Background, non-audio tabs are hibernated automatically after the chosen idle duration while preserving navigation history.
- [ ] **Ad Blocker toggle** (`SoodohPreferences.adBlockEnabled` / `setAdBlockEnabled`)
- [ ] **Website Dark Mode** (`SoodohPreferences.darkModeWebsites` / `setDarkModeWebsites` — `null` = Follow System, `true` = Always Dark, `false` = Light)
- [ ] **Desktop Site Default toggle** (`SoodohPreferences.desktopSiteDefault` / `setDesktopSiteDefault`)
- [ ] **Clear Browsing Data** (`SoodohEngine.clearAllBrowsingData()`, `clearAllCookies()`, `clearAllCaches()`, `clearSiteData(origin)`)

## Browser UI Hooks (`SoodohTabDelegate`)
- [ ] **Site Permissions dialog** (`onPermissionRequest` — currently safely denied by default)
- [ ] **JS Alert / Confirm / Prompt dialog** (`onJsDialog` — currently safely dismissed by default)
- [ ] **SSL Certificate Warning page/dialog** (`onSslError` — currently blocked by default)
- [ ] **Long-press Context Menu** (`onContextMenu(session, linkUrl, srcUrl)`)
- [ ] **New Tab from `target="_blank"`** (`onCreateWindow`)
- [ ] **Download Progress & Completion snackbar** (`onDownloadEvent(DownloadEvent)`)
- [ ] **Speculative Preconnect** (`SoodohEngine.preconnect(url)` while typing in the URL bar)
