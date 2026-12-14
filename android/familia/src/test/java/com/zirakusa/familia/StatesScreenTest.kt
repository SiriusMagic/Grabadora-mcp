package com.zirakusa.familia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.familia.ui.FamiliaEmptyState
import com.zirakusa.familia.ui.FamiliaErrorState
import com.zirakusa.familia.ui.FamiliaFieldError
import com.zirakusa.familia.ui.FamiliaLoad
import com.zirakusa.familia.ui.FamiliaLoadContent
import com.zirakusa.familia.ui.FamiliaOfflineBanner
import com.zirakusa.familia.ui.FamiliaSkeletonList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Estados y errores» as a person sees them; images in familia/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatesScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app = FamiliaApp("Notas", "0.0.0", "SiriusMagic/Notas.mcp", "")
    private val colors = FamiliaColors(Color.Black, Color(0xFF1C1C1E), Color(0xFF2C2C2E), Color(0xFFF2F2F2), Color(0xFF8E8E92),
        Color(0xFFFF9A1F), Color(0xFF1A0E00))

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        FamiliaHost(app, colors) { Column(Modifier.fillMaxSize().background(colors.background)) { content() } }
    }
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/$name.png") }

    @Test fun emptySaysWhatToDoAndItsButtonWorks() {
        var added = 0
        show { FamiliaEmptyState(Icons.Outlined.Inbox, "Aún no hay notas", "Toca «Nueva nota» para escribir la primera.", actionLabel = "Nueva nota") { added++ } }
        compose.onNodeWithText("Aún no hay notas").assertIsDisplayed()
        shot("familia_estado_vacio")
        compose.onNodeWithText("Nueva nota").performClick()
        assertEquals(1, added)
    }

    @Test fun errorAlwaysHasAWayOut() {
        var back = 0; var retry = 0
        show { FamiliaErrorState(onBack = { back++ }, onRetry = { retry++ }) }
        compose.onNodeWithText("Algo salió mal").assertIsDisplayed()
        shot("familia_estado_error")
        compose.onNodeWithText("Volver").performClick()
        compose.onNodeWithText("Reintentar").performClick()
        assertEquals(1, back); assertEquals(1, retry)
    }

    @Test fun skeletonIsAnnouncedAsLoading() {
        compose.mainClock.autoAdvance = false
        show { FamiliaSkeletonList() }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Cargando").assertExists()
        onView(isRoot()).captureRoboImage("build/screenshots/familia_estado_cargando.png")
    }

    @Test fun fieldErrorShowsUnderTheField() {
        show {
            OutlinedTextField("abc", {}, isError = true, label = { Text("Correo") })
            FamiliaFieldError("Falta la @ del correo")
        }
        compose.onNodeWithText("Falta la @ del correo").assertIsDisplayed()
        shot("familia_estado_campo")
    }

    @Test fun offlineBannerOnlyWhenOffline() {
        show { FamiliaOfflineBanner(offline = true) }
        compose.onNodeWithText("Sin conexión. Lo que necesite internet se hará al volver.").assertIsDisplayed()
        shot("familia_estado_sin_conexion")
    }

    @Test fun onlineHidesTheBanner() {
        show { FamiliaOfflineBanner(offline = false) }
        compose.onNodeWithText("Sin conexión. Lo que necesite internet se hará al volver.").assertDoesNotExist()
    }

    @Test fun loadContentPicksTheRightScreen() {
        show { FamiliaLoadContent(FamiliaLoad.Failed("No se pudo leer la carpeta."), onBack = {}, empty = {}) { _: Unit -> } }
        compose.onNodeWithText("No se pudo leer la carpeta.").assertIsDisplayed()
        compose.onNodeWithText("Volver").assertIsDisplayed()
    }
}
