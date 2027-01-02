package com.cohra.browser.engine

import com.cefrium.CefriumSecureDnsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CohraDnsConfigTest {

    @Test
    fun validateCustomDohTemplate_acceptsValidHttpsTemplatesAndRejectsBadInput() {
        assertEquals(
            "https://dns.quad9.net/dns-query",
            CohraDnsConfig.validateCustomDohTemplate("  https://dns.quad9.net/dns-query  "),
        )
        assertEquals(
            "https://cloudflare-dns.com/dns-query{?dns}",
            CohraDnsConfig.validateCustomDohTemplate("https://cloudflare-dns.com/dns-query{?dns}"),
        )

        assertNull(CohraDnsConfig.validateCustomDohTemplate(""))
        assertNull(CohraDnsConfig.validateCustomDohTemplate("http://dns.quad9.net/dns-query"))
        assertNull(CohraDnsConfig.validateCustomDohTemplate("https://localhost/dns-query"))
        assertNull(CohraDnsConfig.validateCustomDohTemplate("https://dns.quad9.net/dns query"))
        assertNull(CohraDnsConfig.validateCustomDohTemplate("not a url"))
    }

    @Test
    fun resolveCefriumConfig_mapsAllPresetsAndFallsBackSafelyOnInvalidCustom() {
        assertEquals(
            CefriumSecureDnsMode.AUTOMATIC to "",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.SYSTEM, ""),
        )
        assertEquals(
            CefriumSecureDnsMode.SECURE to "https://cloudflare-dns.com/dns-query",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.CLOUDFLARE, ""),
        )
        assertEquals(
            CefriumSecureDnsMode.SECURE to "https://dns.quad9.net/dns-query",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.QUAD9, ""),
        )
        assertEquals(
            CefriumSecureDnsMode.SECURE to "https://dns.nextdns.io",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.NEXTDNS, ""),
        )
        assertEquals(
            CefriumSecureDnsMode.SECURE to "https://dns.adguard-dns.com/dns-query",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.CUSTOM, "https://dns.adguard-dns.com/dns-query"),
        )
        assertEquals(
            CefriumSecureDnsMode.AUTOMATIC to "",
            CohraDnsConfig.resolveCefriumConfig(SecureDnsPreset.CUSTOM, "http://invalid"),
        )
    }
}
