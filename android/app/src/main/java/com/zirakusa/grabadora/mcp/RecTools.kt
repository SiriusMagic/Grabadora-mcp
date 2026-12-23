package com.zirakusa.grabadora.mcp

import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskItem
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Audio
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Origin
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.Veil
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.InterruptionLog
import com.zirakusa.grabadora.data.RecorderStatus
import com.zirakusa.grabadora.data.Search
import com.zirakusa.grabadora.data.TranscriptInfo
import com.zirakusa.grabadora.data.TranscriptStatus
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What the tools read and change; the app gives the phone's recordings, tests a fake. The audio only through [read], and
 * only while the person has turned on «Dejar que la IA escuche las grabaciones» ([aiListen]).
 */
interface RecorderData {
    fun recordings(): List<Recording>
    /** Keeps [ask] and tells the person, who decides in Grabadora; false when the phone can't tell them. The tools change nothing. */
    fun ask(ask: Ask): Boolean = false
    fun zone(): ZoneId = ZoneId.systemDefault()
    /** Ajustes › «Dejar que la IA escuche las grabaciones». */
    fun aiListen(): Boolean = false
    /** Up to [max] bytes of [recording]'s file from [offset]; null if it can't be read (deleted meanwhile, not ours…). */
    fun read(recording: Recording, offset: Long, max: Int): ByteArray? = null
    /** The text Arka wrote for [recording] (or how far it got). */
    fun transcript(recording: Recording): TranscriptInfo = TranscriptInfo(TranscriptStatus.NONE)
    /** The recorder now (recording or not, its clock), the format of Ajustes and the last interruptions. */
    fun status(): RecorderStatus = RecorderStatus()
}

/** An expected failure the AI can read (structuredContent.error.code), never a crash. */
class ToolFailure(val code: String, message: String) : Exception(message)

/**
 * Grabadora's MCP tools: list the recordings, read one with its flags, who started it and its transcript; with write access
 * also read its audio (only with the person's switch) and propose a new name or a transcription, which the person confirms
 * inside Grabadora. Names and texts leave without codes ([Veil]).
 * There is no tool to record, to stop, to share or to delete, and there never will be: recording and deleting are only done
 * by the person on the phone. Arguments are checked one by one; nothing is ever run as code.
 */
object RecTools {
    class Tool(val name: String, val description: String, val write: Boolean, val schema: JSONObject)

    const val LIMIT = 100
    const val LIMIT_MAX = 500
    /** rec_audio's part size: small enough for one relay message and the hub's bridge, even as base64. */
    const val PART_BYTES = Audio.PART

    private const val ONLY_ASKS = "Nothing changes until the person reads it in Grabadora and confirms there: say it is waiting, never that it is done."

