package com.soodoh.browse.engine

import android.content.Context
import android.text.Html
import com.cefrium.CefriumContentRequest
import com.cefrium.CefriumContentResponse
import com.cefrium.CefriumContentServer
import com.soodoh.browse.BuildConfig
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

/**
 * Built-in internal page provider registered on `https://soodoh.internal`.
 * Serves crisp, theme-matched user-facing pages (`soodoh://info`, `soodoh://offline`)
 * featuring a ported pixel-art boxy companion avatar from soodoh-ui's VoiceBlobCanvas.
 */
object SoodohContentServer : CefriumContentServer {
    const val ORIGIN = "https://soodoh.internal"
    const val INFO_URL = "$ORIGIN/info"
    const val HEALTH_URL = "$ORIGIN/health"
    const val OFFLINE_URL = "$ORIGIN/offline"

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    override fun serve(request: CefriumContentRequest): CefriumContentResponse {
        val path = request.path.orEmpty().lowercase().trimEnd('/')
        val dark = isDarkThemeActive()
        return when (path) {
            "", "/", "/info" -> CefriumContentResponse.ofText("text/html", buildInfoHtml(dark))
                .setCharset("UTF-8")
                .setHeader("Cache-Control", "no-store")
            "/health" -> CefriumContentResponse.ofText("application/json", buildHealthJson())
                .setCharset("UTF-8")
                .setHeader("Cache-Control", "no-store")
            "/offline" -> {
                val target = extractQueryParam(request.query.orEmpty(), "url").orEmpty()
                CefriumContentResponse.ofText("text/html", buildOfflineHtml(target, dark))
                    .setCharset("UTF-8")
                    .setHeader("Cache-Control", "no-store")
            }
            else -> CefriumContentResponse.ofText("text/html", buildInfoHtml(dark))
                .setStatus(404, "Not Found")
                .setCharset("UTF-8")
        }
    }

