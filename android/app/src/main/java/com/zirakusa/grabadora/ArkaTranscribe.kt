package com.zirakusa.grabadora

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskItem
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.TranscriptReason
import com.zirakusa.grabadora.data.TranscriptStatus
import com.zirakusa.grabadora.data.TranscriptStore
import com.zirakusa.grabadora.data.Transcripts
import com.zirakusa.grabadora.data.Veil

/**
 * «Transcribir con Arka»: Grabadora knows where to send its audio. Arka (or Arka Prueba) writes it down with Whisper on
 * the phone; nothing goes to the internet. Grabadora lends Arka only that one file (a read grant), binds to its
 * transcription service while waiting (so Arka may work in the foreground) and gets the text back in [TranscriptsProvider].
 */
object ArkaTranscribe {
    val ARKA = listOf("com.zirakusa.gatewayhub", "com.zirakusa.gatewayhub.prueba")
    private const val SERVICE = "com.zirakusa.gatewayhub.assistant.asr.TranscribeService"
    private const val TRANSCRIBE = 1
    private const val ACCEPTED = 0
    private const val NO_MODEL = 1
    private const val WAIT_MS = 30 * 60_000L

    /** Bumped on every change, so the screens read the store again. */
    var version by mutableIntStateOf(0); private set
    private val main = Handler(Looper.getMainLooper())
    private val bound = mutableMapOf<Long, ServiceConnection>()

    fun changed() = main.post { version++ }

    /** The installed Arka signed with Grabadora's key, if any. */
    fun arka(context: Context): String? = ARKA.firstOrNull { p ->
        runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess &&
            context.packageManager.checkSignatures(context.packageName, p) == PackageManager.SIGNATURE_MATCH
    }

    /** Asks Arka for [r]'s text; the answer comes later. False (and the reason in the store) when it cannot be asked. */
    fun request(context: Context, r: Recording, store: TranscriptStore = TranscriptStore(SharedValues(context))): Boolean {
        val app = context.applicationContext
        val arka = arka(app) ?: run { store.failed(r.id, TranscriptStatus.NO_ARKA); changed(); return false }
        val uri = Library(app).shareUri(r)
        runCatching { app.grantUriPermission(arka, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        fun back() = runCatching { app.revokeUriPermission(arka, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        store.waiting(r.id); changed()
        val reply = Messenger(Handler(Looper.getMainLooper()) { m ->
            when (m.arg1) {
                // Accepted, but Arka 2 may say in the same answer why it can't now: it kept nothing.
                ACCEPTED -> Transcripts.notNow(runCatching { m.data.getString("reason") }.getOrNull())?.let { store.notNow(r.id, it); release(app, r.id); back() }
                NO_MODEL -> { store.failed(r.id, TranscriptStatus.NO_MODEL); release(app, r.id); back() }
                else -> { store.failed(r.id, TranscriptStatus.FAILED, TranscriptReason.REFUSED); release(app, r.id); back() }
            }
            changed(); true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val message = Message.obtain(null, TRANSCRIBE).apply {
                    data = Bundle().apply { putString("id", r.id.toString()); putString("uri", uri.toString()); putString("name", Veil.name(r.name)) }
                    replyTo = reply
                }
                runCatching { Messenger(service).send(message) }.onFailure { store.failed(r.id, TranscriptStatus.FAILED); changed(); release(app, r.id) }
            }
            // Arka's process died (it crashed or Android closed it): say so instead of waiting for nothing.
            override fun onServiceDisconnected(name: ComponentName?) {
                if (store.gaveUp(r.id, TranscriptReason.ARKA_STOPPED)) changed()
                release(app, r.id)
            }
        }
        val ok = runCatching { app.bindService(Intent().setComponent(ComponentName(arka, SERVICE)), connection, Context.BIND_AUTO_CREATE) }
            .getOrDefault(false)
        if (!ok) { back(); store.failed(r.id, TranscriptStatus.NO_ARKA); changed(); return false }
        synchronized(bound) { bound.put(r.id, connection) }?.let { runCatching { app.unbindService(it) } }
        main.postDelayed({ if (store.gaveUp(r.id, TranscriptReason.NO_ANSWER)) changed(); release(app, r.id) }, WAIT_MS)
        return true
    }

    /** The text came (or Arka gave up): it can't read that file any more. */
    fun takeBack(context: Context, id: Long, arka: String) {
        val library = Library(context.applicationContext)
        val uri = library.list().firstOrNull { it.id == id }?.let(library::shareUri) ?: return
        runCatching { context.applicationContext.revokeUriPermission(arka, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Lets go of Arka once the text came (or after half an hour). */
    fun release(context: Context, id: Long) {
        val connection = synchronized(bound) { bound.remove(id) } ?: return
        runCatching { context.applicationContext.unbindService(connection) }
    }
}

/**
 * `content://<Grabadora>.transcripts`: where Arka answers. Only Arka itself gets in (its package, with Grabadora's signature,
 * and the ACT permission). `transcript_progress` (id, progress) and `transcript_done` (id, text, srt or error), only for a
 * text that was asked for and hasn't come; and `pending_transcripts` («Rellenado» in Arka): it lends nothing, it leaves the
 * question on the phone and the person decides in Grabadora.
 */
class TranscriptsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        val caller = callingPackage ?: return null
        if (!HubIpc.isArka(context, caller)) return null
        val store = TranscriptStore(SharedValues(context))
        val id = extras?.getString("id")?.toLongOrNull()
        when (method) {
            "transcript_progress" -> { if (id == null || !store.expects(id)) return null; store.progress(id, extras.getFloat("progress")) }
            "transcript_done" -> {
                if (id == null || !store.expects(id)) return null
                val status = Transcripts.status(extras.getString("error"))
                if (status == TranscriptStatus.DONE) store.done(id, extras.getString("text").orEmpty(), extras.getString("srt"))
                else store.failedWith(id, extras.getString("error"))
                ArkaTranscribe.release(context, id); ArkaTranscribe.takeBack(context, id, caller)
            }
            "pending_transcripts" -> {
                val nothing = Bundle().apply { putParcelableArrayList("recordings", ArrayList<Bundle>()) }
                // Like rec_transcribe: with the connection and «Dejar que la IA escuche» on, it only asks.
                HubIpc.load(context)
                if (!HubIpc.refresh() || !com.zirakusa.grabadora.data.Settings(SharedValues(context)).aiListen) return nothing
                val list = Transcripts.pending(Library(context).list(), store, extras?.getInt("max", 20)?.coerceIn(1, 20) ?: 20)
                if (list.isNotEmpty()) runCatching { AskNotes.propose(context, Ask("", 0, AskKind.TRANSCRIBE, list.map(AskItem::of))) }
                return nothing
            }
            else -> return null
        }
        ArkaTranscribe.changed()
        return Bundle()
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/** «Enviar a Notas»: the text as a new note, through Notas' inbox (same signature). The id of the note, or null. */
object NotesInbox {
    private val NOTAS = listOf("com.zirakusa.notas")

    fun add(context: Context, title: String, body: String): Long? = NOTAS.firstNotNullOfOrNull { p ->
        if (context.packageManager.checkSignatures(context.packageName, p) != PackageManager.SIGNATURE_MATCH) return@firstNotNullOfOrNull null
        runCatching {
            context.contentResolver.call("content://$p.inbox".toUri(), "add_note", null,
                Bundle().apply { putString("title", title); putString("body", body) })?.getLong("id", -1)?.takeIf { it >= 0 }
        }.getOrNull()
    }
}
