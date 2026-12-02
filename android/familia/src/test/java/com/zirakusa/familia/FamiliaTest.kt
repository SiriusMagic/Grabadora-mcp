package com.zirakusa.familia

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules of the shared settings: defaults, languages, colours, shake and report text. */
class FamiliaTest {
    @Test fun defaultsAreStones() {
        val s = FamiliaSettings(MemoryValues())
        assertFalse(s.immersive)
        assertTrue(s.shakeToReport)
        assertEquals(1f, s.letterSize)
        assertNull(s.customAccent)
        assertNull(s.language)
    }

    @Test fun settingsAreSavedAndKeptInRange() {
        val values = MemoryValues()
        FamiliaSettings(values).apply { immersive = true; shakeToReport = false; letterSize = 9f; customAccent = 0xFF3FA7FF.toInt(); language = "en" }
        val again = FamiliaSettings(values)
        assertTrue(again.immersive)
        assertFalse(again.shakeToReport)
        assertEquals(1.3f, again.letterSize)
        assertEquals(0xFF3FA7FF.toInt(), again.customAccent)
        assertEquals("en", again.language)
        again.customAccent = null
        assertNull(FamiliaSettings(values).customAccent)
    }

    @Test fun badSavedValuesFallBack() {
        val values = MemoryValues(mutableMapOf("letters" to "abc", "accent" to "x"))
        assertEquals(1f, FamiliaSettings(values).letterSize)
        assertNull(FamiliaSettings(values).customAccent)
    }

    @Test fun stateFollowsTheSettings() {
        val values = MemoryValues()
        Familia.use(FamiliaSettings(values))
        Familia.changeImmersive(true)
        Familia.changeCustomAccent(Color(0xFF112233))
        Familia.changeLetterSize(1.2f)
        Familia.use(FamiliaSettings(values))
        assertTrue(Familia.immersive)
        assertEquals(Color(0xFF112233), Familia.customAccent)
        assertEquals(Color(0xFF112233), Familia.accent(Color.Red))
        assertEquals(1.2f, Familia.letterSize, .001f)
        Familia.resetLook()
        assertNull(Familia.customAccent)
        assertEquals(Color.Red, Familia.accent(Color.Red))
        assertEquals(1f, Familia.letterSize)
        Familia.use(FamiliaSettings(MemoryValues()))
    }

    @Test fun languagesOfferOnlyWhatTheAppShips() {
        assertEquals(listOf("es", "en"), Languages.offered(listOf("en")).map { it.first })
        assertEquals(6, Languages.offered(Languages.all.map { it.first }).size)
        assertEquals("en", Languages.pick("en", "fr", listOf("es", "en")))
        assertEquals("es", Languages.pick("fr", "fr", listOf("es", "en")))
        assertEquals("en", Languages.pick(null, "en", listOf("es", "en")))
        assertEquals("fr", Languages.pick(null, "fr", Languages.all.map { it.first }))
        assertEquals("Español", Languages.label("es"))
        assertEquals("", Languages.label("xx"))
    }

    @Test fun colourMath() {
        assertEquals(Color(0xFF3FA7FF), ColorMath.parseHex("#3fa7ff"))
        assertEquals(Color(0xFF3FA7FF), ColorMath.parseHex("3FA7FF"))
        assertNull(ColorMath.parseHex("#3FA7F"))
        assertNull(ColorMath.parseHex("#GGGGGG"))
        assertEquals("#3FA7FF", ColorMath.hex(Color(0xFF3FA7FF)))
        assertEquals(0xFF3FA7FF.toInt(), ColorMath.argb(Color(0xFF3FA7FF)))
        assertEquals(Color.White, ColorMath.ink(Color(0xFF1A237E)))
        assertEquals(Color(0xFF111111), ColorMath.ink(Color(0xFFF5C518)))
        val (h, s, v) = ColorMath.hsv(Color(0xFFFF0000))
        assertEquals(0f, h, .5f); assertEquals(1f, s, .01f); assertEquals(1f, v, .01f)
        val back = ColorMath.fromHsv(210f, .75f, 1f)
        val (h2, s2, v2) = ColorMath.hsv(back)
        assertEquals(210f, h2, 1f); assertEquals(.75f, s2, .01f); assertEquals(1f, v2, .01f)
        assertTrue(ColorMath.hsv(ColorMath.deep(Color(0xFF4FC3F7))).third <= .75f)
    }

    @Test fun paletteSpotFindsItsOwnColour() {
        listOf(.1f to .2f, .5f to .5f, .8f to .8f).forEach { (x, y) ->
            val (sx, sy) = ColorMath.paletteSpot(ColorMath.paletteAt(x, y))
            assertEquals(x, sx, .02f); assertEquals(y, sy, .02f)
        }
    }

    @Test fun shakeNeedsARealShakeAndWaitsBetweenTwo() {
        val shake = ShakeMath()
        assertFalse(shake.sample(0f, 0f, 9.8f, 0))
        // Resting or a small bump: nothing.
        assertFalse((1..20).any { shake.sample(0f, .3f, 9.8f, it * 20L) })
        // A strong jolt: one report.
        assertTrue(shake.sample(40f, 0f, 9.8f, 500))
        // Another right after: ignored (cooldown).
        assertFalse(shake.sample(-40f, 0f, 9.8f, 700))
        // Later on: counts again.
        (1..10).forEach { shake.sample(0f, 0f, 9.8f, 800L + it * 20) }
        assertTrue(shake.sample(40f, 0f, 9.8f, 2_500))
    }

    @Test fun reportTextHasOnlyWhatThePersonAllowed() {
        val plain = FeedbackText.body("Tipo: Enviar opinión", null, "  Me gusta  ", null)
        assertEquals("Tipo: Enviar opinión\n\nMe gusta", plain)
        val bug = FeedbackText.body("Tipo: Reportar error", "Categoría: Se cierra", "Falla", listOf("Información", "Versión 1.0"))
        assertEquals("Tipo: Reportar error\nCategoría: Se cierra\n\nFalla\n\nInformación\nVersión 1.0", bug)
        assertEquals(FeedbackText.MAX_DETAILS, FeedbackText.body("", null, "x".repeat(5000), null).length - 2)
    }

    @Test fun searchIgnoresCaseAndAccents() {
        assertTrue(SettingsSearch.matches("IDIOMA", "Idioma", ""))
        assertTrue(SettingsSearch.matches("inmersíva", "Pantalla inmersiva", ""))
        assertTrue(SettingsSearch.matches("barras sistema", "Pantalla inmersiva", "barras sistema"))
        assertFalse(SettingsSearch.matches("tema", "Idioma", "lenguaje"))
        assertTrue(SettingsSearch.matches("", "x"))
    }
}
