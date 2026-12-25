package com.zirakusa.grabadora.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where a recording's text is: none yet, asked to Arka, being written, done, or why not. */
enum class TranscriptStatus { NONE, WAITING, WORKING, DONE, FAILED, NO_MODEL, NO_ARKA }

/**
 * Which step failed in Arka (Arka 0.10.2 and newer say it), so the screen can say what to do. [BUSY] is Arka 2's: in the
 * first answer only, while the code that comes after says [NO_ANSWER].
 */
enum class TranscriptReason { MODEL_OPEN, AUDIO_DENIED, AUDIO_UNREADABLE, AUDIO_UNSUPPORTED, WHISPER, REFUSED, ARKA_STOPPED, NO_ANSWER, BUSY }

data class TranscriptInfo(val status: TranscriptStatus, val progress: Float = 0f, val text: String = "", val reason: TranscriptReason? = null) {
    /** Asking again makes sense (nothing yet, or it went wrong). */
    val canAsk get() = status in setOf(TranscriptStatus.NONE, TranscriptStatus.FAILED, TranscriptStatus.NO_MODEL, TranscriptStatus.NO_ARKA)
    /** What is missing is fixed inside Arka: «Abrir Arka». */
    val needsArka get() = status == TranscriptStatus.NO_MODEL || reason in setOf(TranscriptReason.ARKA_STOPPED, TranscriptReason.MODEL_OPEN, TranscriptReason.WHISPER)
    val busy get() = status == TranscriptStatus.WAITING || status == TranscriptStatus.WORKING
}

/**
 * The text Arka wrote for each recording (Whisper, on the phone), kept with the other per-recording data, outside
 * backups. Arka calls back with the progress and the result; nothing else writes here.
 */
class TranscriptStore(private val kv: KeyValues, private val now: () -> Long = System::currentTimeMillis) {
    fun get(id: Long): TranscriptInfo {
        val status = TranscriptStatus.entries.firstOrNull { it.name == kv.get("ts_$id") } ?: return TranscriptInfo(TranscriptStatus.NONE)
        // Waiting with no word from Arka for [SILENT_MS] (it closed, or Grabadora was closed meanwhile): it failed.
        val heard = kv.get("tw_$id")?.toLongOrNull()
        if ((status == TranscriptStatus.WAITING || status == TranscriptStatus.WORKING) && heard != null && now() - heard > SILENT_MS)
            return TranscriptInfo(TranscriptStatus.FAILED, reason = TranscriptReason.NO_ANSWER)
        return TranscriptInfo(status, kv.get("tp_$id")?.toFloatOrNull() ?: 0f, kv.get("tt_$id").orEmpty(),
            TranscriptReason.entries.firstOrNull { it.name == kv.get("tr_$id") })
    }

    /** Arka may write here: the person asked for this text and it hasn't come yet. Nobody can put words in any other recording. */
    fun expects(id: Long) = (kv.get("ts_$id") ?: TranscriptStatus.NONE.name).let { it != TranscriptStatus.NONE.name && it != TranscriptStatus.DONE.name }

    fun srt(id: Long): String? = kv.get("tsrt_$id")

    fun waiting(id: Long) { kv.put("ts_$id", TranscriptStatus.WAITING.name); kv.put("tp_$id", null); kv.put("tr_$id", null); kv.put("tw_$id", now().toString()) }

    fun progress(id: Long, progress: Float) {
        if (get(id).status == TranscriptStatus.DONE) return
        kv.put("ts_$id", TranscriptStatus.WORKING.name); kv.put("tp_$id", progress.coerceIn(0f, 1f).toString()); kv.put("tw_$id", now().toString())
    }

    fun done(id: Long, text: String, srt: String?) {
        kv.put("ts_$id", TranscriptStatus.DONE.name); kv.put("tp_$id", null)
        kv.put("tt_$id", text.take(MAX_CHARS)); kv.put("tsrt_$id", srt?.take(MAX_CHARS * 2)); kv.put("tw_$id", null)
    }

    fun failed(id: Long, status: TranscriptStatus, reason: TranscriptReason? = null) {
        kv.put("ts_$id", status.name); kv.put("tp_$id", null); kv.put("tr_$id", reason?.name); kv.put("tw_$id", null)
    }

    /** Arka's first answer said it can't now ([reason]); the same news may already have come through the provider. */
    fun notNow(id: Long, reason: TranscriptReason) { if (get(id).status != TranscriptStatus.DONE) failed(id, TranscriptStatus.FAILED, reason) }

    /** Arka's error code. «NO_ANSWER» after a «busy» is the same news, told with less detail. */
    fun failedWith(id: Long, error: String?) {
        val reason = Transcripts.reason(error)
        failed(id, Transcripts.status(error), if (reason == TranscriptReason.NO_ANSWER && get(id).reason == TranscriptReason.BUSY) TranscriptReason.BUSY else reason)
    }

    /** Arka went away (or never answered) while this one was still on its way; false when it had already finished. */
    fun gaveUp(id: Long, reason: TranscriptReason): Boolean {
        if (!get(id).busy) return false
        failed(id, TranscriptStatus.FAILED, reason); return true
    }

    fun forget(id: Long) { listOf("ts_", "tp_", "tt_", "tsrt_", "tr_", "tw_").forEach { kv.put(it + id, null) } }

    companion object {
        const val MAX_CHARS = 200_000
        /** Arka reports progress every few seconds; this long without a word means it is not coming. */
        const val SILENT_MS = 20 * 60_000L
    }
}

/** Pure rules around transcripts: Arka's answers, what still needs one, and the note sent to Notas. */
object Transcripts {
    /** Arka's error code → what the screen says. */
    fun status(error: String?) = when (error) {
        null -> TranscriptStatus.DONE
        "NO_MODEL" -> TranscriptStatus.NO_MODEL
        else -> TranscriptStatus.FAILED
    }

    /** The failed step inside Arka's error code, when it said one. */
    fun reason(error: String?) = TranscriptReason.entries.firstOrNull { it.name == error }

    /** Why Arka 2 can't now, in the `reason` of its first answer; null when the text is coming (or Arka is 1.1.2). */
    fun notNow(reason: String?) = when (reason) { "open_arka" -> TranscriptReason.ARKA_STOPPED; "busy" -> TranscriptReason.BUSY; else -> null }

    /** Recordings with no text yet (newest first, at most [max]): what «Rellenado» in Arka may write down. */
    fun pending(recordings: List<Recording>, store: TranscriptStore, max: Int = 20) =
        Search.sorted(recordings).filter { it.durationMs > 0 && store.get(it.id).status == TranscriptStatus.NONE }.take(max)

    /** The note for Notas: «🎙 Reunión», then the text and where it came from. */
    fun noteTitle(r: Recording) = "🎙 " + r.name

    fun noteBody(r: Recording, text: String, zone: ZoneId, locale: Locale = Locale.forLanguageTag("es-EC")): String {
        val when_ = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", locale).format(Instant.ofEpochMilli(r.date).atZone(zone))
        return text.trim() + "\n\n— Grabadora · " + when_ + " · " + Clock.duration(r.durationMs)
    }
}
