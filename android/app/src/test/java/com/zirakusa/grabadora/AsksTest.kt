package com.zirakusa.grabadora

import android.Manifest
import android.app.NotificationManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskItem
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Interruption
import com.zirakusa.grabadora.data.MapValues
import com.zirakusa.grabadora.data.MetaStore
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Origin
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Requests
import com.zirakusa.grabadora.data.ShortTakes
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.mcp.ToolFailure
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.AskDesk
import com.zirakusa.grabadora.ui.AskEnd
import com.zirakusa.grabadora.ui.Asked
import com.zirakusa.grabadora.ui.GrabadoraApp
import com.zirakusa.grabadora.ui.Page
import com.zirakusa.grabadora.ui.Dialog
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/** What the AI asks: only the person's tap inside Grabadora does it, exactly as shown. And who started each recording. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AsksTest {
    @get:Rule val compose = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val zone = ZoneId.of("America/Guayaquil")
    private val values = MapValues()
    private val state = RecState(values, zone)
    private val requests = Requests(values)
    private val day = 1_795_000_000_000
    private fun rec(id: Long, name: String, ms: Long = 60_000, origin: Origin? = null) = Recording(id, name, Names.file(name), day, ms, 45_844, origin = origin)
    private val a = rec(1, "Clase"); private val b = rec(2, "Reunión"); private val phone = listOf(a, b)

    private fun ask(kind: AskKind, vararg r: Recording, name: String = "") = Ask("", 0, kind, r.map(AskItem::of), name)
    private val answers = mutableListOf<Pair<Asked, Boolean>>()
    private val kept = mutableListOf<Pair<Long, Boolean>>()
    private fun show() = compose.setContent { RecTheme(state.themeMode, state.accent) { GrabadoraApp(state, AppActions(answer = { q, yes -> answers += q to yes; state.asks.close() }, shortTake = { r, k -> kept += r.id to k })) } }
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).inRoot(isDialog()).captureRoboImage("build/screenshots/grabadora-$name.png") }

    // ── The question on the screen ──

    @Test fun thePersonReadsTheRealNameAndOnlyTheTapAnswers() {
        state.show(phone); show()
        val q = requests.add(ask(AskKind.RENAME, b, name = "Clase"))!!
        state.asks.review(q.id, phone); compose.waitForIdle()
        listOf("Arka quiere cambiar el nombre de una grabación", "Reunión.m4a", "Nuevo nombre: Clase (2).m4a").forEach { compose.onNodeWithText(it).assertExists() }   // what it will really be called
        shot("pedir-nombre"); assertTrue(answers.isEmpty()); assertNotNull(requests.get(q.id))
        compose.onNodeWithText("Confirmar").performClick(); compose.waitForIdle()
        assertTrue(answers.single().second); assertEquals("Clase (2)", answers.single().first.name)
        val t = requests.add(ask(AskKind.TRANSCRIBE, a, b))!!
        state.asks.review(t.id, phone); compose.waitForIdle()
        listOf("Arka quiere transcribir 2 grabaciones", "Clase.m4a", "Reunión.m4a").forEach { compose.onNodeWithText(it).assertExists() }
        shot("pedir-transcribir"); compose.onNodeWithText("No").performClick(); assertFalse(answers.last().second)
    }

    @Test fun invisibleCharactersAreShown() {
        val odd = rec(3, "a\u202Egpj"); state.show(listOf(odd)); show()
        state.asks.review(requests.add(ask(AskKind.TRANSCRIBE, odd))!!.id, listOf(odd)); compose.waitForIdle()
        compose.onNodeWithText("a\uFFFDgpj.m4a").assertExists()
    }

    /** Anything that changed after it was read, or an answer to something else, does nothing. */
    @Test fun itDoesExactlyWhatWasShownOnceOrNothing() {
        var time = 1_000_000_000L; val kv = MapValues()
        val desk = AskDesk(kv) { time }; val asks = Requests(kv) { time }
        val ends = mutableListOf<AskEnd>(); var done = 0; desk.onEnd = { ends += it }
        fun open(q: Ask): Asked { desk.review(q.id, phone); return desk.shown!! }
        fun new(vararg r: Recording = arrayOf(b), name: String = "Clase") = asks.add(ask(AskKind.RENAME, *r, name = name))!!.also { time += Requests.WINDOW }
        val act: (Asked) -> Boolean = { done++; true }

        val good = open(new()); desk.decide(good, true, phone, act); assertEquals(1, done); assertEquals(AskEnd.RENAMED, ends.last())
        desk.decide(good, true, phone, act); assertEquals(1, done)                                                  // once
        desk.review(good.ask.id, phone); assertNull(desk.shown); assertEquals(AskEnd.GONE, ends.last())

        desk.decide(open(new()), true, listOf(a, b.copy(size = 9)), act); assertEquals(AskEnd.CHANGED, ends.last())  // another file with that id
        desk.decide(open(new()), true, listOf(b), act); assertEquals(AskEnd.CHANGED, ends.last())                    // the name would be another now
        desk.decide(open(new()), true, listOf(a), act); assertEquals(AskEnd.CHANGED, ends.last())                    // deleted meanwhile
        desk.decide(open(new()), false, phone, act)
        val late = open(new()); time += Requests.LIFE; desk.decide(late, true, phone, act); assertEquals(AskEnd.GONE, ends.last())
        val swapped = open(new()); kv.put("asks", kv.get("asks")!!.replace("\"Clase\"", "\"Otra\"")); desk.decide(swapped, true, phone, act); assertEquals(AskEnd.GONE, ends.last())
        assertEquals(1, done)

        val first = open(new(name = "Uno")); desk.review(new(name = "Dos").id, phone); desk.review("nadie", phone); assertTrue(desk.shown === first)
        desk.close(); assertNotNull(asks.get(first.ask.id))                                                          // «atrás» keeps it
        desk.decide(first, true, phone, act); assertEquals(1, done)                                                  // not on the screen any more
    }

    @Test fun fewAtATimeAndAnEnd() {
        var time = 1_000_000_000L; val kv = MapValues()
        fun requests() = Requests(kv) { time }
        val made = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        (1..8).map { n -> Thread { repeat(15) { i -> requests().add(ask(AskKind.RENAME, a, name = "n$n-$i"))?.let { made += it.id } } } }.onEach { it.start() }.forEach { it.join() }
        assertEquals(Requests.PENDING, made.size)
        made.forEach { assertNotNull(requests().take(it)); assertNull(requests().take(it)) }
        repeat(Requests.RECENT - Requests.PENDING) { requests().take(requests().add(ask(AskKind.RENAME, a, name = "x$it"))!!.id) }
        assertNull(requests().add(ask(AskKind.TRANSCRIBE, a)))                                                       // answering doesn't let it insist
        time += Requests.WINDOW; val q = requests().add(ask(AskKind.TRANSCRIBE, a))!!
        assertEquals(q, requests().add(ask(AskKind.TRANSCRIBE, a)))                                                  // the same one isn't kept twice
        time += Requests.LIFE; assertNull(requests().get(q.id)); assertNull(requests().take(q.id))
        kv.put("asks", "roto"); assertTrue(requests().pending().isEmpty())
    }

    // ── The notification ──

    @Test fun theNotificationOnlyOpensGrabadora() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val secret = rec(9, "secreto")
        assertTrue(AskNotes.propose(app, ask(AskKind.RENAME, secret, name = "otro secreto"))); assertTrue(AskNotes.propose(app, ask(AskKind.TRANSCRIBE, secret)))
        val all = shadowOf(manager).allNotifications; assertEquals(2, all.size)
        all.forEach { n ->
            assertTrue(n.actions.isNullOrEmpty()); assertNull(n.fullScreenIntent)
            val tap = shadowOf(n.contentIntent); assertTrue(tap.isActivity && tap.isImmutable)
            assertEquals(MainActivity::class.java.name, tap.savedIntent.component!!.className); assertEquals(setOf(MainActivity.ASK), tap.savedIntent.extras!!.keySet())
            val words = n.extras.keySet().joinToString { @Suppress("DEPRECATION") n.extras.get(it).toString() }
            assertFalse(words, words.contains("secreto"))
        }
        assertTrue(AskNotes.propose(app, ask(AskKind.TRANSCRIBE, a)))
        assertEquals("TOO_MANY", assertThrows(ToolFailure::class.java) { AskNotes.propose(app, ask(AskKind.TRANSCRIBE, b)) }.code)
    }

    @Test fun withoutNotificationsItCannotAsk() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(AskNotes.propose(app, ask(AskKind.TRANSCRIBE, a)))
        assertTrue(Requests(SharedValues(app)).pending().isEmpty()); assertEquals(0, shadowOf(manager).size())      // nothing left to run later
    }

    // ── Who started it, and the widget's accidents ──

    @Test fun originsAreKeptMovedAndForgotten() {
        val meta = MetaStore(values)
        val o = Origin(StartDoor.OTHER_APP, day, StopDoor.INTERRUPTION, day + 5, Interruption.CALL, "com.ejemplo.chat", "Chat \"raro\"")
        meta.save(1, 10, emptyList()); meta.origin(1, o); assertEquals(o, meta.origin(1))
        meta.move(1, 2); assertNull(meta.origin(1)); assertEquals(o, meta.origin(2))
        meta.forget(2); assertNull(meta.origin(2)); assertNull(Origin.read("{}")); assertNull(Origin.read("roto")); assertNull(meta.origin(7))
        assertEquals(Origin.LABEL_MAX, Origin.label("a\u202E\n" + "x".repeat(200)).length); assertFalse(Names.hides(Origin.label("a\u202E\nb")))
    }

    @Test fun theDetailsSayWhoStartedIt() {
        val list = listOf(rec(1, "Uno", origin = Origin(StartDoor.WIDGET, day, StopDoor.WIDGET, day + 2_000)), rec(2, "Dos"),
            rec(3, "Tres", origin = Origin(StartDoor.OTHER_APP, day, StopDoor.INTERRUPTION, day, Interruption.CALL, "com.ejemplo.chat", "Chat")))
        state.show(list); show()
        fun details(id: Long, vararg words: String) {
            state.selection = com.zirakusa.grabadora.data.Selection(true, setOf(id)); state.dialog = Dialog.DETAILS; compose.waitForIdle()
            words.forEach { compose.onNodeWithText(it, substring = true).performScrollTo().assertExists() }
        }
        details(1, "Quién la inició", "Quién la detuvo"); shot("quien-la-inicio")
        details(2, "No se sabe"); details(3, "La pidió Chat (com.ejemplo.chat)")
    }

    @Test fun aVeryShortWidgetRecordingIsAsked() {
        for (stop in StopDoor.entries) assertEquals(stop.name, stop != StopDoor.APP && stop != StopDoor.LOCK_SCREEN, ShortTakes.asks(StartDoor.WIDGET, stop, 2_000))
        assertFalse(ShortTakes.asks(StartDoor.WIDGET, StopDoor.WIDGET, 5_000)); assertFalse(ShortTakes.asks(StartDoor.APP, StopDoor.APP, 2_000))
        val shorts = ShortTakes(values); shorts.add(2); shorts.add(1); shorts.add(77)
        state.show(phone); assertEquals(2L, state.shortTake!!.id); shorts.done(77)                                  // 77 isn't there any more: nothing to ask
        show(); compose.onNodeWithText("Reunión.m4a").assertExists(); shot("widget-corta")
        compose.onNodeWithText("Descartar").performClick(); compose.waitForIdle(); assertEquals(listOf(2L to false), kept)
        compose.onNodeWithText("Clase.m4a").assertExists(); compose.onNodeWithText("Conservar").performClick(); compose.waitForIdle()
        assertEquals(1L to true, kept.last()); assertTrue(shorts.all().isEmpty()); assertNull(state.shortTake)
    }

    // ── The connection with Arka ──

    @Test fun arkasConnectOpensThePageAndSwitchesNothing() {
        HubIpc.load(app); HubIpc.enable(false); state.show(phone); state.openHub = true; state.page = Page.SETTINGS; show(); compose.waitForIdle()
        compose.onNodeWithText("Solo tú puedes encenderlo", substring = true).assertExists(); assertFalse(state.openHub); assertFalse(HubIpc.enabled)
    }

    /** Coming from 1.0.0 with the switch on: off, and said once. */
    @Test fun theUpdateTurnsItOffAndSaysItOnce() {
        app.getSharedPreferences("hub_ipc", 0).edit().clear().putBoolean("enabled", true).commit()
        HubIpc.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(HubIpc, null)
        HubIpc.load(app); assertFalse(HubIpc.enabled); assertNotNull(HubIpc.notice)
        state.show(phone); show(); compose.waitForIdle()
        compose.onNodeWithText("Entendido").performClick(); compose.waitForIdle(); assertNull(HubIpc.notice)
    }
}
