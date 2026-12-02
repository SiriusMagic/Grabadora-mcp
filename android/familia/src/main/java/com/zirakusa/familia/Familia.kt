package com.zirakusa.familia

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit

/**
 * Who is using the shared settings. [name] is the app's short name («Calculadora»), shown in «Sobre <App>» and in the
 * reports; [repo] its GitHub repository («SiriusMagic/calculadora.mcp», where «Calificarnos» goes); [languages] the
 * codes it ships complete translations for (Ajustes › Idioma offers only those); [privacy] the app's own privacy text;
 * [letterSize] false when the app already has its own letter size (Calculadora); [mcp] false for apps without Modo MCP
 * (Tienda), so the legal pages leave it out.
 */
data class FamiliaApp(val name: String, val version: String, val repo: String, val privacy: String,
    val languages: List<String> = Languages.DEFAULT, val letterSize: Boolean = true, val mcp: Boolean = true)

/** Typed key-value storage: a map in tests, SharedPreferences in the app. */
interface FamiliaValues {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

class MemoryValues(private val map: MutableMap<String, String> = mutableMapOf()) : FamiliaValues {
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
}

/** Saved with commit: the screen is rebuilt right after a language change. Kept out of backups by every app's rules. */
class PrefsValues(private val prefs: SharedPreferences) : FamiliaValues {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    override fun get(key: String): String? = runCatching { prefs.getString(key, null) }.getOrNull()
    override fun put(key: String, value: String?) = prefs.edit(commit = true) { if (value == null) remove(key) else putString(key, value) }
    companion object { const val FILE = "familia" }
}

/** The shared settings, read and written with their defaults (as in Stone: immersive off, shake on, letters at 100 %). */
class FamiliaSettings(private val values: FamiliaValues) {
    var immersive: Boolean get() = values.get("immersive") == "true"; set(v) = values.put("immersive", v.toString())
    var shakeToReport: Boolean get() = values.get("shake") != "false"; set(v) = values.put("shake", v.toString())
    var language: String? get() = values.get("language"); set(v) = values.put("language", v)
    var letterSize: Float
        get() = values.get("letters")?.toFloatOrNull()?.coerceIn(LETTERS) ?: 1f
        set(v) = values.put("letters", v.coerceIn(LETTERS).toString())
    /** «Mío»: the free accent colour (ARGB), or null to use the app's own accent. */
    var customAccent: Int?
        get() = values.get("accent")?.toLongOrNull()?.toInt()
        set(v) = values.put("accent", v?.toLong()?.and(0xFFFFFFFFL)?.toString())

    companion object { val LETTERS = .85f..1.3f }
}

/**
 * The live state of the shared settings: every screen reads it here, so a change repaints at once. [FamiliaHost] loads
 * it the first time it is drawn ([loadOnce]); tests hand it a map with [use].
 */
object Familia {
    private var settings = FamiliaSettings(MemoryValues())
    private var loaded = false
    var immersive by mutableStateOf(false); private set
    var shakeToReport by mutableStateOf(true); private set
    var letterSize by mutableFloatStateOf(1f); private set
    var customAccent by mutableStateOf<Color?>(null); private set

    fun load(context: Context) = use(FamiliaSettings(PrefsValues(context.applicationContext)))

    fun loadOnce(context: Context) { if (!loaded) load(context) }

    fun use(next: FamiliaSettings) {
        loaded = true
        settings = next
        immersive = next.immersive
        shakeToReport = next.shakeToReport
        letterSize = next.letterSize
        customAccent = next.customAccent?.let { Color(it) }
    }

    fun changeImmersive(on: Boolean) { immersive = on; settings.immersive = on }
    fun changeShake(on: Boolean) { shakeToReport = on; settings.shakeToReport = on }
    fun changeLetterSize(size: Float, save: Boolean = true) {
        letterSize = size.coerceIn(FamiliaSettings.LETTERS)
        if (save) settings.letterSize = letterSize
    }
    fun changeCustomAccent(color: Color?) { customAccent = color; settings.customAccent = color?.let { ColorMath.argb(it) } }

    /** «Restablecer personalización»: the app's accent and letters at 100 %. */
    fun resetLook() { changeCustomAccent(null); changeLetterSize(1f) }

    /** The app's accent, unless «Mío» is chosen. */
    fun accent(own: Color): Color = customAccent ?: own
    fun onAccent(own: Color, ownInk: Color): Color = customAccent?.let { ColorMath.ink(it) } ?: ownInk
    fun deep(own: Color, ownDeep: Color): Color = customAccent?.let { ColorMath.deep(it) } ?: ownDeep

    /** «Modo MCP» lives in Arka (Gateway Hub): it is turned on, allowed on the phone and given tokens there. */
    fun openArka(context: Context) {
        val open = context.packageManager.getLaunchIntentForPackage(ARKA)
        if (open != null) runCatching { context.startActivity(open) }
        else Toast.makeText(context, R.string.familia_no_arka, Toast.LENGTH_LONG).show()
    }

    const val ARKA = "com.zirakusa.gatewayhub"
}
