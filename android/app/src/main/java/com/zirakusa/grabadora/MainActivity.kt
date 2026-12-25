package com.zirakusa.grabadora

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Transcripts
import com.zirakusa.grabadora.mcp.McpMode
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.AskEnd
import com.zirakusa.grabadora.ui.Asked
import com.zirakusa.grabadora.ui.GrabadoraApp
import com.zirakusa.grabadora.ui.Notice
import com.zirakusa.grabadora.ui.Page
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecColors
import com.zirakusa.grabadora.ui.theme.RecTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import com.zirakusa.familia.Languages

/** Creates the state and does what the screens ask: permissions, the recorder service, playing, sharing, renaming, deleting. */
class MainActivity : ComponentActivity() {
    /** Ajustes › Idioma (family module, as in Stone). */
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    private lateinit var state: RecState
    private val library by lazy { Library(this) }
    /** What to do again once Android's own «allow?» for a recording we did not make says yes. */
    private var retry: (() -> Unit)? = null

    private val mic = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) RecorderService.start(this, state.door)
        else state.notice = Notice.MIC_DENIED
    }
    private val readAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { state.olderAllowed = it; reload() }
    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val again = retry.also { retry = null }
        if (result.resultCode == RESULT_OK) again?.invoke()
        reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIcon.load(this)
        enableEdgeToEdge()
        state = RecState(SharedValues(this))
        McpMode.load(this)
        HubIpc.load(this)
        state.asks.onDecided = { AskNotes.cancel(this, it) }
        state.asks.onEnd = { Toast.makeText(this, askText(it), Toast.LENGTH_LONG).show() }
        val actions = AppActions(record = ::record, allowMic = ::askMic,
            pause = { RecorderService.send(this, RecorderService.ACTION_PAUSE) }, resume = { RecorderService.send(this, RecorderService.ACTION_RESUME) },
            mark = { RecorderService.send(this, RecorderService.ACTION_MARK) }, done = { RecorderService.send(this, RecorderService.ACTION_STOP) },
            discard = { RecorderService.send(this, RecorderService.ACTION_DISCARD) },
            opened = ::opened, closed = {}, togglePlay = ::togglePlay,
            marks = { r, list -> state.setMarkers(r, list); com.zirakusa.grabadora.data.MetaStore(SharedValues(this)).save(r.id, r.durationMs, list) }, seek = { PlayerHub.seek(it) },
            speed = { PlayerHub.changeSpeed(it) }, share = ::share, rename = ::rename, delete = ::delete, older = { readAudio.launch(READ_AUDIO) },
            openArka = ::openArka, copy = ::copyText, transcribe = { ArkaTranscribe.request(this, it) }, toNotes = ::toNotes,
            answer = ::answer, shortTake = ::shortTake, reload = ::reload, leave = ::finish)
        setContent {
            RecTheme(state.themeMode, state.accent) {
                val light = RecColors.isLight
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
                }
                LaunchedEffect(Session.saved) { reload() }
                LaunchedEffect(ArkaTranscribe.version) { state.transcriptsVersion = ArkaTranscribe.version }
                LaunchedEffect(Session.failed) { if (Session.failed > 0) state.notice = Notice.RECORD_FAILED }
                LaunchedEffect(Unit) { while (true) { follow(); delay(100) } }
                BackHandler(Session.active) { moveTaskToBack(true) }
                BackHandler(!Session.active && (state.page != Page.LIST || state.selection.on || state.searching), onBack = ::back)
                GrabadoraApp(state, actions)
            }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onResume() {
        super.onResume()
        HubIpc.refresh()
        state.olderAllowed = granted(READ_AUDIO)
        reload()
    }

    /** The launcher shortcut «Empezar a grabar», the widget without the microphone allowed, the playback notification. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    /**
     * This screen is exported: any app can open it, with anything inside. So nothing that arrives here records, stops,
     * deletes, answers or switches anything on; it only chooses what the person sees.
     */
    private fun handle(intent: Intent?) {
        intent?.getStringExtra(ASK)?.let { id -> intent.removeExtra(ASK); review(id); return }
        if (HubAsk.opens(intent)) { intent?.removeExtra(HubAsk.OPEN); state.openHub = true; state.page = Page.SETTINGS; return }
        when (intent?.action) {
            // Any app can send this (the activity is exported, extras can be faked): it never starts the microphone. It
            // opens the panel ready to record; recording starts only when the person taps the big button.
            ACTION_RECORD -> if (!Session.active) state.ready = true
            ACTION_OPEN_PLAYER -> PlayerHub.current?.let { r -> state.open(r); opened(r) }
        }
        intent?.action = null
    }

    private fun review(id: String) { lifecycleScope.launch { state.asks.review(id, withContext(Dispatchers.IO) { library.list() }) } }

    /** The person read what the AI asked and answered in the app. */
    private fun answer(asked: Asked, yes: Boolean) {
        lifecycleScope.launch {
            state.asks.decide(asked, yes, if (yes) withContext(Dispatchers.IO) { library.list() } else emptyList()) {
                if (it.ask.kind == AskKind.RENAME) { library.rename(it.recordings.single(), it.name); true }
                else it.recordings.map { r -> ArkaTranscribe.request(this@MainActivity, r) }.all { ok -> ok }
            }
            if (yes) reload()
        }
    }

    private fun askText(end: AskEnd) = when (end) {
        AskEnd.GONE -> R.string.ask_gone; AskEnd.CHANGED -> R.string.ask_changed; AskEnd.RENAMED -> R.string.ask_renamed
        AskEnd.ASKED -> R.string.ask_asked; AskEnd.FAILED -> R.string.ask_failed
    }

    /** «Conservar» or «Descartar» a few seconds recorded with the widget; its notification goes once none is left. */
    private fun shortTake(r: Recording, keep: Boolean) {
        if (state.shortTake == null) getSystemService(android.app.NotificationManager::class.java)?.cancel(RecorderService.SHORT)
        if (!keep) delete(listOf(r))
    }

    /** The screen follows the one player (it keeps playing in the background; the headset may move to another one). */
    private fun follow() {
        val c = PlayerHub.current ?: run { state.playing = false; return }
        if (state.page == Page.PLAYER && c.id != state.current?.id) { state.open(c); loadWave(c) }
        if (c.id == state.expanded || (state.page == Page.PLAYER && c.id == state.current?.id)) {
            state.playing = PlayerHub.playing; state.position = PlayerHub.position
        }
    }

    private fun back() = when {
        state.selection.on -> state.endSelection()
        state.searching -> state.closeSearch()
        state.page == Page.PLAYER -> state.closePlayer()
        else -> state.page = Page.LIST
    }

    private fun reload() { lifecycleScope.launch { withContext(Dispatchers.IO) { library.load() }.fold(state::show) { state.showFailed() } } }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /** The red button: with the microphone allowed it records at once; otherwise it explains first. */
    private fun record() {
        if (Session.active) return
        state.notice = null
        if (granted(Manifest.permission.RECORD_AUDIO)) RecorderService.start(this, state.door) else state.askMic = true
    }

    /** The microphone, and on Android 13+ the notification that shows the recording (so it can be stopped from there). */
    private fun askMic() = mic.launch(listOfNotNull(Manifest.permission.RECORD_AUDIO,
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null).toTypedArray())

    /** A row's mini-player or the full player: the one player loads it (the list is for the headset's next/previous). */
    private fun opened(r: Recording) {
        state.playFailed = !PlayerHub.open(this, r, state.shown)
        if (state.page == Page.PLAYER) loadWave(r)
    }

    private fun loadWave(r: Recording) {
        lifecycleScope.launch { state.wave = withContext(Dispatchers.IO) { Waves.load(this@MainActivity, r.id, r.uri.toUri()) } }
    }

    /** Play/pause. Never during a call: then the screen says why. */
    private fun togglePlay() {
        if (PlayerHub.playing) { PlayerHub.pause(); state.playing = false; return }
        val wanted = (if (state.page == Page.PLAYER) state.current else state.recordings.firstOrNull { it.id == state.expanded }) ?: return
        if (PlayerHub.current?.id != wanted.id && !PlayerHub.open(this, wanted, state.shown)) { state.playFailed = true; return }
        if (PlayerHub.play(state.speed)) { state.playing = true; state.notice = null } else state.notice = Notice.PLAY_IN_CALL
    }

    private fun share(list: List<Recording>) {
        val uris = list.map { library.shareUri(it) }
        if (uris.isEmpty()) return
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.setType("audio/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        startActivity(Intent.createChooser(send, getString(R.string.share)))
        state.endSelection()
    }

    private fun rename(r: Recording, text: String) {
        val clean = Names.clean(text) ?: return Toast.makeText(this, R.string.rename_invalid, Toast.LENGTH_LONG).show()
        if (clean == r.name) return
        val name = Names.unique(clean, state.recordings.filter { it.id != r.id }.map { it.name })
        val run = { library.rename(r, name); Unit }
        guarded(run)
        reload()
    }

    /** Ours go to the trash at once (after our «¿Eliminar…?»); for older ones Android asks too. */
    private fun delete(list: List<Recording>) {
        if (list.any { it.id == PlayerHub.current?.id }) PlayerHub.stop()
        val refused = list.filter { r -> runCatching { library.delete(r) }.exceptionOrNull() is SecurityException }
        if (refused.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ask(library.trashRequest(refused)) {}
        else refused.forEach { r -> guarded { library.delete(r) } }
        reload()
    }

    /** Runs [action]; when Android must ask the person first (Android 10+), asks and runs it again after a yes. */
    private fun guarded(action: () -> Unit) {
        try { action() } catch (e: SecurityException) {
            val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender else null
            if (sender != null) ask(sender) { runCatching(action) } else Toast.makeText(this, R.string.change_failed, Toast.LENGTH_LONG).show()
        } catch (_: IllegalStateException) { Toast.makeText(this, R.string.change_failed, Toast.LENGTH_LONG).show() }
    }

    private fun ask(sender: IntentSender, then: () -> Unit) { retry = then; consent.launch(IntentSenderRequest.Builder(sender).build()) }

    private fun copyText(text: String) {
        getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(R.string.transcript_title), text))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.transcript_copied, Toast.LENGTH_SHORT).show()
    }

    /** «Enviar a Notas» / «Borrar y enviar a Notas»: the note first; only once Notas has it does the recording go to the trash. */
    private fun toNotes(r: Recording, deleteAfter: Boolean) {
        val text = state.transcript(r.id).text.takeIf { it.isNotBlank() } ?: return
        lifecycleScope.launch {
            val id = withContext(Dispatchers.IO) { NotesInbox.add(this@MainActivity, Transcripts.noteTitle(r), Transcripts.noteBody(r, text, state.zone)) }
            if (id == null) return@launch Toast.makeText(this@MainActivity, R.string.transcript_no_notes, Toast.LENGTH_LONG).show()
            Toast.makeText(this@MainActivity, R.string.transcript_sent, Toast.LENGTH_SHORT).show()
            if (deleteAfter) { PlayerHub.stop(); state.closePlayer(); delete(listOf(r)) }
        }
    }

    private fun openArka() {
        val open = ArkaTranscribe.ARKA.firstNotNullOfOrNull(packageManager::getLaunchIntentForPackage)
        if (open != null) startActivity(open) else Toast.makeText(this, R.string.mcp_no_arka, Toast.LENGTH_LONG).show()
    }

    companion object {
        /** What the AI asked, to read and decide ([com.zirakusa.grabadora.data.Requests]). */
        const val ASK = "ask"
        /** «Empezar a grabar» (launcher shortcut; the widget when the microphone must be asked first): opens the ready panel. */
        const val ACTION_RECORD = "com.zirakusa.grabadora.action.RECORD"
        /** The playback notification: back to the player. */
        const val ACTION_OPEN_PLAYER = "com.zirakusa.grabadora.action.OPEN_PLAYER"

        /** Only to list the recordings made before reinstalling; the app's own need no permission. */
        private val READ_AUDIO = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    }
}
