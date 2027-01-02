package com.cohra.browser.engine

import android.content.Context
import android.text.Html
import com.cefrium.CefriumContentRequest
import com.cefrium.CefriumContentResponse
import com.cefrium.CefriumContentServer
import com.cohra.browser.BuildConfig
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

/**
 * Built-in internal page provider registered on `https://cohra.internal`.
 * Serves minimal, theme-matched internal pages (`cohra://info`, `cohra://offline`)
 * sharing the exact alabaster/obsidian + signal-orange 12x10 pixel Mascot design system.
 */
object CohraContentServer : CefriumContentServer {
    const val ORIGIN = "https://cohra.internal"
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

    /** Translates friendly `cohra://...` internal addresses into the HTTPS virtual origin. */
    fun resolveInternalUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("cohra://", ignoreCase = true)) return null
        val rest = trimmed.substringAfter("://").trimStart('/')
        return "$ORIGIN/$rest"
    }

    private fun isDarkThemeActive(): Boolean {
        val pref = CohraPreferences.darkModeWebsites.value
        if (pref != null) return pref
        val ctx = appContext ?: return true
        return CohraPreferences.isSystemDark(ctx)
    }

    private fun themePaletteCss(dark: Boolean): String = if (dark) {
        """
        :root {
          color-scheme: dark;
          --bg: #0f0f12;
          --bg-glow: rgba(250, 80, 15, 0.14);
          --card: #17171b;
          --border: rgba(255, 255, 255, 0.075);
          --divider: rgba(255, 255, 255, 0.06);
          --text: #faf7f0;
          --muted: #9c968f;
          --accent: #fa500f;
          --accent-press: #d93d04;
          --accent-text: #fff9f5;
          --pill-bg: rgba(250, 80, 15, 0.14);
          --pill-text: #ff9468;
          --shadow: 0 2px 10px rgba(0, 0, 0, 0.28);
        }
        """.trimIndent()
    } else {
        """
        :root {
          color-scheme: light;
          --bg: #f6f4ee;
          --bg-glow: rgba(250, 80, 15, 0.085);
          --card: #faf9f5;
          --border: rgba(28, 25, 23, 0.08);
          --divider: rgba(28, 25, 23, 0.06);
          --text: #1c1917;
          --muted: #6b655e;
          --accent: #fa500f;
          --accent-press: #d93d04;
          --accent-text: #fff9f5;
          --pill-bg: rgba(250, 80, 15, 0.10);
          --pill-text: #d64208;
          --shadow: 0 2px 12px rgba(28, 25, 23, 0.05);
        }
        """.trimIndent()
    }

    private fun sharedMotionCss(): String = """
        @keyframes cohra-rise {
          from { opacity: 0; transform: translateY(10px); }
          to { opacity: 1; transform: translateY(0); }
        }
        @keyframes cohra-pop {
          from { opacity: 0; transform: scale(0.92) translateY(8px); }
          to { opacity: 1; transform: scale(1) translateY(0); }
        }
        .enter-hero { animation: cohra-pop 420ms cubic-bezier(0.22, 1, 0.36, 1) both; }
        .enter-1 { animation: cohra-rise 380ms cubic-bezier(0.22, 1, 0.36, 1) 70ms both; }
        .enter-2 { animation: cohra-rise 380ms cubic-bezier(0.22, 1, 0.36, 1) 130ms both; }
        .enter-3 { animation: cohra-rise 380ms cubic-bezier(0.22, 1, 0.36, 1) 190ms both; }
        @media (prefers-reduced-motion: reduce) {
          .enter-hero, .enter-1, .enter-2, .enter-3 { animation: none; }
        }
    """.trimIndent()

    /**
     * Crisp 3D-extruded 12x10 pixel Mascot canvas matching Cohra's launcher icons & widgets.
     * Pauses cleanly when hidden and respects prefers-reduced-motion.
     */
    private fun boxyAvatarScript(mode: String, dark: Boolean): String = """
        (function() {
          const canvas = document.getElementById('cohra-blob');
          if (!canvas) return;
          const ctx = canvas.getContext('2d', { alpha: true });
          if (!ctx) return;

          const MODE = '$mode';
          const IS_OFFLINE = MODE === 'offline';
          const IS_DARK = $dark;
          const REDUCED = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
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
          const GW = 12, GH = 10, PU = 12;
          const LW = 240, LH = 216;
          canvas.width = LW;
          canvas.height = LH;

          const sw = GW * PU, sh = GH * PU;
          const sprite = document.createElement('canvas');
          sprite.width = sw;
          sprite.height = sh;
          const sctx = sprite.getContext('2d', { alpha: true });

          const palette = IS_OFFLINE
            ? (IS_DARK
              ? { bevel:'#5a5a60', face:'#303036', highlight:'#44444c', innerSide:'#3b3b42', side:'#212126', eye:'#d4d4da', mouth:'#84848c', shadow:'rgba(0,0,0,0.5)', accent:'#fa500f' }
              : { bevel:'#b8b4ac', face:'#e8e5de', highlight:'#f7f5f0', innerSide:'#cfcbc2', side:'#99958c', eye:'#2d2b28', mouth:'#706c65', shadow:'rgba(28,25,23,0.14)', accent:'#fa500f' })
            : (IS_DARK
              ? { bevel:'#ff8a55', face:'#ffd6be', highlight:'#fff2ea', innerSide:'#ff7034', side:'#fa500f', eye:'#3a1100', mouth:'#f37d4a', shadow:'rgba(0,0,0,0.44)', accent:'#fa500f' }
              : { bevel:'#ff8147', face:'#ffd5bc', highlight:'#fff3eb', innerSide:'#ff6c2e', side:'#fa500f', eye:'#461400', mouth:'#ef7642', shadow:'rgba(250,80,15,0.2)', accent:'#fa500f' });

          let hop = 0, hopVel = 0, tapImpulse = 0, ripple = 0;
          let t = 0, last = performance.now(), rafId = 0, running = true;

          canvas.addEventListener('click', function() {
            tapImpulse = 1;
            ripple = 1;
            if (!running) {
              running = true;
              last = performance.now();
              rafId = requestAnimationFrame(frame);
            }
          });

          function render(now) {
            const dt = Math.min(0.04, Math.max(0.004, (now - last) / 1000));
            last = now;
            if (!REDUCED) t += dt;

            if (tapImpulse > 0) {
              hopVel = IS_OFFLINE ? -160 : -220;
              tapImpulse = 0;
            }
            if (ripple > 0) ripple = Math.max(0, ripple - dt * 1.8);

            hopVel += (-185 * hop - 13 * hopVel) * dt;
            hop += hopVel * dt;
            if (Math.abs(hop) < 0.08 && Math.abs(hopVel) < 0.5) {
              hop = 0;
              hopVel = 0;
            }

            const bob = REDUCED
              ? hop
              : (IS_OFFLINE ? Math.sin(t * 1.35) * 4.5 + hop : Math.sin(t * 2.15) * 6.0 + hop);
            const sway = REDUCED
              ? 0
              : (IS_OFFLINE ? Math.sin(t * 0.72) * 3.5 : Math.sin(t * 1.05) * 2.0);
            const stretch = Math.max(-0.1, Math.min(0.14, -hopVel / 1200));
            const sx = 1 - stretch * 0.55;
            const sy = 1 + stretch;

            const bc = t % 5.6;
            const isBlink = !REDUCED && (IS_OFFLINE
              ? ((bc > 2.1 && bc < 2.55) || (bc > 4.6 && bc < 4.82))
              : ((bc > 2.7 && bc < 2.86) || (bc > 4.95 && bc < 5.08)));

            let gx = 0, gy = 0;
            if (!REDUCED) {
              if (!IS_OFFLINE) {
                const s = Math.floor(t / 1.85) % 6;
                if (s === 1) gx = -0.7;
                else if (s === 3) gx = 0.7;
                else if (s === 4) { gx = 0.7; gy = -0.45; }
                else if (s === 5) { gx = -0.5; gy = -0.3; }
              } else {
                const s = Math.floor(t / 2.5) % 4;
                if (s === 1) { gx = -0.65; gy = 0.45; }
                else if (s === 2) { gx = 0.65; gy = 0.45; }
                else gy = 0.55;
              }
            }

            sctx.clearRect(0, 0, sw, sh);
            for (let r = 0; r < GH; r++) {
              const row = GRID[r];
              for (let c = 0; c < GW; c++) {
                const ch = row[c];
                if (ch === '.') continue;
                sctx.fillStyle = ch === 'B' ? palette.bevel
                  : ch === 'F' ? palette.face
                  : ch === 'H' ? palette.highlight
                  : ch === 'S' ? palette.innerSide
                  : palette.side;
                sctx.fillRect(c * PU, r * PU, PU, PU);
              }
            }

            const eyeY = Math.max(2.6, Math.min(3.5, 3 + gy));
            const lx = Math.max(3.5, Math.min(4.6, 4 + gx));
            const rx = Math.max(5.5, Math.min(6.6, 6 + gx));
            sctx.fillStyle = palette.eye;
            if (IS_OFFLINE && !isBlink) {
              sctx.fillRect(Math.round(lx * PU), Math.round((eyeY + 0.36) * PU), PU, Math.round(0.56 * PU));
              sctx.fillRect(Math.round(rx * PU), Math.round((eyeY + 0.36) * PU), PU, Math.round(0.56 * PU));
            } else if (isBlink) {
              sctx.fillRect(Math.round(lx * PU), Math.round((eyeY + 0.42) * PU), PU, Math.round(0.36 * PU));
              sctx.fillRect(Math.round(rx * PU), Math.round((eyeY + 0.42) * PU), PU, Math.round(0.36 * PU));
            } else {
              sctx.fillRect(Math.round(lx * PU), Math.round(eyeY * PU), PU, PU);
              sctx.fillRect(Math.round(rx * PU), Math.round(eyeY * PU), PU, PU);
            }

            const mx = (lx + rx) / 2;
            sctx.fillStyle = palette.mouth;
            if (IS_OFFLINE) {
              sctx.fillRect(Math.round((mx - 0.1) * PU), Math.round((eyeY + 1.4) * PU), Math.round(1.2 * PU), Math.round(0.34 * PU));
              sctx.fillRect(Math.round((mx - 0.45) * PU), Math.round((eyeY + 1.7) * PU), Math.round(0.42 * PU), Math.round(0.32 * PU));
              sctx.fillRect(Math.round((mx + 1.02) * PU), Math.round((eyeY + 1.7) * PU), Math.round(0.42 * PU), Math.round(0.32 * PU));
            } else {
              sctx.fillRect(Math.round(mx * PU), Math.round((eyeY + 1.2) * PU), PU, Math.round(0.86 * PU));
            }

            ctx.clearRect(0, 0, LW, LH);
            ctx.imageSmoothingEnabled = false;

            const baseBottom = 190;
            const shadowY = 198;
            const lift = Math.max(0.72, Math.min(1.12, 1 + bob / 56));
            const shW = Math.round(104 * lift);
            const shX = Math.round(LW / 2 + sway * 0.5 - shW / 2);
            ctx.fillStyle = palette.shadow;
            ctx.fillRect(shX, shadowY, shW, 8);

            if (ripple > 0.01) {
              const prog = 1 - ripple;
              const rw = Math.round(76 + prog * 116);
              const rxPos = Math.round(LW / 2 + sway * 0.5 - rw / 2);
              ctx.save();
              ctx.strokeStyle = palette.accent;
              ctx.globalAlpha = ripple * 0.5;
              ctx.lineWidth = 3;
              ctx.strokeRect(rxPos, shadowY - 2, rw, 12);
              ctx.restore();
            }

            ctx.save();
            ctx.translate(Math.round(LW / 2 + sway), Math.round(baseBottom + bob));
            ctx.scale(sx, sy);
            ctx.imageSmoothingEnabled = false;
            ctx.drawImage(sprite, -sw / 2, -sh, sw, sh);
            ctx.restore();

            // Stepped pixel signal bars above offline companion
            if (IS_OFFLINE) {
              const cx = Math.round(LW / 2 + sway);
              const cy = Math.round(baseBottom + bob - sh - 18);
              const step = Math.floor(t * 2.2) % 4;
              for (let i = 0; i < 3; i++) {
                const bw = 14 + i * 16;
                const by = cy - i * 11;
                const lit = !REDUCED && i === (step % 3);
                ctx.fillStyle = lit ? palette.accent : palette.bevel;
                ctx.globalAlpha = lit ? 0.92 : (IS_DARK ? 0.28 : 0.34);
                ctx.fillRect(Math.round(cx - bw / 2), by, bw, 6);
              }
              ctx.globalAlpha = 1;
              // Crisp orange accent pixel dot at center base
              ctx.fillStyle = palette.accent;
              ctx.fillRect(cx - 4, cy + 9, 8, 6);
            }
          }

          function frame(now) {
            if (document.hidden) {
              running = false;
              return;
            }
            render(now);
            if (REDUCED && hop === 0 && hopVel === 0 && ripple <= 0.01) {
              running = false;
              return;
            }
            rafId = requestAnimationFrame(frame);
          }

          document.addEventListener('visibilitychange', function() {
            if (document.hidden) {
              cancelAnimationFrame(rafId);
              running = false;
            } else if (!running && (!REDUCED || hop !== 0 || ripple > 0)) {
              running = true;
              last = performance.now();
              rafId = requestAnimationFrame(frame);
            }
          });

          render(last);
          if (!REDUCED) rafId = requestAnimationFrame(frame);
        })();
    """.trimIndent()

    private fun buildHealthJson(): String {
        val diag = CohraEngine.diagnostics()
        val obj = JSONObject().apply {
            put("app", "cohra")
            put("version", BuildConfig.VERSION_NAME)
            put("chromiumVersion", diag.chromiumVersion)
            put("language", CohraEngine.activeAcceptLanguages)
            put("shieldsEnabled", CohraPreferences.adBlockEnabled.value)
            put("preloadMode", CohraPreferences.preloadPagesMode.value.key)
            put("safeBrowsingMode", CohraPreferences.safeBrowsingMode.value.key)
            put("extensionsInstalled", ExtensionsManager.extensions.value.size)
        }
        return obj.toString(2)
    }

    private fun buildInfoHtml(dark: Boolean): String {
        val diag = CohraEngine.diagnostics()
        val shieldStatus = AdBlockFilterManager.status.value
        val blockedTotal = AdBlockFilterManager.blockedTotal.value
        val extensions = ExtensionsManager.extensions.value
        val shieldState = if (CohraPreferences.adBlockEnabled.value) "On" else "Off"
        val cookiesState = if (CohraPreferences.blockThirdPartyCookies.value) "Blocked" else "Allowed"
        val desktopDefault = if (CohraPreferences.desktopSiteDefault.value) "On" else "Off"
        val preloadLabel = escapeHtml(CohraPreferences.preloadPagesMode.value.label)
        val sbLabel = escapeHtml(CohraPreferences.safeBrowsingMode.value.label)
        val langs = escapeHtml(CohraEngine.activeAcceptLanguages.replace(",", ", ").ifBlank { "en-US, en" })
        val crVersion = escapeHtml(diag.chromiumVersion.ifBlank { "Chromium" })
        val appVersion = escapeHtml(BuildConfig.VERSION_NAME)
        val formattedBlocked = NumberFormat.getIntegerInstance(Locale.US).format(blockedTotal)
        val ruleLabel = when {
            shieldStatus.totalRules >= 1000 -> "${shieldStatus.totalRules / 1000}k rules"
            shieldStatus.totalRules > 0 -> "${shieldStatus.totalRules} rules"
            else -> "Ready"
        }
        val extBodyHtml = if (extensions.isEmpty()) {
            "<div class=\"row\"><span class=\"k\">Installed</span><span class=\"v\">None</span></div>"
        } else {
            extensions.joinToString("") { ext ->
                val state = if (ext.enabled) "Active" else "Paused"
                val ver = if (ext.version.isNotBlank()) " · ${escapeHtml(ext.version)}" else ""
                "<div class=\"row\"><span class=\"k\">${escapeHtml(ext.name)}$ver</span><span class=\"v\">$state</span></div>"
            }
        }

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Cohra Info</title>
              <style>
                ${themePaletteCss(dark)}
                ${sharedMotionCss()}
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  padding: 34px 18px 88px;
                  font: 15px/1.45 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background:
                    radial-gradient(420px 260px at 50% 6%, var(--bg-glow), transparent 72%),
                    var(--bg);
                  color: var(--text);
                }
                .wrap { max-width: 480px; margin: 0 auto; }
                .hero {
                  display: flex;
                  flex-direction: column;
                  align-items: center;
                  text-align: center;
                  margin-bottom: 28px;
                }
                .avatar {
                  width: 156px;
                  height: 140px;
                  image-rendering: pixelated;
                  cursor: pointer;
                  -webkit-tap-highlight-color: transparent;
                  margin-bottom: 8px;
                }
                h1 {
                  font-size: 26px;
                  margin: 0 0 8px;
                  font-weight: 700;
                  letter-spacing: -0.03em;
                }
                .meta {
                  display: inline-flex;
                  align-items: center;
                  gap: 6px;
                  padding: 5px 12px;
                  border-radius: 999px;
                  font-size: 12px;
                  font-weight: 600;
                  background: var(--pill-bg);
                  color: var(--pill-text);
                  letter-spacing: 0.01em;
                }
                .section-title {
                  font-size: 11px;
                  font-weight: 600;
                  color: var(--muted);
                  letter-spacing: 0.06em;
                  text-transform: uppercase;
                  margin: 0 0 8px 6px;
                }
                .card {
                  background: var(--card);
                  border: 1px solid var(--border);
                  border-radius: 18px;
                  overflow: hidden;
                  margin-bottom: 18px;
                  box-shadow: var(--shadow);
                }
                .row {
                  display: flex;
                  align-items: center;
                  justify-content: space-between;
                  gap: 14px;
                  padding: 13px 16px;
                  border-bottom: 1px solid var(--divider);
                }
                .row:last-child { border-bottom: none; }
                .k { color: var(--muted); font-size: 13.5px; }
                .v { color: var(--text); font-weight: 600; font-size: 13.5px; text-align: right; word-break: break-word; }
                .v.accent { color: var(--accent); }
              </style>
            </head>
            <body>
              <div class="wrap">
                <div class="hero enter-hero">
                  <canvas id="cohra-blob" class="avatar" aria-label="Cohra mascot"></canvas>
                  <h1>Cohra</h1>
                  <span class="meta">v$appVersion · Chromium $crVersion</span>
                </div>

                <div class="enter-1">
                  <div class="section-title">Engine</div>
                  <div class="card">
                    <div class="row"><span class="k">Preload pages</span><span class="v accent">$preloadLabel</span></div>
                    <div class="row"><span class="k">Safe Browsing</span><span class="v">$sbLabel</span></div>
                    <div class="row"><span class="k">Language</span><span class="v">$langs</span></div>
                    <div class="row"><span class="k">Desktop default</span><span class="v">$desktopDefault</span></div>
                  </div>
                </div>

                <div class="enter-2">
                  <div class="section-title">Shield</div>
                  <div class="card">
                    <div class="row"><span class="k">Protection</span><span class="v">$shieldState</span></div>
                    <div class="row"><span class="k">Blocked</span><span class="v accent">$formattedBlocked</span></div>
                    <div class="row"><span class="k">Filters</span><span class="v">$ruleLabel</span></div>
                    <div class="row"><span class="k">3rd-party cookies</span><span class="v">$cookiesState</span></div>
                  </div>
                </div>

                <div class="enter-3">
                  <div class="section-title">Extensions</div>
                  <div class="card">$extBodyHtml</div>
                </div>
              </div>
              <script>${boxyAvatarScript("idle", dark)}</script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildOfflineHtml(url: String, dark: Boolean): String {
        val cleanHost = extractDisplayHost(url)
        val safeHost = escapeHtml(cleanHost)
        val retryJs = if (url.startsWith("http://") || url.startsWith("https://")) {
            "location.href='${url.replace("\\", "\\\\").replace("'", "\\'")}'"
        } else {
            "history.back()"
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Offline</title>
              <style>
                ${themePaletteCss(dark)}
                ${sharedMotionCss()}
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  padding: 32px 24px 96px;
                  font: 15px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background:
                    radial-gradient(360px 260px at 50% 42%, var(--bg-glow), transparent 72%),
                    var(--bg);
                  color: var(--text);
                }
                .wrap {
                  max-width: 320px;
                  width: 100%;
                  text-align: center;
                }
                .avatar {
                  width: 184px;
                  height: 166px;
                  image-rendering: pixelated;
                  cursor: pointer;
                  -webkit-tap-highlight-color: transparent;
                  margin: 0 auto 12px;
                  display: block;
                }
                h1 {
                  font-size: 24px;
                  margin: 0 0 6px;
                  font-weight: 700;
                  letter-spacing: -0.03em;
                }
                p {
                  margin: 0 0 26px;
                  color: var(--muted);
                  font-size: 14px;
                  line-height: 1.45;
                  word-break: break-word;
                }
                button {
                  border: none;
                  border-radius: 14px;
                  padding: 13px 30px;
                  background: var(--accent);
                  color: var(--accent-text);
                  font-weight: 600;
                  font-size: 14.5px;
                  letter-spacing: -0.01em;
                  cursor: pointer;
                  transition: transform 120ms cubic-bezier(0.22, 1, 0.36, 1), background-color 120ms ease;
                }
                button:active {
                  transform: scale(0.95);
                  background: var(--accent-press);
                }
              </style>
            </head>
            <body>
              <div class="wrap">
                <canvas id="cohra-blob" class="avatar enter-hero" aria-label="Offline mascot"></canvas>
                <div class="enter-1">
                  <h1>Offline</h1>
                  <p>${if (safeHost.isNotBlank()) "Unable to reach $safeHost" else "No internet connection"}</p>
                  <button onclick="$retryJs">Retry</button>
                </div>
              </div>
              <script>${boxyAvatarScript("offline", dark)}</script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun extractDisplayHost(rawUrl: String): String {
        if (rawUrl.isBlank()) return ""
        val afterScheme = rawUrl.substringAfter("://", rawUrl)
        val hostPort = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        return hostPort.removePrefix("www.").trim()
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
