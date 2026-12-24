package com.syncora.app.data

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class AppSettings(
    val language: String = LANG_SYSTEM,
    val themeMode: String = THEME_DARK,
    val preferredQuality: String = QUALITY_AUTO,
    val fitModeCover: Boolean = false,
    val autoSyncDefault: Boolean = true,
    val fullscreenLiveChatDefault: Boolean = true,
    val tvMuteChatOverlay: Boolean = true,
    val hudAutoHideMs: Long = HUD_DELAY_FAST_MS,
    val defaultKbLang: String = KB_EN,
    val adShieldEnabled: Boolean = true,
    val turnUrls: String = "",
    val turnUsername: String = "",
    val turnCredential: String = ""
) {
    companion object {
        const val LANG_SYSTEM = "system"
        const val LANG_EN = "en"
        const val LANG_AR = "ar"
        const val LANG_FR = "fr"
        const val LANG_ES = "es"

        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val THEME_SYSTEM = "system"

        const val QUALITY_AUTO = "default"
        const val QUALITY_1080 = "hd1080"
        const val QUALITY_720 = "hd720"
        const val QUALITY_480 = "large"
        const val QUALITY_360 = "medium"

        const val HUD_DELAY_FAST_MS = 2500L
        const val HUD_DELAY_MED_MS = 4000L
        const val HUD_DELAY_SLOW_MS = 6000L

        const val KB_EN = "en"
        const val KB_AR = "ar"

        val supportedLanguages = listOf(LANG_SYSTEM, LANG_EN, LANG_AR, LANG_FR, LANG_ES)
        val supportedThemes = listOf(THEME_DARK, THEME_LIGHT, THEME_SYSTEM)
        val supportedQualities = listOf(QUALITY_AUTO, QUALITY_1080, QUALITY_720, QUALITY_480, QUALITY_360)
        val supportedHudDelays = listOf(HUD_DELAY_FAST_MS, HUD_DELAY_MED_MS, HUD_DELAY_SLOW_MS)
        val supportedKbLangs = listOf(KB_EN, KB_AR)
    }
}

fun resolveEffectiveLanguage(
    preference: String,
    systemLanguage: String = Locale.getDefault().language
): String {
    val cleanPref = preference.lowercase(Locale.ROOT)
    if (cleanPref in setOf(AppSettings.LANG_EN, AppSettings.LANG_AR, AppSettings.LANG_FR, AppSettings.LANG_ES)) {
        return cleanPref
    }
    return when (systemLanguage.lowercase(Locale.ROOT)) {
        "ar" -> AppSettings.LANG_AR
        "fr" -> AppSettings.LANG_FR
        "es" -> AppSettings.LANG_ES
        else -> AppSettings.LANG_EN
    }
}

fun isRtlLanguage(languageCode: String): Boolean =
    languageCode.lowercase(Locale.ROOT).startsWith("ar")

fun buildLocalizedConfiguration(baseConfig: Configuration, languageCode: String): Configuration {
    val locale = Locale.forLanguageTag(languageCode)
    return Configuration(baseConfig).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
}

private class LocalizedContextWrapper(
    base: Context,
    private val localizedConfigContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedConfigContext.resources
    override fun getAssets(): AssetManager = localizedConfigContext.assets
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        return LocalizedContextWrapper(
            baseContext,
            localizedConfigContext.createConfigurationContext(overrideConfiguration)
        )
    }
}

fun createLocalizedContext(baseContext: Context, languageCode: String): Context {
    val config = buildLocalizedConfiguration(baseContext.resources.configuration, languageCode)
    val configContext = baseContext.createConfigurationContext(config)
    return LocalizedContextWrapper(baseContext, configContext)
}

class AppSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val rawLang = prefs.getString(KEY_LANGUAGE, AppSettings.LANG_SYSTEM) ?: AppSettings.LANG_SYSTEM
        val lang = if (rawLang in AppSettings.supportedLanguages) rawLang else AppSettings.LANG_SYSTEM

        val rawTheme = prefs.getString(KEY_THEME, AppSettings.THEME_DARK) ?: AppSettings.THEME_DARK
        val theme = if (rawTheme in AppSettings.supportedThemes) rawTheme else AppSettings.THEME_DARK

        val rawQuality = prefs.getString(KEY_QUALITY, AppSettings.QUALITY_AUTO) ?: AppSettings.QUALITY_AUTO
        val quality = if (rawQuality in AppSettings.supportedQualities) rawQuality else AppSettings.QUALITY_AUTO

        val rawDelay = prefs.getLong(KEY_HUD_DELAY, AppSettings.HUD_DELAY_FAST_MS)
        val delay = if (rawDelay in AppSettings.supportedHudDelays) rawDelay else AppSettings.HUD_DELAY_FAST_MS

        val rawKb = prefs.getString(KEY_KB_LANG, AppSettings.KB_EN) ?: AppSettings.KB_EN
        val kb = if (rawKb in AppSettings.supportedKbLangs) rawKb else AppSettings.KB_EN

        return AppSettings(
            language = lang,
            themeMode = theme,
            preferredQuality = quality,
            fitModeCover = prefs.getBoolean(KEY_FIT_COVER, false),
            autoSyncDefault = prefs.getBoolean(KEY_AUTO_SYNC, true),
            fullscreenLiveChatDefault = prefs.getBoolean(KEY_FS_LIVE_CHAT, true),
            tvMuteChatOverlay = prefs.getBoolean(KEY_TV_MUTE_CHAT, true),
            hudAutoHideMs = delay,
            defaultKbLang = kb,
            adShieldEnabled = prefs.getBoolean(KEY_AD_SHIELD, true),
            turnUrls = prefs.getString(KEY_TURN_URLS, "").orEmpty(),
            turnUsername = prefs.getString(KEY_TURN_USERNAME, "").orEmpty(),
            turnCredential = prefs.getString(KEY_TURN_CREDENTIAL, "").orEmpty()
        )
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString(KEY_LANGUAGE, next.language)
            .putString(KEY_THEME, next.themeMode)
            .putString(KEY_QUALITY, next.preferredQuality)
            .putBoolean(KEY_FIT_COVER, next.fitModeCover)
            .putBoolean(KEY_AUTO_SYNC, next.autoSyncDefault)
            .putBoolean(KEY_FS_LIVE_CHAT, next.fullscreenLiveChatDefault)
            .putBoolean(KEY_TV_MUTE_CHAT, next.tvMuteChatOverlay)
            .putLong(KEY_HUD_DELAY, next.hudAutoHideMs)
            .putString(KEY_KB_LANG, next.defaultKbLang)
            .putBoolean(KEY_AD_SHIELD, next.adShieldEnabled)
            .putString(KEY_TURN_URLS, next.turnUrls)
            .putString(KEY_TURN_USERNAME, next.turnUsername)
            .putString(KEY_TURN_CREDENTIAL, next.turnCredential)
            .apply()
    }

    fun setLanguage(lang: String) {
        if (lang in AppSettings.supportedLanguages) {
            update { it.copy(language = lang) }
        }
    }

    fun setThemeMode(mode: String) {
        if (mode in AppSettings.supportedThemes) {
            update { it.copy(themeMode = mode) }
        }
    }

    fun setPreferredQuality(quality: String) {
        if (quality in AppSettings.supportedQualities) {
            update { it.copy(preferredQuality = quality) }
        }
    }

    fun setFitModeCover(cover: Boolean) = update { it.copy(fitModeCover = cover) }
    fun setAutoSyncDefault(enabled: Boolean) = update { it.copy(autoSyncDefault = enabled) }
    fun setFullscreenLiveChatDefault(enabled: Boolean) = update { it.copy(fullscreenLiveChatDefault = enabled) }
    fun setTvMuteChatOverlay(enabled: Boolean) = update { it.copy(tvMuteChatOverlay = enabled) }

    fun setHudAutoHideMs(delayMs: Long) {
        if (delayMs in AppSettings.supportedHudDelays) {
            update { it.copy(hudAutoHideMs = delayMs) }
        }
    }

    fun setDefaultKbLang(kbLang: String) {
        if (kbLang in AppSettings.supportedKbLangs) {
            update { it.copy(defaultKbLang = kbLang) }
        }
    }

    fun setAdShieldEnabled(enabled: Boolean) = update { it.copy(adShieldEnabled = enabled) }

    fun setTurnConfig(urls: String, username: String, credential: String) = update {
        it.copy(
            turnUrls = urls.trim().take(500),
            turnUsername = username.trim().take(160),
            turnCredential = credential.trim().take(240)
        )
    }

    companion object {
        private const val PREFS_NAME = "phasesync_settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_QUALITY = "preferred_quality"
        private const val KEY_FIT_COVER = "fit_mode_cover"
        private const val KEY_AUTO_SYNC = "auto_sync_default"
        private const val KEY_FS_LIVE_CHAT = "fullscreen_live_chat_default"
        private const val KEY_TV_MUTE_CHAT = "tv_mute_chat_overlay"
        private const val KEY_HUD_DELAY = "hud_auto_hide_ms"
        private const val KEY_KB_LANG = "default_kb_lang"
        private const val KEY_AD_SHIELD = "ad_shield_enabled"
        private const val KEY_TURN_URLS = "turn_urls"
        private const val KEY_TURN_USERNAME = "turn_username"
        private const val KEY_TURN_CREDENTIAL = "turn_credential"
    }
}
