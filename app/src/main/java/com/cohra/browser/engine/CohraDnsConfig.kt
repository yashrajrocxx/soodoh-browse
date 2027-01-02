package com.cohra.browser.engine

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.cefrium.Cefrium
import com.cefrium.CefriumSecureDnsMode
import java.net.URI

/**
 * Verified Secure DNS (DoH) presets backed directly by Cefrium 0.24.1's native
 * `Cefrium.setSecureDns(CefriumSecureDnsMode, String)` JNI hook (live at runtime).
 */
enum class SecureDnsPreset(
    val key: String,
    val label: String,
    val subtitle: String,
    val cefriumMode: CefriumSecureDnsMode,
    val template: String,
) {
    SYSTEM(
        key = "system",
        label = "System",
        subtitle = "Automatic OS DNS",
        cefriumMode = CefriumSecureDnsMode.AUTOMATIC,
        template = "",
    ),
    CLOUDFLARE(
        key = "cloudflare",
        label = "Cloudflare",
        subtitle = "1.1.1.1 · DoH",
        cefriumMode = CefriumSecureDnsMode.SECURE,
        template = "https://cloudflare-dns.com/dns-query",
    ),
    QUAD9(
        key = "quad9",
        label = "Quad9",
        subtitle = "9.9.9.9 · Malware blocking",
        cefriumMode = CefriumSecureDnsMode.SECURE,
        template = "https://dns.quad9.net/dns-query",
    ),
    NEXTDNS(
        key = "nextdns",
        label = "NextDNS",
        subtitle = "dns.nextdns.io",
        cefriumMode = CefriumSecureDnsMode.SECURE,
        template = "https://dns.nextdns.io",
    ),
    CUSTOM(
        key = "custom",
        label = "Custom",
        subtitle = "Custom HTTPS DoH endpoint",
        cefriumMode = CefriumSecureDnsMode.SECURE,
        template = "",
    ),
    ;

    companion object {
        fun fromKey(raw: String?): SecureDnsPreset =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

object CohraDnsConfig {
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Strictly validates a custom DoH URI template:
     * - Must use `https://` scheme
     * - Must have a valid non-empty host
     * - Must contain no whitespace or control characters
     * - Allows optional RFC 8484 `{?dns}` template suffix
     *
     * Returns the trimmed valid template, or `null` if invalid.
     */
    fun validateCustomDohTemplate(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        // Strip optional RFC 8484 {?dns} variable for standard URI parsing
        val probe = trimmed.replace("{?dns}", "")
        if (probe.contains('{') || probe.contains('}')) return null
        val uri = runCatching { URI(probe) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty() || !host.contains('.')) return null
        if (host.startsWith('.') || host.endsWith('.')) return null
        return trimmed
    }

    /**
     * Resolves the effective `(CefriumSecureDnsMode, template)` pair for a given preset + custom URL.
     * Falls back safely to `AUTOMATIC` if `CUSTOM` has an invalid/empty template.
     */
    fun resolveCefriumConfig(
        preset: SecureDnsPreset,
        customTemplate: String,
    ): Pair<CefriumSecureDnsMode, String> = when (preset) {
        SecureDnsPreset.SYSTEM -> CefriumSecureDnsMode.AUTOMATIC to ""
        SecureDnsPreset.CUSTOM -> {
            val valid = validateCustomDohTemplate(customTemplate)
            if (valid != null) CefriumSecureDnsMode.SECURE to valid
            else CefriumSecureDnsMode.AUTOMATIC to ""
        }
        else -> preset.cefriumMode to preset.template
    }

    /**
     * Applies the current Secure DNS configuration live to Chromium via `Cefrium.setSecureDns(...)`.
     * Safe to call from any thread; dispatches to main thread as required by Cefrium.
     */
    fun applyLive(
        preset: SecureDnsPreset = CohraPreferences.secureDnsPreset.value,
        customTemplate: String = CohraPreferences.secureDnsCustomUrl.value,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        val (mode, template) = resolveCefriumConfig(preset, customTemplate)
        val apply = Runnable {
            val ok = if (Cefrium.isInitialized()) {
                runCatching { Cefrium.setSecureDns(mode, template) }
                    .onFailure { Log.w("CohraDnsConfig", "setSecureDns failed", it) }
                    .getOrDefault(false)
            } else {
                false
            }
            onResult?.invoke(ok)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
        }
    }
}
