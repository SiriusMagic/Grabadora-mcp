package com.zirakusa.grabadora.mcp

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.zirakusa.grabadora.BuildConfig
import com.zirakusa.grabadora.Library
import com.zirakusa.grabadora.data.Recording
import androidx.core.net.toUri

/**
 * This app's tools for Arka (Gateway Hub), answered on the phone over Android IPC only (FAMILIA.md §3): no server, port,
 * relay or stored token. [HubLinkProvider] (module `familia` › hub) checks it is Arka, the switch and the signature.
 */
object McpMode {
    /** «Dejar que la IA escuche las grabaciones» (rec_audio); off until the person turns it on. */
    var aiListen by mutableStateOf(false); private set
    private var settings: com.zirakusa.grabadora.data.Settings? = null
    /** Called on the main thread after a tool renamed a recording, so the list reloads. */
    var onChanged: () -> Unit = {}

    private var prefs: android.content.SharedPreferences? = null
    /** The handler's key, made fresh in memory each start: it never leaves the app (Arka is checked by `familia` › hub). */
    private val token = Token(Token.secret())

    fun load(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        val p = app.getSharedPreferences("mcp", Context.MODE_PRIVATE)
        prefs = p
        // The old Modo MCP kept a hub token, the relay key and the device id here: gone with it.
        p.edit { listOf("arka", "relay", "device", "redirect", "tokens", "enabled").forEach(::remove) }
        settings = com.zirakusa.grabadora.data.Settings(com.zirakusa.grabadora.SharedValues(app)).also { aiListen = it.aiListen }
        data = LiveData(app)
    }

    fun allowListening(on: Boolean) { aiListen = on; settings?.aiListen = on }

    private var data: RecorderData? = null

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        val d = data ?: return null
        return kotlinx.coroutines.runBlocking {
            McpHandler({ listOf(token) }, d, BuildConfig.VERSION_NAME).handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }

}

/** The phone's recordings for the tools, read the same way as the list; a rename shows on the screen at once. */
class LiveData(context: Context) : RecorderData {
    private val library = Library(context.applicationContext)
    private val main = Handler(Looper.getMainLooper())
    private val settings = com.zirakusa.grabadora.data.Settings(com.zirakusa.grabadora.SharedValues(context.applicationContext))
    private val resolver = context.applicationContext.contentResolver
    override fun recordings() = library.list()
    private val log = com.zirakusa.grabadora.data.InterruptionLog(com.zirakusa.grabadora.SharedValues(context.applicationContext))
    override fun status(): com.zirakusa.grabadora.data.RecorderStatus {
        val s = com.zirakusa.grabadora.Session
        val state = when (s.status) {
            com.zirakusa.grabadora.RecStatus.IDLE -> "idle"
            com.zirakusa.grabadora.RecStatus.RECORDING -> "recording"
            com.zirakusa.grabadora.RecStatus.PAUSED -> "paused"
        }
        return com.zirakusa.grabadora.data.RecorderStatus(state, s.name, s.run.elapsed(android.os.SystemClock.elapsedRealtime()), s.markers.size,
            s.pausedByFocus, settings.format, settings.quality.kbps, settings.sampleRate, log.all())
    }
    override fun aiListen() = settings.aiListen
    /** Straight from the recording's file on the phone (MediaStore); a part at a time, never kept anywhere. */
    override fun read(recording: Recording, offset: Long, max: Int): ByteArray? = runCatching {
        resolver.openInputStream(recording.uri.toUri())?.use { input ->
            var skipped = 0L
            while (skipped < offset) { val n = input.skip(offset - skipped); if (n <= 0) break; skipped += n }
            if (skipped < offset) return@use ByteArray(0)
            val buffer = ByteArray(max); var got = 0
            while (got < max) { val n = input.read(buffer, got, max - got); if (n < 0) break; got += n }
            buffer.copyOf(got)
        }
    }.getOrNull()
    private val transcripts = com.zirakusa.grabadora.data.TranscriptStore(com.zirakusa.grabadora.SharedValues(context.applicationContext))
    private val app = context.applicationContext
    override fun transcript(recording: Recording) = transcripts.get(recording.id)
    override fun transcribe(recording: Recording): com.zirakusa.grabadora.data.TranscriptStatus {
        val asked = java.util.concurrent.FutureTask { com.zirakusa.grabadora.ArkaTranscribe.request(app, recording, transcripts) }
        if (Looper.myLooper() == Looper.getMainLooper()) asked.run()
        else { main.post(asked); runCatching { asked.get(5, java.util.concurrent.TimeUnit.SECONDS) } }   // bind from the main thread
        return transcripts.get(recording.id).status
    }
    override fun rename(recording: Recording, name: String): Recording? {
        if (!recording.own) return null
        return runCatching { library.rename(recording, name) }.getOrNull()?.also { main.post { McpMode.onChanged() } }
    }
}
