package com.zirakusa.grabadora.data

import org.json.JSONObject

/** Where a recording was started: every one of them is a tap of the person. There is no other, and Arka has none. */
enum class StartDoor(val key: String) {
    /** The red capsule of the list. */
    APP("app"),
    /** The red button of the panel that waits ready, opened by the «Empezar a grabar» shortcut or by any app. */
    READY_PANEL("ready_panel"),
    /** The widget's button. */
    WIDGET("widget"),
    /** The red button of «Grabar para otra app». */
    OTHER_APP("other_app")
}

/** Where it was stopped, or that something cut it ([Origin.why]). */
enum class StopDoor(val key: String) {
    APP("app"), LOCK_SCREEN("lock_screen"), WIDGET("widget"), OTHER_APP("other_app"),
    /** A call, another app with the microphone, no space… */
    INTERRUPTION("interruption"),
    /** Android closed the recorder, or the microphone failed. */
    SYSTEM("system")
}

/**
 * «¿Quién la inició?»: the doors a recording was started and stopped by, with their times (epoch millis). Kept only on
 * the phone, with the recording's flags. [app] (package, as Android says it) and [label] (the name that app gives itself): the one
 * that asked, for [StartDoor.OTHER_APP]; empty when Android didn't say.
 */
data class Origin(val start: StartDoor, val startedAt: Long, val stop: StopDoor? = null, val stoppedAt: Long = 0, val why: Interruption? = null,
    val app: String = "", val label: String = "") {

    fun write(): String = JSONObject().put("start", start.key).put("at", startedAt).put("stop", stop?.key ?: "").put("end", stoppedAt)
        .put("why", why?.key ?: "").put("app", app).put("label", label).toString()

    companion object {
        const val LABEL_MAX = 40

        fun read(text: String?): Origin? = runCatching {
            val o = JSONObject(text ?: return null)
            Origin(StartDoor.entries.first { it.key == o.getString("start") }, o.getLong("at"), StopDoor.entries.firstOrNull { it.key == o.optString("stop") },
                o.optLong("end"), Interruption.from(o.optString("why")), o.optString("app"), o.optString("label"))
        }.getOrNull()

        /** A name another app gives itself: short, on one line, with nothing invisible. */
        fun label(text: String) = Names.plain(text).trim().take(LABEL_MAX)
    }
}

/**
 * A recording under [LIMIT_MS] started with the widget and stopped from it (or cut by the phone) may be two taps nobody
 * meant. It is kept, but the person is told and asked in the app: «Conservar» or «Descartar». [kv] holds the ones waiting.
 */
class ShortTakes(private val kv: KeyValues) {
    fun all(): List<Long> = kv.get(KEY).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
    fun add(id: Long) = save((all() - id + id).takeLast(MAX))
    fun done(id: Long) = save(all() - id)
    private fun save(ids: List<Long>) = kv.put(KEY, ids.joinToString(",").ifEmpty { null })

    companion object {
        const val LIMIT_MS = 5_000L
        const val MAX = 20
        private const val KEY = "short_takes"

        /** Whoever stopped it from Grabadora or the lock screen's panel had it in front. */
        fun asks(start: StartDoor, stop: StopDoor, elapsedMs: Long) =
            start == StartDoor.WIDGET && stop != StopDoor.APP && stop != StopDoor.LOCK_SCREEN && elapsedMs < LIMIT_MS
    }
}