    private fun schema(required: List<String>, vararg props: Pair<String, JSONObject>) = JSONObject()
        .put("type", "object").put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required)).put("additionalProperties", false)
    private fun prop(type: String, description: String) = JSONObject().put("type", type).put("description", description)
    private val id = "id" to prop("integer", "The recording's id (from rec_list).")

    val tools = listOf(
        Tool("rec_list", "The phone's recordings, newest first: id, name, date and time (phone's local time), length (seconds and " +
            "h:mm:ss), size (bytes and «3,20 MB») and how many flags it has. The audio itself only through rec_audio.", false,
            schema(emptyList(), "query" to prop("string", "Only names with all these words (accents and case do not matter)."),
                "limit" to prop("integer", "At most this many (1–$LIMIT_MAX, default $LIMIT)."))),
        Tool("rec_get", "One recording's details: file name, size, date, length, its flags (seconds from the start) and origin: " +
            "who started and stopped it (started_by app, ready_panel, widget or other_app with that app's package; stopped_by app, lock_screen, widget, " +
            "other_app, interruption or system) with the times; null if it is not known (before 1.0.1). Always a tap of the person, never the AI.",
            false, schema(listOf("id"), id)),
        Tool("rec_rename", "Asks the person to rename a recording (the file keeps its .m4a or .amr ending; if another one has that name, «(2)» is added). " + ONLY_ASKS,
            true, schema(listOf("id", "name"), id, "name" to prop("string", "The new name, up to ${Names.MAX} characters."))),
        Tool("rec_audio", "The audio of one recording, so it can be transcribed: its date and time, length and size, and the file " +
            "(.m4a AAC or .amr, mime_type says which) as base64 in parts (join parts 1…parts in order). Only if the person allowed it in Grabadora › Ajustes; " +
            "otherwise NOT_ALLOWED.", true, schema(listOf("id"), id, "part" to prop("integer", "Which part, from 1 (default 1)."))),
        Tool("rec_transcript", "The text of one recording, written by Arka on the phone (Whisper): status (NONE, WAITING, " +
            "WORKING with progress 0–1, DONE, FAILED, NO_MODEL, NO_ARKA) and, when DONE, the text (only with «Dejar que la IA " +
            "escuche las grabaciones» on; otherwise text_hidden).", false, schema(listOf("id"), id)),
        Tool("rec_status", "Whether Grabadora is recording right now (state idle, recording or paused; name, seconds and flags so " +
            "far), the format of Ajustes (m4a or amr, quality) and the last interruptions with their date (a call, another app " +
            "taking the microphone, another sound, shutdown, low space, a size limit, under a second): why a recording stopped. " +
            "Read only: the AI can never start, stop or discard a recording.", false,
            schema(emptyList(), "interruptions" to prop("integer", "How many of the last interruptions (0–${InterruptionLog.MAX}, default 5)."))),
        Tool("rec_transcribe", "Asks the person to let Arka write one recording down on the phone (no internet). It takes a while: read the " +
            "result later with rec_transcript. " + ONLY_ASKS + " Only if the person allowed it in Grabadora › Ajustes («Dejar que la IA escuche las " +
            "grabaciones»); otherwise NOT_ALLOWED.", true, schema(listOf("id"), id)),
    )

    fun available(access: Access) = tools.filter { !it.write || access == Access.WRITE }

    fun call(name: String, args: JSONObject, access: Access, data: RecorderData): JSONObject {
        val tool = tools.firstOrNull { it.name == name } ?: throw ToolFailure("UNKNOWN_TOOL", "No tool called «$name».")
        if (tool.write && access != Access.WRITE) throw ToolFailure("READ_ONLY", "This caller can only read.")
        val props = tool.schema.getJSONObject("properties")
        args.keys().forEach { if (!props.has(it)) throw ToolFailure("BAD_ARGUMENT", "Unknown argument «$it».") }
        val required = tool.schema.getJSONArray("required")
        (0 until required.length()).map { required.getString(it) }.forEach { if (!args.has(it)) throw ToolFailure("BAD_ARGUMENT", "Missing «$it».") }
        val zone = data.zone()
        return when (name) {
            "rec_list" -> list(args, data, zone)
            "rec_get" -> JSONObject().put("recording", details(find(args, data), zone))
            "rec_audio" -> audio(args, data, zone)
            "rec_status" -> status(args, data, zone)
            "rec_transcript" -> find(args, data).let { r -> transcript(r, data.transcript(r), zone, data) }
            "rec_transcribe" -> find(args, data).let { r ->
                // Arka gets to read the audio to write it down: only like rec_audio, with the person's switch on.
                if (!data.aiListen()) throw notAllowed()
                val current = data.transcript(r)
                if (current.status == TranscriptStatus.DONE || current.busy) transcript(r, current, zone, data)
                else ask(data, AskKind.TRANSCRIBE, r)
            }
            else -> rename(args, data, zone)
        }
    }

    private fun list(args: JSONObject, data: RecorderData, zone: ZoneId): JSONObject {
        val query = if (!args.has("query")) "" else (args.opt("query") as? String)?.takeIf { it.length <= 100 }
            ?: throw ToolFailure("BAD_ARGUMENT", "query must be text of up to 100 characters.")
        val limit = if (!args.has("limit")) LIMIT else integer(args.opt("limit"))?.takeIf { it in 1..LIMIT_MAX }
            ?: throw ToolFailure("BAD_ARGUMENT", "limit must be an integer from 1 to $LIMIT_MAX.")
        val found = Search.filter(Search.sorted(data.recordings()), query) { Veil.name(it.name) }
        return JSONObject().put("count", found.size).put("recordings", JSONArray(found.take(limit.toInt()).map { summary(it, zone) }))
    }

    private fun rename(args: JSONObject, data: RecorderData, zone: ZoneId): JSONObject {
        val recording = find(args, data)
        val clean = (args.opt("name") as? String)?.takeIf { it.length <= 200 }?.let(Names::clean)
            ?: throw ToolFailure("BAD_ARGUMENT", "name must be text with letters or numbers (no / \\ : * ? \" < > |).")
        if (Names.hides(clean)) throw ToolFailure("BAD_ARGUMENT", "name has invisible characters.")
        if (clean == recording.name) return JSONObject().put("recording", details(recording, zone))
        if (!recording.own) throw ToolFailure("NEEDS_PHONE", "This recording was made before Grabadora was reinstalled: rename it on the phone.")
        return ask(data, AskKind.RENAME, recording, clean)
    }

    private fun ask(data: RecorderData, kind: AskKind, r: Recording, name: String = ""): JSONObject {
        if (!data.ask(Ask("", 0, kind, listOf(AskItem.of(r)), name))) throw ToolFailure("CANNOT_ASK", "Grabadora cannot show notifications, so it cannot ask the person: " +
            "they can do it in Grabadora on the phone, or allow its notifications.")
        return JSONObject().put("asked", true).put("done", false).put("needs_confirmation", true).put("id", r.id)
            .put("note", "Not done yet: it happens only if the person opens the notification, reads it in Grabadora and taps «Confirmar» (within an hour).")
    }

    /**
     * The audio of one recording (for a model to transcribe it), in parts of [PART_BYTES] so each answer fits through the
     * relay and the hub: join «audio_base64» of parts 1…parts in order and you have the .m4a. With its date and time, length
     * and weight. Only with a read-and-write token and while the person allows it on the phone; never while recording.
     */
    private fun audio(args: JSONObject, data: RecorderData, zone: ZoneId): JSONObject {
        if (!data.aiListen()) throw notAllowed()
        val recording = find(args, data)
        val part = if (!args.has("part")) 1L else integer(args.opt("part")) ?: throw ToolFailure("BAD_ARGUMENT", "part must be an integer.")
        val parts = Audio.parts(recording.size)
        if (part !in 1..parts) throw ToolFailure("BAD_ARGUMENT", "part must be between 1 and $parts.")
        val bytes = data.read(recording, (part - 1) * PART_BYTES, PART_BYTES)?.takeIf { it.isNotEmpty() || recording.size == 0L }
            ?: throw ToolFailure("NOT_FOUND", "The audio of recording ${recording.id} can't be read (it may have been deleted).")
        return JSONObject().put("recording", summary(recording, zone).put("file_name", Veil.file(recording)))
            .put("mime_type", recording.mime).put("part", part).put("parts", parts).put("part_bytes", bytes.size)
            .apply { if (part < parts) put("next_part", part + 1) }
            .put("how", "Join audio_base64 of parts 1 to $parts in order, decode it and you have the ${recording.extension} file to transcribe.")
            .put("audio_base64", java.util.Base64.getEncoder().encodeToString(bytes))
    }

    /** The text is what was said, so it leaves only like the audio: with «Dejar que la IA escuche» on. */
    private fun transcript(r: Recording, t: TranscriptInfo, zone: ZoneId, data: RecorderData) = JSONObject().put("recording", summary(r, zone))
        .put("status", t.status.name).apply {
            if (t.status == TranscriptStatus.WORKING) put("progress", Math.round(t.progress * 100) / 100.0)
            if (t.status == TranscriptStatus.DONE) {
                // Codes said out loud come as ••••••; then «hidden» is true.
                if (data.aiListen()) Veil.transcript(r, t.text).let { put("text", it).put("hidden", it != t.text) }
                else put("text_hidden", "The person hasn't let the AI listen to recordings (Grabadora › Ajustes › «Dejar que la IA escuche las grabaciones»).")
            }
        }

    private fun status(args: JSONObject, data: RecorderData, zone: ZoneId): JSONObject {
        val count = if (!args.has("interruptions")) 5L else integer(args.opt("interruptions"))?.takeIf { it in 0..InterruptionLog.MAX.toLong() }
            ?: throw ToolFailure("BAD_ARGUMENT", "interruptions must be an integer from 0 to ${InterruptionLog.MAX}.")
        val s = data.status()
        val now = JSONObject().put("state", s.state)
        if (s.state != "idle") now.put("name", Veil.name(s.name)).put("seconds", Clock.seconds(s.elapsedMs)).put("length", Clock.timer(s.elapsedMs))
            .put("markers", s.markers).apply { if (s.pausedByOtherSound) put("paused_by", "another_sound") }
        return JSONObject().put("recorder", now)
            .put("format", JSONObject().put("type", s.format.key).apply {
                if (s.format.key == "m4a") put("kbps", s.kbps).put("sample_rate", s.sampleRate) else put("kbps", 23.85).put("sample_rate", 16_000)
            })
            .put("last_interruptions", JSONArray(s.interruptions.take(count.toInt()).map {
                JSONObject().put("what", it.what.key).put("date", date(it.at, zone)).put("saved", it.saved)
            }))
    }

    private fun notAllowed() = ToolFailure("NOT_ALLOWED", "The person hasn't let the AI listen to recordings. Ask them to turn on " +
        "Grabadora › Ajustes › «Dejar que la IA escuche las grabaciones».")

    private fun integer(value: Any?): Long? = (value as? Number)?.takeIf { it is Int || it is Long }?.toLong()

    private fun find(args: JSONObject, data: RecorderData): Recording {
        val id = integer(args.opt("id")) ?: throw ToolFailure("BAD_ARGUMENT", "id must be an integer.")
        return data.recordings().firstOrNull { it.id == id } ?: throw ToolFailure("NOT_FOUND", "No recording with id $id.")
    }

    private fun date(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS).toString()

    /** Name, date and time, length and weight: what a model needs to pick a recording (never where it is; the audio only through rec_audio). */
    private fun summary(r: Recording, zone: ZoneId) = JSONObject().put("id", r.id).put("name", Veil.name(r.name)).put("date", date(r.date, zone))
        .put("seconds", Clock.seconds(r.durationMs)).put("length", Clock.duration(r.durationMs))
        .put("size_bytes", r.size).put("size", Clock.size(r.size, java.util.Locale.forLanguageTag("es"))).put("markers", r.markers.size)

    /** Who started and stopped it. Of another app only its package: the name it gives itself could say anything. */
    private fun origin(o: Origin, zone: ZoneId) = JSONObject().put("started_by", o.start.key).put("started", date(o.startedAt, zone)).apply {
        if (o.start == StartDoor.OTHER_APP) put("app", o.app.ifEmpty { JSONObject.NULL })
        o.stop?.let { put("stopped_by", it.key).put("stopped", date(o.stoppedAt, zone)) }
        o.why?.let { put("interruption", it.key) }
    }

    /** Never where the file is (no path, folder or uri): only what a model needs. */
    private fun details(r: Recording, zone: ZoneId) = summary(r, zone).put("file_name", Veil.file(r)).put("origin", r.origin?.let { origin(it, zone) } ?: JSONObject.NULL)
        .put("markers", JSONArray(r.markers.mapIndexed { i, at ->
            JSONObject().put("n", i + 1).put("at_seconds", Clock.seconds(at)).put("at", Clock.position(at))
        }))
}
