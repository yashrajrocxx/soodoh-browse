package com.cohra.browser.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumRequestChange
import com.cefrium.CefriumResourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class AdBlockFilterList(
    val id: String,
    val title: String,
    val description: String,
    val url: String,
    val enabled: Boolean,
    val isBuiltIn: Boolean,
    val ruleCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
)

data class CosmeticPayload(
    val hideSelectors: List<String>,
    val styleSelectors: List<Pair<String, String>>,
    val exceptions: Set<String>,
    val genericHide: Boolean,
    val injectedScript: String,
)

@Immutable
data class AdBlockStatus(
    val engineVersion: String = "0.14.0",
    val nativeLoaded: Boolean = false,
    val isReady: Boolean = false,
    val isUpdating: Boolean = false,
    val totalRules: Int = 0,
    val compiledSizeBytes: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val statusText: String = "Initializing...",
)

/**
 * Manages Cohra Shields (`adblock-rust` `0.14.0`) filter lists, compiled FlatBuffer cache,
 * custom user rules, cosmetic filtering toggles, and thread-safe network blocking.
 */
object AdBlockFilterManager : CohraAdBlocker {
    private const val PREFS_NAME = "cohra_adblock_prefs"
    private const val KEY_LISTS_JSON = "filter_lists_json"
    private const val KEY_CUSTOM_RULES = "custom_rules_text"
    private const val KEY_COSMETIC_ENABLED = "cosmetic_filtering_enabled"
    private const val KEY_LAST_COMPILED_MS = "last_compiled_ms"
    private const val KEY_COMPILED_SIZE = "compiled_size_bytes"
    private const val KEY_TOTAL_RULES = "total_rules"
    private const val KEY_TOTAL_BLOCKED = "total_blocked_requests"
    private const val AUTO_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val MAX_LIST_BYTES = 16 * 1024 * 1024

