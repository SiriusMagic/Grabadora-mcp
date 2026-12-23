package com.zirakusa.familia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import com.zirakusa.familia.hub.HubIpc
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.familia.ui.AccentChoices
import com.zirakusa.familia.ui.FamiliaMcp
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.LookPage
import com.zirakusa.familia.ui.ThemeChoices
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shared pages as an app shows them (black with orange, like Reloj); images in familia/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotsTest {
    @get:Rule val compose = createComposeRule()
    private val app = FamiliaApp("Reloj", "0.6.0", "SiriusMagic/reloj-mcp", "Las alarmas se quedan en el teléfono.")
    private val colors = FamiliaColors(Color.Black, Color(0xFF1C1C1E), Color(0xFF2C2C2E), Color(0xFFF2F2F2), Color(0xFF8E8E92),
        Color(0xFFFF9A1F), Color(0xFF1A0E00))

    @Before fun fresh() = Familia.use(FamiliaSettings(MemoryValues()))

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        FamiliaHost(app, colors.copy(accent = Familia.accent(colors.accent), onAccent = Familia.onAccent(colors.accent, colors.onAccent))) { content() }
    }

    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/$name.png") }

    @Test fun settingsRows() {
        show {
            Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) {
                FamiliaSettingsRows({}, FamiliaMcp(false, "Apagado") {})
            }
        }
        shot("familia_ajustes")
    }

    @Test fun pages() {
        var page: FamiliaPage? = FamiliaPage.LOOK
        val names = listOf("Naranja", "Lima", "Azul")
        show {
            page?.let { p ->
                FamiliaPageScreen(p, { page = it }) {
                    LookPage({ ThemeChoices(listOf("Sistema", "Claro", "Oscuro", "Negro"), 3) {} },
                        { AccentChoices(listOf(Color(0xFFFF9A1F), Color(0xFFC6F135), Color(0xFF4FC3F7)), names, 0) {} }) {}
                }
            }
        }
        shot("familia_temas")
        compose.onNodeWithText("Restablecer personalización").assertExists()
    }

    @Test fun mine() {
        Familia.changeCustomAccent(Color(0xFF3FA7FF))
        show {
            FamiliaPageScreen(FamiliaPage.LOOK, {}) {
                LookPage({ ThemeChoices(listOf("Sistema", "Claro", "Oscuro", "Negro"), 3) {} },
                    { AccentChoices(listOf(Color(0xFFFF9A1F), Color(0xFF4FC3F7)), listOf("Naranja", "Azul"), 0) {} }) {}
            }
        }
        shot("familia_temas_mio")
    }

    private fun page(page: FamiliaPage, name: String) { show { FamiliaPageScreen(page, {}) {} }; shot("familia_$name") }

    @Test fun immersive() = page(FamiliaPage.IMMERSIVE, "inmersiva")
    @Test fun language() = page(FamiliaPage.LANGUAGE, "idioma")
    @Test fun feedback() = page(FamiliaPage.FEEDBACK, "opiniones")
    @Test fun about() = page(FamiliaPage.ABOUT, "sobre")
    @Test fun privacy() = page(FamiliaPage.PRIVACY, "privacidad")
    @Test fun licenses() = page(FamiliaPage.LICENSES, "licencias")

    /** The person switches it on here, chooses for how long and turns it off at once; when it ends by itself the app says why, once. */
    @Test fun hub() {
        HubIpc.load(org.robolectric.RuntimeEnvironment.getApplication()); HubIpc.enable(false)
        show { FamiliaPageScreen(FamiliaPage.HUB, {}) {} }
        compose.onNodeWithText("Solo tú puedes encenderlo", substring = true).assertExists()
        shot("familia_hub_apagado")
        compose.onNodeWithText("30 días").performClick(); compose.waitForIdle()
        assert(!HubIpc.enabled)
        compose.onNode(hasClickAction() and hasText("Conexión IPC con Gateway Hub")).performClick(); compose.waitForIdle()
        assert(HubIpc.enabled && HubIpc.grant!!.days == 30)
        compose.onNodeWithText("Se apaga el", substring = true).assertExists()
        shot("familia_hub_encendido")
        compose.onNodeWithText("1 día").performClick(); compose.waitForIdle()
        assert(HubIpc.grant!!.days == 1)
        compose.onNodeWithText("Apagar ahora").performClick(); compose.waitForIdle()
        assert(!HubIpc.enabled); compose.onNodeWithText("Apagar ahora").assertDoesNotExist()
    }

    @Test fun hubSaysOnceWhyItWentOff() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        HubIpc.load(context); HubIpc.enable(true)
        android.provider.Settings.Global.putInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0)
        assert(!HubIpc.clockSet())
        show { Column {} }
        compose.onNodeWithText("cambió la hora del teléfono", substring = true).assertExists()
        compose.onNodeWithText("Entendido").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Entendido").assertDoesNotExist()
        assert(HubIpc.notice == null)
    }

    @Test fun immersiveSwitchTurnsItOn() {
        show { FamiliaPageScreen(FamiliaPage.IMMERSIVE, {}) {} }
        compose.onNodeWithText("Oculta las barras del sistema").performClick()
        compose.waitForIdle()
        assert(Familia.immersive)
    }
}
