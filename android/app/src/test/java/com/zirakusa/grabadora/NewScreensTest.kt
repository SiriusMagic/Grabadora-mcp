package com.zirakusa.grabadora

import android.app.Activity
import android.content.Intent
import android.provider.MediaStore
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.longClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.zirakusa.grabadora.data.Format
import com.zirakusa.grabadora.data.Interruption
import com.zirakusa.grabadora.data.MapValues
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.SearchHistory
import com.zirakusa.grabadora.data.Source
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.GrabadoraApp
import com.zirakusa.grabadora.ui.Page
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.screens.ForAppPanel
import com.zirakusa.grabadora.ui.screens.LockedPanel
import com.zirakusa.grabadora.ui.theme.Accent
import com.zirakusa.grabadora.ui.theme.RecTheme
import com.zirakusa.grabadora.ui.theme.ThemeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

/** The screens of 1.0.0: mini-player, swipe, discard, search history, tabs, capsule, AMR, lock screen, another app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewScreensTest {
    @get:Rule val compose = createComposeRule()
    private val zone = ZoneId.of("America/Guayaquil")
    private val values = MapValues()
    private val deleted = mutableListOf<Long>()
    private val renamed = mutableListOf<String>()
    private val shared = mutableListOf<Long>()
    private val opened = mutableListOf<Long>()
    private var toggles = 0
    private var discarded = 0
    private var recorded = 0
    private lateinit var state: RecState
    private val actions = AppActions(record = { recorded++ }, delete = { l -> deleted += l.map { it.id } }, rename = { _, n -> renamed += n },
        share = { l -> shared += l.map { it.id } }, opened = { opened += it.id }, togglePlay = { toggles++ }, discard = { discarded++ },
        marks = { r, m -> marked += r.id to m; state.setMarkers(r, m) })
    private val marked = mutableListOf<Pair<Long, List<Long>>>()

    private fun at(d: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 11, d, h, m, 40, 0, zone).toInstant().toEpochMilli()
    private fun rec(id: Long, name: String, date: Long, ms: Long, source: Source = Source.OWN, ext: String = ".m4a") =
        Recording(id, name, Names.file(name, ext), date, ms, 1_000_000, markers = emptyList(), uri = "content://media/external/audio/media/$id", source = source)
    private val list = listOf(
        rec(1, "20261121_063640", at(21, 6, 36), 3_000),
        rec(2, "Reunión de equipo", at(20, 9, 30), 1_502_000),
        rec(3, "Clase de química", at(18, 15, 2), 3_723_000, ext = ".amr"),
        rec(4, "Idea para la canción", at(15, 22, 10), 48_000),
    )

    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/grabadora-$name.png") }
    @OptIn(ExperimentalRoborazziApi::class)
    private fun screen(name: String) { compose.waitForIdle(); captureScreenRoboImage("build/screenshots/grabadora-$name.png") }
    private fun show(s: RecState = RecState(values, zone).also { state = it }) =
        compose.setContent { RecTheme(s.themeMode, s.accent) { GrabadoraApp(s, actions) } }

    @After fun clean() {
        if (Session.active) Session.end(true)
        Session.interruption = null; Session.refused = null
    }

    /** One tap: the row's mini-player; a second tap: the full player. */
    @Test fun miniPlayerThenPlayer() {
        show(); state.show(list)
        compose.onNodeWithText("Clase de química").performClick()
        assertEquals(3L, state.expanded); assertEquals(listOf(3L), opened); assertEquals(Page.LIST, state.page)
        compose.onNodeWithContentDescription("Reproducir").performClick(); assertEquals(1, toggles)
        compose.onNodeWithContentDescription("Abrir reproductor").assertExists()
        state.position = 65_000
        compose.onNodeWithText("01:05 / 1:02:03").assertExists()
        shot("mini-player")
        compose.onNodeWithContentDescription("Compartir").performClick(); assertEquals(listOf(3L), shared)
        compose.onNodeWithText("Reunión de equipo").performClick()                          // another row: only one open
        assertEquals(2L, state.expanded)
        compose.onNodeWithText("Reunión de equipo", useUnmergedTree = true).performClick()   // its name: the open row is taller now
        assertEquals(Page.PLAYER, state.page); assertEquals(2L, state.current?.id)
    }

    /** Swipe left: Renombrar and Eliminar; Eliminar always asks first. */
    @Test fun swipeToRenameOrDelete() {
        show(); state.show(list)
        compose.onNodeWithText("Idea para la canción").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(4L, state.swiped)
        shot("swipe")
        compose.onNodeWithText("Eliminar").performClick()
        compose.onNodeWithText("¿Eliminar este archivo?").assertExists()
        screen("swipe-delete")
        assertTrue(deleted.isEmpty())
        compose.onAllNodesWithText("Eliminar").onLast().performClick()
        assertEquals(listOf(4L), deleted)
        assertNull(state.target)
    }

    /** ✕ while recording asks «¿Descartar esta grabación?»; only «Descartar» throws it away. */
    @Test fun discardAsksFirst() {
        show(); state.show(list)
        Session.begin("20261121_063640", 0)
        for (t in 0..3_000L step 50) Session.sample(0.4f, t)
        compose.onNodeWithContentDescription("Descartar").performClick()
        compose.onNodeWithText("¿Descartar esta grabación?").assertExists()
        screen("discard")
        compose.onNodeWithText("Cancelar").performClick(); assertEquals(0, discarded)
        compose.onNodeWithContentDescription("Descartar").performClick()
        compose.onNodeWithText("Descartar").performClick()
        assertEquals(1, discarded)
    }

    @Test fun searchHistoryChips() {
        SearchHistory(values).add("reunión"); SearchHistory(values).add("clase")
        show(); state.show(list)
        compose.onNodeWithContentDescription("Buscar").performClick()
        compose.onNodeWithText("Búsquedas recientes").assertExists()
        shot("search-history")
        compose.onNodeWithText("reunión").performClick()
        assertEquals("reunión", state.query)
        compose.onNodeWithText("Reunión de equipo").assertExists()
        state.query = ""
        compose.onNodeWithText("Borrar historial").performClick()
        assertTrue(state.history.isEmpty())
        compose.onNodeWithText("Búsquedas recientes").assertDoesNotExist()
        state.query = "idea"; state.closeSearch()
        assertEquals(listOf("idea"), state.history)
    }

    /** One source: no tab bar. With the phone's «Recordings» folder too: two tabs, changed by tapping. */
    @Test fun tabsOnlyWithTwoSources() {
        show(); state.show(list)
        compose.onNodeWithText("Otras grabadoras").assertDoesNotExist()
        compose.onNodeWithContentDescription("Grabar").assertExists()                       // the one floating capsule
        state.show(list + rec(9, "Llamada 0991", at(19, 11, 0), 120_000, Source.OTHER))
        compose.onNodeWithText("Otras grabadoras").assertExists()
        compose.onNodeWithText("Llamada 0991").assertDoesNotExist()
        shot("tabs")
        compose.onNodeWithText("Otras grabadoras").performClick()
        compose.onNodeWithText("Llamada 0991").assertExists()
        compose.onNodeWithText("Reunión de equipo").assertDoesNotExist()
        state.tab = Source.OWN; state.query = "llamada"                                    // searching looks in every tab
        compose.onNodeWithText("Llamada 0991").assertExists()
        state.query = ""
        compose.onNodeWithText("Reunión de equipo").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Grabar").assertDoesNotExist()                 // hidden while selecting
        compose.onNodeWithContentDescription("Grabar", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun capsuleRecordsAndNoticesSayWhy() {
        show(); state.show(list)
        compose.onNodeWithContentDescription("Grabar").performClick(); assertEquals(1, recorded)
        Session.interruption = Interruption.CALL
        compose.onNodeWithText("Llamada: la grabación se guardó y se detuvo.").assertExists()
        shot("interrupted")
        compose.onNodeWithContentDescription("Cerrar").performClick()
        assertNull(Session.interruption)
        Session.interruption = Interruption.TOO_SHORT
        compose.onNodeWithText("Duró menos de un segundo: no se guardó.").assertExists()
        Session.interruption = null; Session.refused = com.zirakusa.grabadora.data.Blocked.IN_CALL
        compose.onNodeWithText("No se puede grabar durante una llamada.").assertExists()
    }

    @Test fun amrInSettings() {
        show(); state.page = Page.SETTINGS
        compose.onNodeWithText("Calidad (AAC, .m4a)").assertExists()
        compose.onNodeWithText("AMR (voz)").performClick()
        assertEquals(Format.AMR, state.format)
        compose.onNodeWithText("Calidad (AAC, .m4a)").assertDoesNotExist()
        compose.onNodeWithText("AMR ocupa unas 6 veces menos", substring = true).performScrollTo().assertExists()
        shot("settings-amr")
        assertEquals(Format.AMR, RecState(values, zone).format)                             // kept
    }

    /** Over the lock screen: only the recording, its buttons and «Abrir Grabadora». */
    @Test fun lockedPanel() {
        val sent = mutableListOf<String>()
        var unlock = 0
        Session.begin("20261121_063640", 0)
        for (t in 0..5_000L step 50) Session.sample(0.5f, t)
        compose.setContent { RecTheme(ThemeMode.DARK, Accent.ROJO) { LockedPanel({ sent += it }, { unlock++ }, {}) } }
        compose.onNodeWithText("Con el teléfono bloqueado solo se ve esta grabación.").assertExists()
        shot("locked")
        compose.onNodeWithContentDescription("Guardar").performClick()
        compose.onNodeWithContentDescription("Marcar").performClick()
        compose.onNodeWithText("Abrir Grabadora").performClick()
        assertEquals(listOf(RecorderService.ACTION_STOP, RecorderService.ACTION_MARK), sent); assertEquals(1, unlock)
        Session.finish(Ended.SAVED, null)
        compose.onNodeWithText("Grabación guardada").assertExists()
    }

    @Test fun recordForAnotherAppPanel() {
        var asked = 0; var cancelled = 0
        var busy by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { RecTheme(ThemeMode.LIGHT, Accent.ROJO) { ForAppPanel(busy, 1_048_576L, false, { asked++ }, {}, { cancelled++ }) } }
        compose.onNodeWithText("Grabar para otra app").assertExists()
        compose.onNodeWithText("Tamaño máximo: 1,00 MB").assertExists()
        shot("for-app")
        compose.onNodeWithContentDescription("Grabar").performClick(); assertEquals(1, asked)
        busy = true
        compose.onNodeWithText("Ya hay una grabación en curso. Termínala y vuelve a intentarlo.").assertExists()
        compose.onNodeWithContentDescription("Grabar").assertDoesNotExist()
        compose.onNodeWithText("Cancelar").performClick(); assertEquals(1, cancelled)
        Session.begin("20261121_063640", 0, forApp = true)
        compose.onAllNodesWithText("Grabar para otra app").assertCountEquals(1)              // now the panel's title
        compose.onNodeWithContentDescription("Pausar").assertExists()
    }

    /** A request for something that is not audio is answered «cancelled» at once. */
    @Test fun recordSoundRequestRefusesOtherTypes() {
        val intent = Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION).setType("image/png")
        val activity = Robolectric.buildActivity(RecordForAppActivity::class.java, intent).create().get()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        assertTrue(activity.isFinishing)
        RecordWidget.refresh(activity)                                                      // no widget placed: nothing happens
    }

    /** R2: in the player, «Añadir marca» puts a flag where it is playing; ✕ deletes one. */
    @Test fun playerAddsAndDeletesMarks() {
        show(); state.show(list)
        state.open(list[1]); state.position = 30_000
        compose.onNodeWithText("Añadir marca").performClick()
        assertEquals(2L to listOf(30_000L), marked.last())
        compose.onNodeWithText("Marca 1 · 00:30").assertExists()
        shot("player-marks")
        state.position = 30_400
        compose.onNodeWithText("Añadir marca").performClick()                              // never two within a second
        assertEquals(listOf(30_000L), marked.last().second)
        compose.onNodeWithContentDescription("Borrar marca 1").performClick()
        assertEquals(emptyList<Long>(), marked.last().second)
        compose.onNodeWithText("Marca 1 · 00:30").assertDoesNotExist()
    }

    /** «Empezar a grabar» from outside opens the panel ready: only the person's tap on the big button records. */
    @Test fun readyPanelWaitsForTheTap() {
        show(); state.show(list)
        state.ready = true
        compose.onNodeWithText("Toca el botón rojo para empezar. Grabadora nunca graba sola.").assertExists()
        shot("ready")
        assertEquals(0, recorded)
        compose.onAllNodesWithContentDescription("Grabar").assertCountEquals(1)                  // only the panel: the capsule hides
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(0, recorded); assertEquals(false, state.ready)
        state.ready = true
        compose.onAllNodesWithContentDescription("Grabar").onLast().performClick()
        assertEquals(1, recorded); assertEquals(false, state.ready)
    }

    /** Any app may send «record» to the exported main screen: it must never start the microphone by itself. */
    @Test fun externalRecordIntentDoesNotStartTheRecorder() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.POST_NOTIFICATIONS)
        val intent = Intent(MainActivity.ACTION_RECORD).setClassName(app, MainActivity::class.java.name)
        Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertNull(shadowOf(app).nextStartedService)
        assertEquals(false, Session.active)
    }
}
