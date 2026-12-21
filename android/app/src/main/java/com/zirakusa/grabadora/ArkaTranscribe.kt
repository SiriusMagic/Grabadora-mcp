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
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.TranscriptReason
import com.zirakusa.grabadora.data.TranscriptStatus
import com.zirakusa.grabadora.data.TranscriptStore
import com.zirakusa.grabadora.data.Transcripts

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
        store.waiting(r.id); changed()
        val reply = Messenger(Handler(Looper.getMainLooper()) { m ->
            when (m.arg1) {
                ACCEPTED -> Unit
                NO_MODEL -> { store.failed(r.id, TranscriptStatus.NO_MODEL); release(app, r.id) }
                else -> { store.failed(r.id, TranscriptStatus.FAILED, TranscriptReason.REFUSED); release(app, r.id) }
            }
            changed(); true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val message = Message.obtain(null, TRANSCRIBE).apply {
                    data = Bundle().apply { putString("id", r.id.toString()); putString("uri", uri.toString()); putString("name", r.name) }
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
        if (!ok) { store.failed(r.id, TranscriptStatus.NO_ARKA); changed(); return false }
        synchronized(bound) { bound.put(r.id, connection) }?.let { runCatching { app.unbindService(it) } }
        main.postDelayed({ if (store.gaveUp(r.id, TranscriptReason.NO_ANSWER)) changed(); release(app, r.id) }, WAIT_MS)
        return true
    }

    /** Lets go of Arka once the text came (or after half an hour). */
    fun release(context: Context, id: Long) {
        val connection = synchronized(bound) { bound.remove(id) } ?: return
        runCatching { context.applicationContext.unbindService(connection) }
    }
}

/**
 * `content://<Grabadora>.transcripts`: where Arka answers. Only an app with the ACT permission and exactly Grabadora's
 * signature gets in. `transcript_progress` (id, progress), `transcript_done` (id, text, srt or error) and
 * `pending_transcripts` («Rellenado» in Arka: recordings with no text yet, each lent to Arka for reading).
 */
class TranscriptsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        val caller = callingPackage ?: return null
        if (context.packageManager.checkSignatures(context.packageName, caller) != PackageManager.SIGNATURE_MATCH) return null
        val store = TranscriptStore(SharedValues(context))
        val id = extras?.getString("id")?.toLongOrNull()
        when (method) {
            "transcript_progress" -> { id ?: return null; store.progress(id, extras.getFloat("progress")) }
            "transcript_done" -> {
                id ?: return null
                val status = Transcripts.status(extras.getString("error"))
                if (status == TranscriptStatus.DONE) store.done(id, extras.getString("text").orEmpty(), extras.getString("srt"))
                else store.failed(id, status, Transcripts.reason(extras.getString("error")))
                ArkaTranscribe.release(context, id)
            }
            "pending_transcripts" -> {
                // «Rellenado» lends audio to Arka without a tap on the phone: only with «Dejar que la IA escuche» on.
                if (!com.zirakusa.grabadora.data.Settings(SharedValues(context)).aiListen) return Bundle().apply { putParcelableArrayList("recordings", ArrayList<Bundle>()) }
                val library = Library(context)
                val list = Transcripts.pending(library.list(), store, extras?.getInt("max", 20)?.coerceIn(1, 50) ?: 20)
                val out = list.map { r ->
                    val uri = library.shareUri(r)
                    runCatching { context.grantUriPermission(caller, uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    store.waiting(r.id)
                    Bundle().apply { putString("id", r.id.toString()); putString("uri", uri.toString()); putString("name", r.name) }
                }
                ArkaTranscribe.changed()
                return Bundle().apply { putParcelableArrayList("recordings", ArrayList(out)) }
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
