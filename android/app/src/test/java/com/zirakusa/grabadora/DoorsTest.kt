package com.zirakusa.grabadora

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskItem
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Requests
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.data.TranscriptStatus
import com.zirakusa.grabadora.data.TranscriptStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Every door other apps can knock on. None of them records, stops, discards, deletes, shares or answers anything without
 * the person's tap in Grabadora, with the microphone already allowed (the worst case).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class DoorsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val values = SharedValues(app)

    @Before fun allowed() { shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS); services() }
    @After fun clean() { if (Session.active) Session.end(true); Session.expect("nadie"); HubIpc.enable(false) }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun services() = generateSequence { shadowOf(app).nextStartedService }.toList()
    private fun recorder() = services().filter { it.component?.className == RecorderService::class.java.name }

    /** What another app can put in an intent: its own extras, copies of ours, wrong types. */
    private fun Intent.hostile() = apply {
        putExtra(RecorderService.EXTRA_DOOR, "widget"); putExtra(RecorderService.EXTRA_REQUEST, "x"); putExtra("start", true); putExtra("autostart", true)
        putExtra("android.intent.extra.REFERRER_NAME", "android-app://com.zirakusa.grabadora")
        data = Uri.parse("content://otra.app/orden")
    }

    @Test fun onlyTheseDoorsAreOpen() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_SERVICES
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        fun mine(name: String) = name.startsWith("com.zirakusa")
        assertEquals(setOf(MainActivity::class.java.name, RecordForAppActivity::class.java.name),
            info.activities!!.filter { it.exported && mine(it.name) }.map { it.targetActivity ?: it.name }.toSet())
        assertTrue(info.services.orEmpty().none { it.exported && mine(it.name) })                    // the recorder and the player
        assertTrue(info.receivers.orEmpty().none { it.exported && mine(it.name) })                   // the widget
        val open = info.providers!!.filter { it.exported }
        assertEquals(3, open.size); open.forEach { assertNotNull(it.name, it.readPermission); assertNotNull(it.name, it.writePermission) }
    }

    /** The main screen, with every order it understands and many it doesn't, closed or already open, idle or recording. */
    @Test fun noIntentToTheMainScreenActs() {
        val orders = listOf(MainActivity.ACTION_RECORD, MainActivity.ACTION_OPEN_PLAYER, RecorderService.ACTION_START, RecorderService.ACTION_STOP, RecorderService.ACTION_DISCARD,
            RecorderService.ACTION_PAUSE, RecorderService.ACTION_TAP, "com.zirakusa.gatewayhub.action.APP", MediaStore.Audio.Media.RECORD_SOUND_ACTION,
            "android.media.action.STILL_IMAGE_CAMERA", "com.zirakusa.family.action.CAPTURE", Intent.ACTION_DELETE, Intent.ACTION_SEND, Intent.ACTION_VIEW)
        val ask = Requests(values).add(Ask("", 0, AskKind.RENAME, listOf(AskItem(1, "a.m4a", 1, 1)), "b"))!!
        for (busy in listOf(false, true)) {
            if (busy) Session.begin("20261121_063640", SystemClock.elapsedRealtime())
            Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java)).use { c ->
                c.setup(); idle()
                orders.forEach { order ->
                    c.newIntent(Intent(app, MainActivity::class.java).setAction(order).hostile()); idle()
                    assertTrue("$order, busy=$busy", recorder().isEmpty()); assertEquals(busy, Session.active); assertFalse(PlayerHub.playing)
                }
                listOf("nadie", "", "\u000B").forEach { c.newIntent(Intent(app, MainActivity::class.java).putExtra(MainActivity.ASK, it)); idle() }
                c.newIntent(Intent(app, MainActivity::class.java).putExtra(HubAsk.OPEN, true).putExtra("enable", true).putExtra("ai_listen", "1")); idle()
            }
            orders.forEach { order -> Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java).setAction(order).hostile()).use { it.setup(); idle() } }
            assertTrue(recorder().isEmpty()); assertEquals(busy, Session.active)
        }
        assertEquals(ask, Requests(values).get(ask.id))                                              // still waiting for the person
        assertFalse(HubIpc.enabled); assertFalse(Settings(values).aiListen)
    }

    /** «Grabar para otra app» only waits, whatever comes in the request; and then the tap records, noting who asked. */
    @Test fun recordSoundWaitsForTheTapAndNotesWhoAsked() {
        val intent = Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION).setClass(app, RecordForAppActivity::class.java).putExtra(MediaStore.Audio.Media.EXTRA_MAX_BYTES, 1L)
        Robolectric.buildActivity(RecordForAppActivity::class.java, Intent(intent).putExtra("start", true).putExtra("request", "x")).use { c ->
            shadowOf(c.get()).setCallingPackage("com.ejemplo.chat")
            c.setup(); idle()
            assertTrue(recorder().isEmpty()); assertFalse(Session.active); assertFalse(c.get().isFinishing)
            compose.onNodeWithText("La pide: com.ejemplo.chat (com.ejemplo.chat)").assertExists()
            compose.onNode(hasContentDescription("Grabar") and hasClickAction()).performClick(); idle()
            val start = recorder().single()
            assertEquals(StartDoor.OTHER_APP.key, start.getStringExtra(RecorderService.EXTRA_DOOR)); assertEquals("com.ejemplo.chat", start.getStringExtra(RecorderService.EXTRA_APP))
        }
    }

    /** One app's recording never reaches another: neither by asking while it is being made nor afterwards. */
    @Test fun aRecordingOnlyGoesBackToTheAppThatAskedForIt() {
        fun other() = Robolectric.buildActivity(RecordForAppActivity::class.java, Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION).setClass(app, RecordForAppActivity::class.java))
        val secret = "content://media/external/audio/media/77"
        Session.expect("app A"); Session.begin("20261121_063640", SystemClock.elapsedRealtime(), forApp = true, request = "app A")
        other().use { c ->                                                                           // B asks meanwhile
            c.setup(); idle()
            compose.onNodeWithText("Ya hay una grabación en curso. Termínala y vuelve a intentarlo.").assertExists()
            Session.finish(Ended.SAVED, secret); compose.waitForIdle(); idle()
            assertNull(shadowOf(c.get()).resultIntent); assertFalse(c.get().isFinishing)
        }
        other().use { c ->                                                                           // C asks later, and the person taps
            c.setup(); idle()
            compose.onNode(hasContentDescription("Grabar") and hasClickAction()).performClick(); compose.waitForIdle(); idle()
            assertNull(shadowOf(c.get()).resultIntent); assertFalse(c.get().isFinishing)
            val mine = recorder().single().getStringExtra(RecorderService.EXTRA_REQUEST)
            Session.begin("20261121_070000", SystemClock.elapsedRealtime(), forApp = true, request = mine)
            Session.finish(Ended.SAVED, "content://media/external/audio/media/78"); compose.waitForIdle(); idle()
            assertEquals(Activity.RESULT_OK, shadowOf(c.get()).resultCode); assertEquals("content://media/external/audio/media/78", shadowOf(c.get()).resultIntent.data.toString())
        }
    }

    /** The widget's own door isn't exported, records with one tap, and never again if Android brings the screen back. */
    @Test fun theWidgetsDoor() {
        assertFalse(app.packageManager.getActivityInfo(ComponentName(app, RecordFromWidgetActivity::class.java), 0).exported)
        Robolectric.buildActivity(RecordFromWidgetActivity::class.java).create(Bundle()); assertTrue(recorder().isEmpty())
        Robolectric.buildActivity(RecordFromWidgetActivity::class.java).create()
        assertEquals(StartDoor.WIDGET.key, recorder().single().getStringExtra(RecorderService.EXTRA_DOOR))
        Session.begin("x", SystemClock.elapsedRealtime()); Robolectric.buildActivity(RecordFromWidgetActivity::class.java).create(); assertTrue(recorder().isEmpty())
    }

    /** The «Empezar a grabar» shortcut is that same order to the main screen: it opens the panel, nothing else. */
    @Test fun theShortcutOnlyOpensThePanel() {
        Robolectric.buildActivity(MainActivity::class.java, Intent(MainActivity.ACTION_RECORD).setClass(app, MainActivity::class.java)).use { c ->
            c.setup(); idle(); compose.waitForIdle()
            compose.onNodeWithText("Toca el botón rojo para empezar. Grabadora nunca graba sola.").assertExists(); assertTrue(recorder().isEmpty())
            compose.onNode(hasContentDescription("Grabar") and hasClickAction()).performClick(); idle()
            assertEquals(StartDoor.READY_PANEL.key, recorder().single().getStringExtra(RecorderService.EXTRA_DOOR))
        }
    }

    /** Apps allowed to read notifications can press what is in them: the recorder's only opens its panel. */
    @Test fun theRecordingNotificationHasNoButtonThatActs() {
        val c = Robolectric.buildService(RecorderService::class.java, Intent(app, RecorderService::class.java).setAction(RecorderService.ACTION_START).putExtra(RecorderService.EXTRA_DOOR, "app"))
        c.create().startCommand(0, 1); idle()
        val n = shadowOf(c.get()).lastForegroundNotification
        assertTrue(n.actions.isNullOrEmpty())
        val tap = shadowOf(n.contentIntent); assertTrue(tap.isActivityIntent && tap.isImmutable); assertEquals(RecordPanelActivity::class.java.name, tap.savedIntent.component!!.className)
    }

    /** Arka's answers: only Arka, only a text someone asked for, once. Another family app, or an impostor, writes nothing. */
    @Test fun onlyArkaAnswersAndOnlyWhatWasAsked() {
        val provider = Robolectric.setupContentProvider(TranscriptsProvider::class.java, app.packageName + ".transcripts")
        val store = TranscriptStore(values)
        fun call(from: String, method: String, id: Long) = shadowOf(provider).run { setCallingPackage(from); provider.call(method, null, Bundle().apply { putString("id", id.toString()); putString("text", "falso") }) }
        val arka = "com.zirakusa.gatewayhub"; val inicio = "com.zirakusa.inicio"
        shadowOf(app.packageManager).setSignatures(arka, inicio)
        store.waiting(1)
        assertNull(call(inicio, "transcript_done", 1)); assertNull(call("com.otra.app", "transcript_done", 1)); assertEquals(TranscriptStatus.WAITING, store.get(1).status)
        assertNull(call(arka, "transcript_done", 2)); assertNull(call(arka, "transcript_progress", 2)); assertEquals(TranscriptStatus.NONE, store.get(2).status)   // nobody asked
        assertNotNull(call(arka, "transcript_done", 1)); assertEquals("falso", store.get(1).text)
        store.done(1, "bueno", null); assertNull(call(arka, "transcript_done", 1)); assertEquals("bueno", store.get(1).text)
        // «Rellenado» never gets a recording back, with the connection off or on: at most it leaves a question.
        HubIpc.load(app); Settings(values).aiListen = true
        for (on in listOf(false, true)) {
            HubIpc.enable(on); assertEquals(0, call(arka, "pending_transcripts", 1)!!.getParcelableArrayList<Bundle>("recordings")!!.size)
            assertNull(call(inicio, "pending_transcripts", 1))
        }
        assertTrue(Requests(values).pending().isEmpty()); Settings(values).aiListen = false
    }

    @Suppress("DEPRECATION")
    private fun org.robolectric.shadows.ShadowPackageManager.setSignatures(vararg names: String) {
        val key = arrayOf(android.content.pm.Signature("aa"))
        getInternalMutablePackageInfo(app.packageName).signatures = key
        names.forEach { n -> installPackage(android.content.pm.PackageInfo().apply { packageName = n; signatures = key
            applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = n } }) }
    }
}
