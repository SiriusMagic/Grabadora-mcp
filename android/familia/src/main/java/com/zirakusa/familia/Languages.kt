package com.zirakusa.familia

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Ajustes › Idioma, as in Stone: the names in their own language; each app offers only the languages it ships complete
 * translations for. Until the person picks one, the phone's language when the app has it, else Spanish.
 */
object Languages {
    /** What most apps of the family ship: Spanish and English. */
    val DEFAULT = listOf("es", "en")

    val all = listOf("es" to "Español", "en" to "English", "pt" to "Português", "fr" to "Français", "it" to "Italiano", "de" to "Deutsch")

    fun label(code: String) = all.firstOrNull { it.first == code }?.second.orEmpty()

    /** The languages of [offered] that the family knows, in the family's order; Spanish always first. */
    fun offered(offered: List<String>) = all.filter { it.first in offered || it.first == "es" }

    /** [saved] when the app offers it, else [phone] when it does, else Spanish. */
    fun pick(saved: String?, phone: String?, offered: List<String>): String {
        val codes = offered(offered).map { it.first }
        return saved?.takeIf { it in codes } ?: phone?.takeIf { it in codes } ?: "es"
    }

    fun current(context: Context, offered: List<String>): String = pick(FamiliaSettings(PrefsValues(context)).language,
        runCatching { android.content.res.Resources.getSystem().configuration.locales[0].language }.getOrNull(), offered)

    /** Saved at once; the Activity is then recreated in the new language. */
    fun choose(context: Context, code: String) { FamiliaSettings(PrefsValues(context)).language = code }

    /**
     * [base] speaking the chosen language: call it from the Activity's attachBaseContext. The apps ship as APKs with every
     * language inside (no bundle language splits), so nothing has to be downloaded.
     */
    @SuppressLint("AppBundleLocaleChanges")
    fun wrap(base: Context, offered: List<String> = DEFAULT): Context {
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(current(base, offered)))
        return base.createConfigurationContext(configuration)
    }
}