    private val DEFAULT_LISTS = listOf(
        AdBlockFilterList(
            id = "easylist",
            title = "EasyList",
            description = "Primary international ad-blocking filter list",
            url = "https://easylist.to/easylist/easylist.txt",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "easyprivacy",
            title = "EasyPrivacy",
            description = "Blocks web trackers, analytics, and telemetry beacons",
            url = "https://easylist.to/easylist/easyprivacy.txt",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "ubo_filters",
            title = "uBlock Origin Filters",
            description = "Core uBlock ads, anti-adblock, and cosmetic fixes",
            url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "ubo_privacy",
            title = "uBlock Origin Privacy",
            description = "Additional tracking parameters and privacy protections",
            url = "https://ublockorigin.github.io/uAssets/filters/privacy.txt",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "adguard_mobile",
            title = "AdGuard Mobile Ads",
            description = "Mobile banner, sticky bar, and interstitial ad rules",
            url = "https://filters.adtidy.org/extension/ublock/filters/11.txt",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "peter_lowe",
            title = "Peter Lowe's List",
            description = "Compact curated ad and tracking server host list",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=1&mimetype=plaintext",
            enabled = true,
            isBuiltIn = true,
        ),
        AdBlockFilterList(
            id = "fanboy_annoyance",
            title = "Fanboy's Annoyance List",
            description = "Cookie notices, newsletter popups, and social widgets",
            url = "https://secure.fanboy.co.nz/fanboy-annoyance.txt",
            enabled = false,
            isBuiltIn = true,
        ),
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    private val MAX_COSMETIC_CACHE_HOSTS = 48
    private val initialized = AtomicBoolean(false)
    private val updateInFlight = AtomicBoolean(false)
    private val blockedCounter = AtomicLong(0L)
    private val cosmeticCache: MutableMap<String, CosmeticPayload> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CosmeticPayload>(MAX_COSMETIC_CACHE_HOSTS, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CosmeticPayload>?): Boolean =
                size > MAX_COSMETIC_CACHE_HOSTS
        },
    )
    private val pendingPersistBlocked = AtomicBoolean(false)

    /** Single-entry per-thread handoff from shouldBlock() to maybeRewriteRequest() to avoid duplicate Rust JNI calls. */
    private class CachedCheck(val url: String, val rewrittenUrl: String?)
    private val lastThreadCheck = ThreadLocal<CachedCheck?>()

    private val _lists = MutableStateFlow(DEFAULT_LISTS)
    val lists: StateFlow<List<AdBlockFilterList>> = _lists.asStateFlow()

    private val _customRules = MutableStateFlow("")
    val customRules: StateFlow<String> = _customRules.asStateFlow()

    private val _cosmeticEnabled = MutableStateFlow(true)
    val cosmeticEnabled: StateFlow<Boolean> = _cosmeticEnabled.asStateFlow()

    private val _blockedTotal = MutableStateFlow(0L)
    val blockedTotal: StateFlow<Long> = _blockedTotal.asStateFlow()

    private val _status = MutableStateFlow(AdBlockStatus())
    val status: StateFlow<AdBlockStatus> = _status.asStateFlow()

    private fun adblockDir(ctx: Context): File = File(ctx.filesDir, "adblock").apply { mkdirs() }
    private fun listCacheFile(ctx: Context, id: String): File =
        File(adblockDir(ctx), "list_${id.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.txt")
    private fun compiledDatFile(ctx: Context): File = File(adblockDir(ctx), "compiled_engine.dat")

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val ctx = context.applicationContext
        appContext = ctx
        val sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp

        _lists.value = loadSavedLists(sp)
        _customRules.value = sp.getString(KEY_CUSTOM_RULES, "").orEmpty()
        _cosmeticEnabled.value = sp.getBoolean(KEY_COSMETIC_ENABLED, true)
        val savedBlocked = sp.getLong(KEY_TOTAL_BLOCKED, 0L)
        blockedCounter.set(savedBlocked)
        _blockedTotal.value = savedBlocked

        val lastCompiled = sp.getLong(KEY_LAST_COMPILED_MS, 0L)
        val compiledSize = sp.getInt(KEY_COMPILED_SIZE, 0)
        val totalRules = sp.getInt(KEY_TOTAL_RULES, 0)
        val loaded = RustAdBlockNative.isLibraryLoaded

        _status.value = AdBlockStatus(
            engineVersion = RustAdBlockNative.version,
            nativeLoaded = loaded,
            isReady = false,
            totalRules = totalRules,
            compiledSizeBytes = compiledSize,
            lastUpdatedMs = lastCompiled,
            statusText = if (loaded) "Loading shields…" else "Fallback blocker active",
        )

        if (!loaded) return

        CohraEngine.ioScope.launch(Dispatchers.IO) {
            val dat = compiledDatFile(ctx)
            val loadedFromDat = dat.isFile && RustAdBlockNative.loadFromFile(dat.absolutePath)
            if (loadedFromDat) {
                _status.update {
                    it.copy(
                        isReady = true,
                        statusText = "Active · ${formatRules(totalRules)} rules",
                    )
                }
            } else {
                // Compile bundled baseline rules immediately so blocking works offline on first launch.
                val baseline = readBaselineAssets(ctx)
                val custom = _customRules.value
                val combined = if (custom.isNotBlank()) "$baseline\n$custom" else baseline
                if (RustAdBlockNative.installFromText(combined)) {
                    val baseRules = countRules(combined)
                    _status.update {
                        it.copy(
                            isReady = true,
                            totalRules = baseRules,
                            statusText = "Baseline active · syncing lists…",
                        )
                    }
                }
            }

            // Refresh stale lists automatically if adblock is enabled.
            val needsRefresh = !loadedFromDat ||
                (System.currentTimeMillis() - lastCompiled) > AUTO_REFRESH_INTERVAL_MS ||
                _lists.value.any { it.enabled && !listCacheFile(ctx, it.id).isFile }
            if (needsRefresh && CohraPreferences.adBlockEnabled.value) {
                refreshLists(forceDownload = false)
            }
        }
    }

    /**
     * Never block, rewrite, or inject cosmetic scripts into anti-bot / CAPTCHA verification
     * infrastructure (Cloudflare Turnstile/Managed Challenge, hCaptcha, reCAPTCHA, Arkose, DataDome)
     * so human-verification checks can complete cleanly across normal, private, and Custom Tabs.
     */
    private fun isChallengeInfrastructure(url: String, sourceUrl: String = ""): Boolean {
        if (url.contains("/cdn-cgi/challenge-platform/", ignoreCase = true) ||
            url.contains("/cdn-cgi/bm/", ignoreCase = true) ||
            url.contains("challenges.cloudflare.com", ignoreCase = true) ||
            url.contains("hcaptcha.com", ignoreCase = true) ||
            url.contains("recaptcha.net", ignoreCase = true) ||
            url.contains("google.com/recaptcha", ignoreCase = true) ||
            url.contains("gstatic.com/recaptcha", ignoreCase = true) ||
            url.contains("arkoselabs.com", ignoreCase = true) ||
            url.contains("funcaptcha.com", ignoreCase = true) ||
            url.contains("captcha-delivery.com", ignoreCase = true)
        ) {
            return true
        }
        if (sourceUrl.isNotEmpty()) {
            if (sourceUrl.contains("challenges.cloudflare.com", ignoreCase = true) ||
                sourceUrl.contains("/cdn-cgi/challenge-platform/", ignoreCase = true) ||
                sourceUrl.contains("hcaptcha.com", ignoreCase = true) ||
                sourceUrl.contains("recaptcha.net", ignoreCase = true) ||
                sourceUrl.contains("arkoselabs.com", ignoreCase = true) ||
                sourceUrl.contains("captcha-delivery.com", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    override fun shouldBlock(request: CefriumBrowser.ResourceRequest): Boolean {
        // NOTE: In Cefrium, `request.isMainFrame` is true for EVERY subresource initiated by
        // the top-level frame (scripts, images, XHR, etc.). Only skip actual document navigations.
        val type = request.getType()
        if (type == CefriumResourceType.MAIN_FRAME) return false
        val url = request.url
        if (url.isEmpty() || url.startsWith("data:") || url.startsWith("blob:") || url.startsWith("about:")) {
            return false
        }
        val sourceUrl = request.documentUrl.ifEmpty { request.topLevelUrl }
        if (isChallengeInfrastructure(url, sourceUrl)) return false

        if (!RustAdBlockNative.isReady()) {
            val blocked = AdTrackerBlocklist.isBlockedUrl(url)
            if (blocked) recordBlocked()
            return blocked
        }

        if (CohraPreferences.isShieldDisabledForHost(sourceUrl)) return false
        val reqType = mapResourceType(type)
        val decision = RustAdBlockNative.checkNetwork(
            url = url,
            sourceUrl = sourceUrl,
            requestType = reqType,
            method = fastMethodLower(request.method),
        )
        if (decision == "B") {
            lastThreadCheck.set(null)
            recordBlocked()
            return true
        }
        val rewritten = if (decision != null && decision.startsWith("R:") && decision.length > 2) {
            decision.substring(2)
        } else {
            null
        }
        if (url.indexOf('?') >= 0) {
            lastThreadCheck.set(CachedCheck(url, rewritten))
        }
        return false
    }

    /** Releases cached per-host cosmetic payloads under system memory pressure. */
    fun trimMemory() {
        cosmeticCache.clear()
        lastThreadCheck.remove()
    }

    /** Optional `$removeparam` rewrite applied synchronously on Chromium's network thread. */
    fun maybeRewriteRequest(request: CefriumBrowser.ResourceRequest): CefriumRequestChange? {
        if (!CohraPreferences.adBlockEnabled.value || !RustAdBlockNative.isReady()) return null
        val type = request.getType()
        if (type == CefriumResourceType.IMAGE ||
            type == CefriumResourceType.FONT ||
            type == CefriumResourceType.MEDIA ||
            type == CefriumResourceType.STYLESHEET ||
            type == CefriumResourceType.FAVICON
        ) {
            return null
        }
        val url = request.url
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        if (url.indexOf('?') < 0) return null
        // Never redirect POST/PUT/PATCH/DELETE (e.g. OAuth callbacks or checkout forms).
        val method = fastMethodLower(request.method)
        if (method != "get" && method != "head") return null

        val cached = lastThreadCheck.get()
        if (cached != null && cached.url == url) {
            lastThreadCheck.set(null)
            val rewritten = cached.rewrittenUrl ?: return null
            if (rewritten != url && (rewritten.startsWith("http://") || rewritten.startsWith("https://"))) {
                recordBlocked()
                return CefriumRequestChange().redirectTo(rewritten)
            }
            return null
        }

        val sourceUrl = request.documentUrl.ifEmpty { request.topLevelUrl }
        if (isChallengeInfrastructure(url, sourceUrl)) return null
        if (CohraPreferences.isShieldDisabledForHost(sourceUrl)) return null
        val reqType = mapResourceType(type)
        val decision = RustAdBlockNative.checkNetwork(
            url = url,
            sourceUrl = sourceUrl,
            requestType = reqType,
            method = method,
        ) ?: return null
        if (decision.startsWith("R:") && decision.length > 2) {
            val rewritten = decision.substring(2)
            if (rewritten != url && (rewritten.startsWith("http://") || rewritten.startsWith("https://"))) {
                recordBlocked()
                return CefriumRequestChange().redirectTo(rewritten)
            }
        }
        return null
    }

    private fun fastMethodLower(method: String): String = when (method) {
        "GET", "get" -> "get"
        "POST", "post" -> "post"
        "HEAD", "head" -> "head"
        "OPTIONS", "options" -> "options"
        "PUT", "put" -> "put"
        "DELETE", "delete" -> "delete"
        "PATCH", "patch" -> "patch"
        else -> method.lowercase()
    }

    /**
     * Fetches page-specific cosmetic hiding selectors & scriptlets from the native Rust engine
     * and returns a compact self-contained JavaScript snippet that injects them cleanly via
     * `document.adoptedStyleSheets` (with `<style>` fallback).
     */
    fun buildCosmeticScript(url: String): String? {
        if (!CohraPreferences.adBlockEnabled.value || !_cosmeticEnabled.value) return null
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        if (isChallengeInfrastructure(url)) return null
        if (!RustAdBlockNative.isReady()) return null

        val host = extractCleanHost(url)
        if (host.isEmpty() || CohraPreferences.isShieldDisabledForHost(host)) return null
        val payload = cosmeticCache[host] ?: run {
            val parsed = parseCosmeticJson(RustAdBlockNative.urlCosmeticResources(url)) ?: return null
            cosmeticCache[host] = parsed
            parsed
        }

        val hideCss = if (payload.hideSelectors.isNotEmpty()) {
            payload.hideSelectors.chunked(200).joinToString("\n") { chunk ->
                chunk.joinToString(",") + "{display:none!important;}"
            }
        } else {
            ""
        }
        val styleCss = payload.styleSelectors.joinToString("\n") { (sel, style) ->
            "$sel{$style}"
        }
        val combinedCss = buildString {
            if (hideCss.isNotEmpty()) append(hideCss)
            if (styleCss.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(styleCss)
            }
        }

        if (combinedCss.isEmpty() && payload.injectedScript.isEmpty()) return null

        val escapedCss = JSONObject.quote(combinedCss)
        val scriptletBlock = if (payload.injectedScript.isNotBlank()) {
            "\ntry{${payload.injectedScript}}catch(_e){}"
        } else {
            ""
        }

        return """
            (function(){
              var css=$escapedCss;
              if(css){
                try{
                  if(document.adoptedStyleSheets){
                    var prev=window.__cohraCosmeticSheet;
                    var s=new CSSStyleSheet();
                    s.replaceSync(css);
                    var sheets=Array.from(document.adoptedStyleSheets).filter(function(x){return x!==prev;});
                    sheets.push(s);
                    document.adoptedStyleSheets=sheets;
                    window.__cohraCosmeticSheet=s;
                  }else{
                    var el=document.getElementById('__cohra_cosmetic');
                    if(!el){
                      el=document.createElement('style');
                      el.id='__cohra_cosmetic';
                      (document.head||document.documentElement).appendChild(el);
                    }
                    el.textContent=css;
                  }
                }catch(_e){
                  try{
                    var el2=document.getElementById('__cohra_cosmetic');
                    if(!el2){
                      el2=document.createElement('style');
                      el2.id='__cohra_cosmetic';
                      (document.head||document.documentElement).appendChild(el2);
                    }
                    el2.textContent=css;
                  }catch(_e2){}
                }
              }$scriptletBlock
            })();
        """.trimIndent()
    }

    /**
     * Returns generic cosmetic hiding CSS for DOM classes/IDs collected in-page on sites without `$generichide`.
     */
    fun resolveGenericCosmeticCss(pageUrl: String, classesJson: String, idsJson: String): String? {
        if (!CohraPreferences.adBlockEnabled.value || !_cosmeticEnabled.value) return null
        if (!RustAdBlockNative.isReady()) return null
        val host = extractCleanHost(pageUrl)
        val payload = cosmeticCache[host] ?: parseCosmeticJson(RustAdBlockNative.urlCosmeticResources(pageUrl))
            ?.also { if (host.isNotEmpty()) cosmeticCache[host] = it }
        if (payload?.genericHide == true) return null

        val exceptionsJson = JSONArray(payload?.exceptions?.toList().orEmpty()).toString()
        val rawSelectors = RustAdBlockNative.hiddenClassIdSelectors(classesJson, idsJson, exceptionsJson)
            ?: return null
        val arr = runCatching { JSONArray(rawSelectors) }.getOrNull() ?: return null
        if (arr.length() == 0) return null
        val selectors = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) selectors.add(s)
        }
        if (selectors.isEmpty()) return null
        return selectors.chunked(200).joinToString("\n") { chunk ->
            chunk.joinToString(",") + "{display:none!important;}"
        }
    }

    /** Small in-page collector that returns unique class/id tokens for generic cosmetic matching. */
    fun buildGenericCollectorJs(): String = """
        (function(){
          try{
            var c={},i={},cn=0,inm=0;
            var els=document.querySelectorAll('[class],[id]');
            var max=Math.min(els.length,900);
            for(var k=0;k<max;k++){
              var e=els[k];
              if(e.id&&inm<200&&!i[e.id]){i[e.id]=1;inm++;}
              var cl=e.classList;
              if(cl&&cn<600){
                for(var j=0;j<cl.length&&cn<600;j++){
                  var t=cl[j];
                  if(t&&!c[t]){c[t]=1;cn++;}
                }
              }
            }
            return JSON.stringify({c:Object.keys(c),i:Object.keys(i)});
          }catch(_e){return '';}
        })();
    """.trimIndent()

    /** Wraps generated generic cosmetic CSS into an idempotent `adoptedStyleSheets` injector. */
    fun buildGenericCssInjectJs(css: String): String {
        val escaped = JSONObject.quote(css)
        return """
            (function(){
              var css=$escaped;
              if(!css)return;
              try{
                if(document.adoptedStyleSheets){
                  var prev=window.__cohraGenericSheet;
                  var s=new CSSStyleSheet();
                  s.replaceSync(css);
                  var sheets=Array.from(document.adoptedStyleSheets).filter(function(x){return x!==prev;});
                  sheets.push(s);
                  document.adoptedStyleSheets=sheets;
                  window.__cohraGenericSheet=s;
                  return;
                }
              }catch(_e){}
              try{
                var el=document.getElementById('__cohra_cosmetic_generic');
                if(!el){
                  el=document.createElement('style');
                  el.id='__cohra_cosmetic_generic';
                  (document.head||document.documentElement).appendChild(el);
                }
                el.textContent=css;
              }catch(_e2){}
            })();
        """.trimIndent()
    }

    /** Returns an isolated-world bootstrap script that scans visible DOM classes/IDs lazily. */
    fun setCosmeticFilteringEnabled(enabled: Boolean) {
        if (_cosmeticEnabled.value == enabled) return
        _cosmeticEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_COSMETIC_ENABLED, enabled)?.apply()
        if (!enabled) cosmeticCache.clear()
    }

    fun toggleList(id: String) {
        val updated = _lists.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        _lists.value = updated
        persistLists(updated)
        recompileEnabledListsAsync()
    }

    fun addCustomList(title: String, rawUrl: String): Boolean {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) return false
        if (_lists.value.any { it.url.equals(cleanUrl, ignoreCase = true) }) return false
        val id = "custom_${System.currentTimeMillis()}"
        val displayTitle = title.trim().ifEmpty {
            extractCleanHost(cleanUrl).ifEmpty { "Custom list" }
        }
        val newList = AdBlockFilterList(
            id = id,
            title = displayTitle,
            description = cleanUrl,
            url = cleanUrl,
            enabled = true,
            isBuiltIn = false,
        )
        val updated = _lists.value + newList
        _lists.value = updated
        persistLists(updated)
        refreshLists(forceDownload = false)
        return true
    }

    fun removeCustomList(id: String) {
        val target = _lists.value.firstOrNull { it.id == id } ?: return
        if (target.isBuiltIn) return
        val updated = _lists.value.filterNot { it.id == id }
        _lists.value = updated
        persistLists(updated)
        appContext?.let { runCatching { listCacheFile(it, id).delete() } }
        recompileEnabledListsAsync()
    }

    fun setCustomRules(rules: String) {
        val trimmed = rules.trim()
        if (_customRules.value == trimmed) return
        _customRules.value = trimmed
        prefs?.edit()?.putString(KEY_CUSTOM_RULES, trimmed)?.apply()
        recompileEnabledListsAsync()
    }

    fun refreshLists(forceDownload: Boolean = true) {
        val ctx = appContext ?: return
        if (!RustAdBlockNative.isLibraryLoaded) return
        if (!updateInFlight.compareAndSet(false, true)) return

        _status.update {
            it.copy(
                isUpdating = true,
                statusText = if (forceDownload) "Updating filter lists…" else "Syncing filter lists…",
            )
        }

        CohraEngine.ioScope.launch(Dispatchers.IO) {
            try {
                val now = System.currentTimeMillis()
                val updatedLists = _lists.value.map { list ->
                    if (!list.enabled) return@map list
                    val cacheFile = listCacheFile(ctx, list.id)
                    val isStale = !cacheFile.isFile ||
                        (now - cacheFile.lastModified()) > AUTO_REFRESH_INTERVAL_MS
                    if (forceDownload || isStale) {
                        val downloaded = downloadText(list.url)
                        if (downloaded != null && downloaded.length > 32) {
                            runCatching { cacheFile.writeText(downloaded) }
                            list.copy(
                                ruleCount = countRules(downloaded),
                                lastUpdatedMs = now,
                            )
                        } else {
                            list
                        }
                    } else if (list.ruleCount == 0 && cacheFile.isFile) {
                        val existing = runCatching { cacheFile.readText() }.getOrNull()
                        if (!existing.isNullOrEmpty()) {
                            list.copy(ruleCount = countRules(existing))
                        } else {
                            list
                        }
                    } else {
                        list
                    }
                }
                _lists.value = updatedLists
                persistLists(updatedLists)
                compileNow(ctx, updatedLists)
            } finally {
                updateInFlight.set(false)
            }
        }
    }

    private fun recompileEnabledListsAsync() {
        val ctx = appContext ?: return
        if (!RustAdBlockNative.isLibraryLoaded) return
        _status.update { it.copy(isUpdating = true, statusText = "Rebuilding filter engine…") }
        CohraEngine.ioScope.launch(Dispatchers.IO) {
            compileNow(ctx, _lists.value)
        }
    }

    private fun compileNow(ctx: Context, currentLists: List<AdBlockFilterList>) {
        val jsonArray = JSONArray()
        var totalRules = 0

        val baseline = readBaselineAssets(ctx)
        if (baseline.isNotBlank()) {
            jsonArray.put(baseline)
            totalRules += countRules(baseline)
        }

        currentLists.filter { it.enabled }.forEach { list ->
            val file = listCacheFile(ctx, list.id)
            if (file.isFile) {
                val text = runCatching { file.readText() }.getOrNull()
                if (!text.isNullOrBlank()) {
                    jsonArray.put(text)
                    totalRules += countRules(text)
                }
            }
        }

        val userRules = _customRules.value
        if (userRules.isNotBlank()) {
            jsonArray.put(userRules)
            totalRules += countRules(userRules)
        }

        val datPath = compiledDatFile(ctx).absolutePath
        val bytes = RustAdBlockNative.compileListsJson(jsonArray.toString(), datPath)
        cosmeticCache.clear()
        val now = System.currentTimeMillis()
        if (bytes > 0) {
            prefs?.edit()
                ?.putLong(KEY_LAST_COMPILED_MS, now)
                ?.putInt(KEY_COMPILED_SIZE, bytes)
                ?.putInt(KEY_TOTAL_RULES, totalRules)
                ?.apply()
            _status.update {
                it.copy(
                    isReady = true,
                    isUpdating = false,
                    totalRules = totalRules,
                    compiledSizeBytes = bytes,
                    lastUpdatedMs = now,
                    statusText = "Active · ${formatRules(totalRules)} rules",
                )
            }
        } else {
            _status.update {
                it.copy(
                    isUpdating = false,
                    statusText = "Compile warning ($bytes)",
                )
            }
        }
    }

    private fun recordBlocked() {
        val total = blockedCounter.incrementAndGet()
        _blockedTotal.value = total
        if (pendingPersistBlocked.compareAndSet(false, true)) {
            CohraEngine.ioScope.launch(Dispatchers.IO) {
                prefs?.edit()?.putLong(KEY_TOTAL_BLOCKED, blockedCounter.get())?.apply()
                pendingPersistBlocked.set(false)
            }
        }
    }

    private fun downloadText(rawUrl: String): String? = runCatching {
        val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "CohraBrowser/0.6 (Android; arm64)")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.buffered().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_LIST_BYTES) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun readBaselineAssets(ctx: Context): String = runCatching {
        ctx.assets.open("adblock_baseline.txt").bufferedReader().use { it.readText() }
    }.getOrDefault("")

    private fun countRules(text: String): Int {
        var count = 0
        text.lineSequence().forEach { line ->
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith('!') && !t.startsWith('[')) {
                count++
            }
        }
        return count
    }

    private fun formatRules(count: Int): String = when {
        count >= 1_000_000 -> "${count / 1_000_000}.${(count % 1_000_000) / 100_000}M"
        count >= 1_000 -> "${count / 1_000}k"
        else -> count.toString()
    }

    private fun parseCosmeticJson(raw: String?): CosmeticPayload? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val hideArr = obj.optJSONArray("hideSelectors") ?: JSONArray()
            val hide = ArrayList<String>(hideArr.length())
            for (i in 0 until hideArr.length()) {
                val s = hideArr.optString(i)
                if (s.isNotBlank()) hide.add(s)
            }
            val styleArr = obj.optJSONArray("styleSelectors") ?: JSONArray()
            val styles = ArrayList<Pair<String, String>>(styleArr.length())
            for (i in 0 until styleArr.length()) {
                val pair = styleArr.optJSONArray(i) ?: continue
                val sel = pair.optString(0)
                val css = pair.optString(1)
                if (sel.isNotBlank() && css.isNotBlank()) styles.add(sel to css)
            }
            val excArr = obj.optJSONArray("exceptions") ?: JSONArray()
            val exceptions = HashSet<String>(excArr.length())
            for (i in 0 until excArr.length()) {
                val s = excArr.optString(i)
                if (s.isNotBlank()) exceptions.add(s)
            }
            CosmeticPayload(
                hideSelectors = hide,
                styleSelectors = styles,
                exceptions = exceptions,
                genericHide = obj.optBoolean("generichide", false),
                injectedScript = obj.optString("injectedScript", ""),
            )
        }.getOrNull()
    }

    private fun mapResourceType(type: CefriumResourceType?): String = when (type) {
        CefriumResourceType.MAIN_FRAME -> "document"
        CefriumResourceType.SUB_FRAME -> "sub_frame"
        CefriumResourceType.STYLESHEET -> "stylesheet"
        CefriumResourceType.SCRIPT -> "script"
        CefriumResourceType.IMAGE -> "image"
        CefriumResourceType.FONT -> "font"
        CefriumResourceType.MEDIA -> "media"
        CefriumResourceType.XHR -> "xmlhttprequest"
        CefriumResourceType.WORKER, CefriumResourceType.SERVICE_WORKER -> "script"
        CefriumResourceType.PING -> "ping"
        CefriumResourceType.FAVICON -> "image"
        CefriumResourceType.PREFETCH -> "other"
        else -> "other"
    }

    private fun loadSavedLists(sp: SharedPreferences): List<AdBlockFilterList> {
        val raw = sp.getString(KEY_LISTS_JSON, null) ?: return DEFAULT_LISTS
        return runCatching {
            val arr = JSONArray(raw)
            val savedById = mutableMapOf<String, JSONObject>()
            val customs = mutableListOf<AdBlockFilterList>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isEmpty()) continue
                val isBuiltIn = obj.optBoolean("isBuiltIn", false)
                if (isBuiltIn) {
                    savedById[id] = obj
                } else {
                    customs.add(
                        AdBlockFilterList(
                            id = id,
                            title = obj.optString("title", "Custom list"),
                            description = obj.optString("description", obj.optString("url")),
                            url = obj.optString("url"),
                            enabled = obj.optBoolean("enabled", true),
                            isBuiltIn = false,
                            ruleCount = obj.optInt("ruleCount", 0),
                            lastUpdatedMs = obj.optLong("lastUpdatedMs", 0L),
                        ),
                    )
                }
            }
            val builtIns = DEFAULT_LISTS.map { def ->
                val saved = savedById[def.id]
                if (saved != null) {
                    def.copy(
                        enabled = saved.optBoolean("enabled", def.enabled),
                        ruleCount = saved.optInt("ruleCount", def.ruleCount),
                        lastUpdatedMs = saved.optLong("lastUpdatedMs", def.lastUpdatedMs),
                    )
                } else {
                    def
                }
            }
            builtIns + customs.filter { it.url.isNotBlank() }
        }.getOrDefault(DEFAULT_LISTS)
    }

    private fun persistLists(list: List<AdBlockFilterList>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("description", item.description)
                    put("url", item.url)
                    put("enabled", item.enabled)
                    put("isBuiltIn", item.isBuiltIn)
                    put("ruleCount", item.ruleCount)
                    put("lastUpdatedMs", item.lastUpdatedMs)
                },
            )
        }
        prefs?.edit()?.putString(KEY_LISTS_JSON, arr.toString())?.apply()
    }
}
