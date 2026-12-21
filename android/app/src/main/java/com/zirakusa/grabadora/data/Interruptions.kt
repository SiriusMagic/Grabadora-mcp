package com.zirakusa.grabadora.data

/**
 * What can cut a recording short, and what Grabadora does then (pure, with tests). The service only reports what
 * Android says; the rule lives here. Everything is detected without the phone permission: the call through the audio
 * mode, another app through the microphone being silenced, the rest through audio focus and system broadcasts.
 */
enum class Interruption(val key: String) {
    /** A call rings or is answered (the audio mode becomes «in call» or «in communication»). */
    CALL("call"),
    /** Another app took the microphone: Android silences ours. */
    MIC_TAKEN("mic_taken"),
    /** Another app took the audio for good (a video, a voice note…). */
    FOCUS_LOST("focus_lost"),
    /** A short sound took the audio for a moment (an alarm, a navigation instruction…). */
    FOCUS_PAUSED("focus_paused"),
    /** The audio came back after [FOCUS_PAUSED]. */
    FOCUS_BACK("focus_back"),
    /** The phone is shutting down or switching to another user. */
    SHUTDOWN("shutdown"),
    /** Almost no free space left. */
    LOW_STORAGE("low_storage"),
    /** The app that asked for the recording set a size limit, and it was reached. */
    SIZE_LIMIT("size_limit"),
    /** The person saved, but it lasted under a second: nothing is kept. */
    TOO_SHORT("too_short");

    companion object { fun from(key: String?) = entries.firstOrNull { it.key == key } }
}

/** What the recorder does about an [Interruption]. */
enum class Reaction { SAVE_AND_STOP, PAUSE, RESUME, NOTHING }

/** Why a recording can't start (or resume) now; null when it can. */
enum class Blocked { IN_CALL, LOW_STORAGE }

object Interruptions {
    /** Under this much free space a recording doesn't start (about 200 MB, as a phone recorder asks). */
    const val START_FREE_BYTES = 200L * 1024 * 1024
    /** Under this much while recording, it is saved and stopped before the phone runs out. */
    const val KEEP_FREE_BYTES = 50L * 1024 * 1024
    /** A recording shorter than this is not kept. */
    const val MIN_MS = 1_000L

    /**
     * [recording] and [paused] describe the recorder now; [pausedByFocus] is true when the last pause came from
     * [Interruption.FOCUS_PAUSED] (only then does the audio coming back resume it: a pause the person made stays).
     */
    fun react(event: Interruption, recording: Boolean, paused: Boolean, pausedByFocus: Boolean): Reaction {
        if (!recording && !paused) return Reaction.NOTHING
        return when (event) {
            Interruption.CALL, Interruption.MIC_TAKEN, Interruption.FOCUS_LOST, Interruption.SHUTDOWN,
            Interruption.LOW_STORAGE, Interruption.SIZE_LIMIT -> Reaction.SAVE_AND_STOP
            Interruption.FOCUS_PAUSED -> if (recording) Reaction.PAUSE else Reaction.NOTHING
            Interruption.FOCUS_BACK -> if (paused && pausedByFocus) Reaction.RESUME else Reaction.NOTHING
            Interruption.TOO_SHORT -> Reaction.NOTHING
        }
    }

    /** Before starting or resuming: never during a call, never without room. */
    fun blocked(inCall: Boolean, freeBytes: Long, resuming: Boolean = false): Blocked? = when {
        inCall -> Blocked.IN_CALL
        !resuming && freeBytes in 0 until START_FREE_BYTES -> Blocked.LOW_STORAGE
        else -> null
    }

    /** While recording: true when it must be saved now for lack of space ([freeBytes] < 0 means unknown). */
    fun runningOut(freeBytes: Long) = freeBytes in 0 until KEEP_FREE_BYTES

    /** True when a recording of [elapsedMs] is long enough to keep. */
    fun keep(elapsedMs: Long) = elapsedMs >= MIN_MS

    /**
     * Another app has the microphone: on Android 10+ Android says our input is silenced; before that, more than one
     * recording at once is the only sign.
     */
    fun micTaken(silenced: Boolean?, activeRecordings: Int) = silenced ?: (activeRecordings > 1)
}

/** One line of «Últimas interrupciones»: what happened and when (epoch millis). */
data class InterruptionEntry(val what: Interruption, val at: Long, val saved: Boolean)

/** The last interruptions, newest first, at most [MAX]; kept in the app's preferences (never in backups). */
class InterruptionLog(private val kv: KeyValues) {
    fun all(): List<InterruptionEntry> = kv.get(KEY).orEmpty().split(';').mapNotNull { part ->
        val bits = part.split(',')
        if (bits.size != 3) return@mapNotNull null
        val what = Interruption.from(bits[0]) ?: return@mapNotNull null
        val at = bits[1].toLongOrNull() ?: return@mapNotNull null
        InterruptionEntry(what, at, bits[2] == "1")
    }

    fun add(entry: InterruptionEntry) {
        val list = (listOf(entry) + all()).take(MAX)
        kv.put(KEY, list.joinToString(";") { "${it.what.key},${it.at},${if (it.saved) 1 else 0}" })
    }

    fun clear() = kv.put(KEY, null)

    companion object { const val MAX = 20; private const val KEY = "interruptions" }
}

/** What rec_status tells the AI about the recorder: never a way to start it, never where files are. */
data class RecorderStatus(val state: String = "idle", val name: String = "", val elapsedMs: Long = 0, val markers: Int = 0,
    val pausedByOtherSound: Boolean = false, val format: Format = Format.M4A, val kbps: Int = Quality.NORMAL.kbps, val sampleRate: Int = 44_100,
    val interruptions: List<InterruptionEntry> = emptyList())
