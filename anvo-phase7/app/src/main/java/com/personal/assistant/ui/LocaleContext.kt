package com.personal.assistant.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleContext {
    /** Returns a context using the chosen interface language ("en" or "ar"); anything else keeps the system's. */
    fun wrap(base: Context, language: String): Context {
        if (language != "en" && language != "ar") return base
        val locale = Locale(language)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /** Like [wrap] but without changing the process default locale: used per message and per card. */
    fun forLanguage(base: Context, language: String?): Context {
        if (language != "en" && language != "ar") return base
        if (base.resources.configuration.locales[0].language == language) return base
        val locale = Locale(language)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
