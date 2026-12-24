package com.syncora.app

import com.syncora.app.data.AppSettings
import com.syncora.app.data.isRtlLanguage
import com.syncora.app.data.resolveEffectiveLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test
    fun defaultsAreSensible() {
        val defaults = AppSettings()
        assertEquals(AppSettings.LANG_SYSTEM, defaults.language)
        assertEquals(AppSettings.THEME_DARK, defaults.themeMode)
        assertEquals(AppSettings.QUALITY_AUTO, defaults.preferredQuality)
        assertTrue(defaults.autoSyncDefault)
        assertTrue(defaults.fullscreenLiveChatDefault)
        assertTrue(defaults.adShieldEnabled)
        assertFalse(defaults.fitModeCover)
        assertEquals(AppSettings.HUD_DELAY_FAST_MS, defaults.hudAutoHideMs)
        assertEquals(AppSettings.KB_EN, defaults.defaultKbLang)
    }

    @Test
    fun resolveEffectiveLanguageRespectsExplicitAndSystem() {
        assertEquals("ar", resolveEffectiveLanguage("ar", "en"))
        assertEquals("fr", resolveEffectiveLanguage("fr", "en"))
        assertEquals("es", resolveEffectiveLanguage("es", "ar"))
        assertEquals("en", resolveEffectiveLanguage("en", "ar"))

        assertEquals("ar", resolveEffectiveLanguage("system", "ar"))
        assertEquals("fr", resolveEffectiveLanguage("system", "fr"))
        assertEquals("es", resolveEffectiveLanguage("system", "es"))
        assertEquals("en", resolveEffectiveLanguage("system", "de"))
    }

    @Test
    fun isRtlLanguageOnlyTrueForArabic() {
        assertTrue(isRtlLanguage("ar"))
        assertTrue(isRtlLanguage("ar-EG"))
        assertFalse(isRtlLanguage("en"))
        assertFalse(isRtlLanguage("fr"))
        assertFalse(isRtlLanguage("es"))
    }
}