    /** Translates friendly `soodoh://...` internal addresses into the HTTPS virtual origin. */
    fun resolveInternalUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("soodoh://", ignoreCase = true)) return null
        val rest = trimmed.substringAfter("://").trimStart('/')
        return "$ORIGIN/$rest"
    }

    private fun isDarkThemeActive(): Boolean {
        val pref = SoodohPreferences.darkModeWebsites.value
        if (pref != null) return pref
        val ctx = appContext ?: return true
        return SoodohPreferences.isSystemDark(ctx)
    }

    private fun themePaletteCss(dark: Boolean): String = if (dark) {
        """
        :root {
          color-scheme: dark;
          --bg: #0f0f0f;
          --card: #191919;
          --border: #2b2b2b;
          --text: #f3f3f3;
          --muted: #9a9a9a;
          --divider: rgba(255, 255, 255, 0.08);
          --accent: #fa500f;
          --accent-text: #ffffff;
          --pill-bg: rgba(250, 80, 15, 0.14);
          --pill-text: #ff8e61;
        }
        """.trimIndent()
    } else {
        """
        :root {
          color-scheme: light;
          --bg: #f5f5f5;
          --card: #ffffff;
          --border: #e4e4e4;
          --text: #161616;
          --muted: #666666;
          --divider: rgba(0, 0, 0, 0.08);
          --accent: #fa500f;
          --accent-text: #ffffff;
          --pill-bg: rgba(250, 80, 15, 0.11);
          --pill-text: #d94106;
        }
        """.trimIndent()
    }

    /**
     * Port of soodoh-ui's 3D-extruded 12x10 boxy pixel companion (VoiceBlobCanvas.tsx).
     * mode = 'idle' (warm lively companion on /info) or 'offline' (muted sleepy companion with signal dots on /offline).
     */
    private fun boxyAvatarScript(mode: String, dark: Boolean): String = """
        (function() {
          const canvas = document.getElementById('soodoh-blob');
          if (!canvas) return;
          const ctx = canvas.getContext('2d', { alpha: true });
          if (!ctx) return;

          const MODE = '$mode';
          const IS_DARK = $dark;
          const GRID = [
            '...BBBBBB...',
            '..BHHHHFSD..',
            '.BHFFFFFSSD.',
            'BHFFFFFFFSSD',
            'BFFFFFFFFFSD',
            'BFFFFFFFFFSD',
            'BFFFFFFFFFSD',
            '.BFFFFFFFSD.',
            '..BFFFFFSD..',
            '...BBBBDD...',
          ];
          const GW = 12, GH = 10, PU = 9;
          const LW = 176, LH = 148;
          canvas.width = LW;
          canvas.height = LH;

          const sw = GW * PU, sh = GH * PU;
          const sprite = document.createElement('canvas');
          sprite.width = sw;
          sprite.height = sh;
          const sctx = sprite.getContext('2d', { alpha: true });

          const palette = MODE === 'offline'
            ? (IS_DARK
              ? { bevel:'#8f8b84', face:'#cac7c0', highlight:'#dedbd4', innerSide:'#a09c94', side:'#636059', eye:'#35332f', mouth:'#85817a', shadow:'rgba(0,0,0,0.36)' }
              : { bevel:'#918d84', face:'#d6d3cb', highlight:'#eae8e2', innerSide:'#a39f96', side:'#68645d', eye:'#3b3934', mouth:'#8a867e', shadow:'rgba(24,24,23,0.14)' })
            : (IS_DARK
              ? { bevel:'#ff8a55', face:'#ffd6be', highlight:'#fff1e8', innerSide:'#ff7034', side:'#fa500f', eye:'#461400', mouth:'#f37d4a', shadow:'rgba(0,0,0,0.38)' }
              : { bevel:'#ff8147', face:'#ffd5bc', highlight:'#fff0e6', innerSide:'#ff6c2e', side:'#fa500f', eye:'#461400', mouth:'#ef7642', shadow:'rgba(250,80,15,0.18)' });

          let hop = 0, hopVel = 0, tapImpulse = 0;
          let last = performance.now();
          let t = 0;

          canvas.addEventListener('click', () => { tapImpulse = 1; });

          function frame(now) {
            const dt = Math.min(0.04, Math.max(0.004, (now - last) / 1000));
            last = now;
            t += dt;

            if (tapImpulse > 0) {
              hopVel = MODE === 'offline' ? -80 : -155;
              tapImpulse = 0;
            }
            // Spring physics back to rest
            const k = 180, d = 14;
            hopVel += (-k * hop - d * hopVel) * dt;
            hop += hopVel * dt;

            const isOffline = MODE === 'offline';
            const bob = isOffline
              ? Math.sin(t * 1.45) * 3.0 + hop
              : Math.sin(t * 2.2) * 4.5 + hop;
            const sway = isOffline
              ? Math.sin(t * 0.9) * 2.2
              : Math.sin(t * 1.1) * 1.2;

            const stretch = Math.max(-0.1, Math.min(0.14, -hopVel / 900));
            const sx = 1 - stretch * 0.65;
            const sy = 1 + stretch;

            // Blinking & gaze
            const blinkCycle = t % 6.4;
            const isBlink = isOffline
              ? (Math.sin(t * 1.2) > -0.35)
              : ((blinkCycle > 2.9 && blinkCycle < 3.06) || (blinkCycle > 5.7 && blinkCycle < 5.83));

            let gx = 0, gy = 0;
            if (!isOffline) {
              const step = Math.floor(t / 1.9) % 6;
              if (step === 1) gx = -1;
              else if (step === 3) gx = 1;
              else if (step === 4) { gx = 1; gy = -0.6; }
              else if (step === 5) { gx = -0.6; gy = -0.4; }
            } else {
              gy = 0.6;
            }

            sctx.clearRect(0, 0, sw, sh);
            for (let r = 0; r < GH; r++) {
              const row = GRID[r];
              for (let c = 0; c < GW; c++) {
                const ch = row[c];
                if (ch === '.') continue;
                if (ch === 'B') sctx.fillStyle = palette.bevel;
                else if (ch === 'F') sctx.fillStyle = palette.face;
                else if (ch === 'H') sctx.fillStyle = palette.highlight;
                else if (ch === 'S') sctx.fillStyle = palette.innerSide;
                else sctx.fillStyle = palette.side;
                sctx.fillRect(c * PU, r * PU, PU, PU);
              }
            }

            const eyeY = Math.max(2, Math.min(4, Math.round(3 + gy)));
            const lx = Math.max(3, Math.min(5, Math.round(4 + gx)));
            const rx = Math.max(5, Math.min(7, Math.round(6 + gx)));
            sctx.fillStyle = palette.eye;
            if (isBlink) {
              sctx.fillRect(lx * PU, Math.round((eyeY + 0.4) * PU), PU, Math.max(3, Math.round(0.42 * PU)));
              sctx.fillRect(rx * PU, Math.round((eyeY + 0.4) * PU), PU, Math.max(3, Math.round(0.42 * PU)));
            } else {
              sctx.fillRect(lx * PU, eyeY * PU, PU, PU);
              sctx.fillRect(rx * PU, eyeY * PU, PU, PU);
            }

            const mx = (lx + rx) / 2;
            sctx.fillStyle = palette.mouth;
            if (isOffline) {
              sctx.fillRect(Math.round(mx * PU), Math.round((eyeY + 1.55) * PU), PU, Math.max(3, Math.round(0.42 * PU)));
            } else {
              sctx.fillRect(Math.round(mx * PU), Math.round((eyeY + 1.2) * PU), PU, Math.round(0.9 * PU));
            }

            ctx.clearRect(0, 0, LW, LH);
            ctx.imageSmoothingEnabled = false;

            const baseBottom = 130;
            const shadowY = 138;
            const lift = Math.max(0.75, Math.min(1.12, 1 + bob / 44));
            const shW = Math.round(80 * lift);
            const shX = Math.round(LW / 2 + sway * 0.5 - shW / 2);
            ctx.fillStyle = palette.shadow;
            ctx.fillRect(shX, shadowY, shW, 6);
            ctx.fillRect(shX + 8, shadowY - 2, shW - 16, 2);
            ctx.fillRect(shX + 8, shadowY + 6, shW - 16, 2);

            ctx.save();
            ctx.translate(Math.round(LW / 2 + sway), Math.round(baseBottom + bob));
            ctx.scale(sx, sy);
            ctx.imageSmoothingEnabled = false;
            ctx.drawImage(sprite, -sw / 2, -sh, sw, sh);
            ctx.restore();

            // Offline floating signal-lost pixel dots
            if (isOffline) {
              const bx = Math.round(LW / 2 + sway + sw / 2 - 20);
              const by = Math.round(baseBottom + bob - sh - 10);
              const active = Math.floor(t * 2.2) % 3;
              for (let i = 0; i < 3; i++) {
                const sz = 6 + i * 2;
                const offY = i === active ? -4 : 0;
                ctx.fillStyle = i === active ? '#fa500f' : palette.bevel;
                ctx.globalAlpha = i === active ? 0.95 : 0.45;
                ctx.fillRect(bx + i * 11, by - i * 4 + offY, sz, sz);
              }
              ctx.globalAlpha = 1;
            }

            requestAnimationFrame(frame);
          }
          requestAnimationFrame(frame);
        })();
    """.trimIndent()

    private fun buildHealthJson(): String {
        val diag = SoodohEngine.diagnostics()
        val obj = JSONObject().apply {
            put("app", "soodoh-browse")
            put("version", BuildConfig.VERSION_NAME)
            put("chromiumVersion", diag.chromiumVersion)
            put("language", SoodohEngine.activeAcceptLanguages)
            put("shieldsEnabled", SoodohPreferences.adBlockEnabled.value)
            put("extensionsInstalled", ExtensionsManager.extensions.value.size)
        }
        return obj.toString(2)
    }

    private fun buildInfoHtml(dark: Boolean): String {
        val diag = SoodohEngine.diagnostics()
        val shieldStatus = AdBlockFilterManager.status.value
        val blockedTotal = AdBlockFilterManager.blockedTotal.value
        val extensions = ExtensionsManager.extensions.value
        val shieldState = if (SoodohPreferences.adBlockEnabled.value) "On" else "Off"
        val cookiesState = if (SoodohPreferences.blockThirdPartyCookies.value) "Blocked" else "Allowed"
        val desktopDefault = if (SoodohPreferences.desktopSiteDefault.value) "On" else "Off"
        val langs = escapeHtml(SoodohEngine.activeAcceptLanguages.replace(",", ", ").ifBlank { "en-US, en" })
        val crVersion = escapeHtml(diag.chromiumVersion.ifBlank { "Chromium" })
        val appVersion = escapeHtml(BuildConfig.VERSION_NAME)
        val formattedBlocked = NumberFormat.getIntegerInstance(Locale.US).format(blockedTotal)
        val ruleLabel = if (shieldStatus.totalRules >= 1000) {
            "${shieldStatus.totalRules / 1000}k active rules"
        } else if (shieldStatus.totalRules > 0) {
            "${shieldStatus.totalRules} active rules"
        } else {
            "Ready"
        }
        val extSummary = when (extensions.size) {
            0 -> "None installed"
            1 -> "1 installed"
            else -> "${extensions.size} installed"
        }
        val extListHtml = if (extensions.isNotEmpty()) {
            extensions.joinToString("") { ext ->
                val state = if (ext.enabled) "Enabled" else "Paused"
                val ver = if (ext.version.isNotBlank()) " v${escapeHtml(ext.version)}" else ""
                "<div class=\"row\"><span class=\"k\">${escapeHtml(ext.name)}$ver</span><span class=\"v\">$state</span></div>"
            }
        } else {
            ""
        }
        val themeLabel = if (dark) "Dark" else "Light"

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>About soodoh-browse</title>
              <style>
                ${themePaletteCss(dark)}
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 26px 18px 96px;
                  font: 15px/1.45 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background: var(--bg);
                  color: var(--text);
                }
                .wrap { max-width: 520px; margin: 0 auto; }
                .hero {
                  display: flex;
                  flex-direction: column;
                  align-items: center;
                  text-align: center;
                  margin-bottom: 22px;
                }
                .avatar {
                  width: 96px; height: 80px;
                  image-rendering: pixelated;
                  cursor: pointer;
                  -webkit-tap-highlight-color: transparent;
                  margin-bottom: 8px;
                }
                h1 { font-size: 24px; margin: 0 0 4px; font-weight: 700; letter-spacing: -0.025em; color: var(--text); }
                .subtitle { margin: 0 0 10px; color: var(--muted); font-size: 13.5px; }
                .badge {
                  display: inline-block;
                  padding: 4px 10px;
                  border-radius: 999px;
                  font-size: 12px;
                  font-weight: 600;
                  background: var(--pill-bg);
                  color: var(--pill-text);
                }
                .section-title {
                  font-size: 11.5px; font-weight: 600; color: var(--muted);
                  letter-spacing: 0.04em; text-transform: uppercase;
                  margin: 0 0 8px 6px;
                }
                .card {
                  background: var(--card);
                  border: 1px solid var(--border);
                  border-radius: 16px;
                  overflow: hidden;
                  margin-bottom: 18px;
                }
                .row {
                  display: flex; align-items: center; justify-content: space-between;
                  gap: 14px; padding: 13px 16px;
                  border-bottom: 1px solid var(--divider);
                }
                .row:last-child { border-bottom: none; }
                .k { color: var(--muted); font-size: 13.5px; }
                .v { color: var(--text); font-weight: 600; font-size: 13.5px; text-align: right; word-break: break-word; }
                .foot { text-align: center; color: var(--muted); font-size: 12px; margin-top: 8px; }
              </style>
            </head>
            <body>
              <div class="wrap">
                <div class="hero">
                  <canvas id="soodoh-blob" class="avatar" aria-label="Soodoh companion"></canvas>
                  <h1>soodoh-browse</h1>
                  <p class="subtitle">Fast, private mobile browser</p>
                  <span class="badge">v$appVersion</span>
                </div>

                <div class="section-title">Browser</div>
                <div class="card">
                  <div class="row"><span class="k">Version</span><span class="v">$appVersion</span></div>
                  <div class="row"><span class="k">Engine</span><span class="v">Chromium $crVersion</span></div>
                  <div class="row"><span class="k">Architecture</span><span class="v">arm64-v8a</span></div>
                  <div class="row"><span class="k">Language</span><span class="v">$langs</span></div>
                  <div class="row"><span class="k">Appearance</span><span class="v">$themeLabel</span></div>
                  <div class="row"><span class="k">Desktop site default</span><span class="v">$desktopDefault</span></div>
                </div>

                <div class="section-title">Privacy &amp; Shield</div>
                <div class="card">
                  <div class="row"><span class="k">Ad &amp; tracker shield</span><span class="v">$shieldState</span></div>
                  <div class="row"><span class="k">Total blocked</span><span class="v">$formattedBlocked</span></div>
                  <div class="row"><span class="k">Filter lists</span><span class="v">$ruleLabel</span></div>
                  <div class="row"><span class="k">Third-party cookies</span><span class="v">$cookiesState</span></div>
                </div>

                <div class="section-title">Extensions</div>
                <div class="card">
                  <div class="row"><span class="k">Installed</span><span class="v">$extSummary</span></div>
                  $extListHtml
                </div>

                <p class="foot">Tap the companion above to say hello</p>
              </div>
              <script>${boxyAvatarScript("idle", dark)}</script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildOfflineHtml(url: String, dark: Boolean): String {
        val safeUrl = escapeHtml(url)
        val retryJs = if (url.startsWith("http://") || url.startsWith("https://")) {
            "location.href='${url.replace("'", "\\'")}'"
        } else {
            "history.back()"
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>No connection</title>
              <style>
                ${themePaletteCss(dark)}
                * { box-sizing: border-box; }
                body {
                  margin: 0; min-height: 100vh;
                  display: flex; align-items: center; justify-content: center;
                  padding: 24px;
                  font: 15px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background: var(--bg); color: var(--text);
                }
                .card {
                  max-width: 390px; width: 100%;
                  background: var(--card);
                  border: 1px solid var(--border);
                  border-radius: 22px;
                  padding: 30px 24px 26px;
                  text-align: center;
                }
                .avatar {
                  width: 112px; height: 94px;
                  image-rendering: pixelated;
                  cursor: pointer;
                  -webkit-tap-highlight-color: transparent;
                  margin: 0 auto 12px;
                  display: block;
                }
                h1 { font-size: 21px; margin: 0 0 8px; font-weight: 700; letter-spacing: -0.02em; color: var(--text); }
                p { margin: 0 0 22px; color: var(--muted); font-size: 13.5px; word-break: break-word; }
                button {
                  border: none; border-radius: 999px;
                  padding: 12px 24px;
                  background: var(--accent); color: var(--accent-text);
                  font-weight: 600; font-size: 14px;
                  cursor: pointer;
                }
              </style>
            </head>
            <body>
              <div class="card">
                <canvas id="soodoh-blob" class="avatar" aria-label="Offline companion"></canvas>
                <h1>No internet connection</h1>
                <p>${if (safeUrl.isNotBlank()) "Could not reach $safeUrl. Check your Wi-Fi or mobile data and try again." else "Check your Wi-Fi or mobile data and try again."}</p>
                <button onclick="$retryJs">Try again</button>
              </div>
              <script>${boxyAvatarScript("offline", dark)}</script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun extractQueryParam(query: String, key: String): String? {
        if (query.isBlank()) return null
        return query.split('&')
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    }

    private fun escapeHtml(raw: String): String = Html.escapeHtml(raw)
}
