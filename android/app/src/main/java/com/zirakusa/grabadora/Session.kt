package com.zirakusa.grabadora

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.grabadora.data.Blocked
import com.zirakusa.grabadora.data.Interruption
import com.zirakusa.grabadora.data.Markers
import com.zirakusa.grabadora.data.Run
import com.zirakusa.grabadora.data.Waveform

enum class RecStatus { IDLE, RECORDING, PAUSED }

/** How the last recording ended. */
enum class Ended { SAVED, FAILED, TOO_SHORT, DISCARDED }

/**
 * The recording in progress, as the sheet shows it: name, clock, waveform and flags. [RecorderService] writes it (on
 * the main thread), the screens only read it. [now] is the phone's monotonic clock in millis.
 */
object Session {
    var status by mutableStateOf(RecStatus.IDLE); private set
    var name by mutableStateOf(""); private set
    var run by mutableStateOf(Run()); private set
    /** Recorded time so far (the clock moves on each sample). */
    var elapsed by mutableLongStateOf(0L); private set
    /** One level every 50 ms of recorded time. */
    val levels = mutableStateListOf<Float>()
    var markers by mutableStateOf(emptyList<Long>()); private set
    /** Goes up after each saved recording, so the list reloads; [failed] after one that could not be made. */
    var saved by mutableIntStateOf(0); private set
    var failed by mutableIntStateOf(0); private set
    var ended by mutableStateOf<Ended?>(null); private set
    /** The last pause came from another sound taking the audio (only then does its return resume). */
    var pausedByFocus by mutableStateOf(false); private set
    /** What last interrupted (or refused) a recording, for the list's notice; null once closed. */
    var interruption by mutableStateOf<Interruption?>(null)
    var refused by mutableStateOf<Blocked?>(null)
    /** This recording was asked for by another app (it gets the file back). */
    var forApp by mutableStateOf(false); private set
    /** The «record sound» request being answered (made by [RecordForAppActivity]): only that one gets the file, never another app's. */
    var request by mutableStateOf<String?>(null); private set
    /** The file of the last saved recording, for the app that asked for it (never shown, never sent to the AI). */
    var lastSaved by mutableStateOf<String?>(null); private set
    /** When the last recording was saved (wall clock), so the widget says «Guardada» for two seconds. */
    var savedAt by mutableLongStateOf(0L); private set

    val active get() = status != RecStatus.IDLE

    /** The person tapped the red button for the app of [id]: what an earlier recording left is no answer for it. */
    fun expect(id: String) { request = id; ended = null; lastSaved = null }

    fun begin(name: String, now: Long, forApp: Boolean = false, request: String? = null) {
        this.request = request
        this.name = name; run = Run.start(now); elapsed = 0; levels.clear(); markers = emptyList(); status = RecStatus.RECORDING
        this.forApp = forApp; pausedByFocus = false; ended = null; lastSaved = null; refused = null; interruption = null
    }

    /** A reading of the microphone: the waveform stays in step with the clock (one level per 50 ms recorded). */
    fun sample(level: Float, now: Long) {
        if (status != RecStatus.RECORDING) return
        elapsed = run.elapsed(now)
        val wanted = Waveform.index(elapsed) + 1
        while (levels.size < wanted) levels.add(level)
    }

    fun pause(now: Long, byFocus: Boolean = false) {
        if (status == RecStatus.RECORDING) { run = run.pause(now); elapsed = run.elapsed(now); status = RecStatus.PAUSED; pausedByFocus = byFocus }
    }
    fun resume(now: Long) { if (status == RecStatus.PAUSED) { run = run.resume(now); status = RecStatus.RECORDING; pausedByFocus = false } }
    fun mark(now: Long) { if (active) markers = Markers.add(markers, run.elapsed(now)) }

    fun end(ok: Boolean) = finish(if (ok) Ended.SAVED else Ended.FAILED, null)

    /** The recording is over: [how], and for a saved one its file ([uri]) for the app that asked. */
    fun finish(how: Ended, uri: String?, wallNow: Long = System.currentTimeMillis()) {
        status = RecStatus.IDLE; run = Run(); elapsed = 0; levels.clear(); markers = emptyList(); name = ""; pausedByFocus = false
        ended = how
        when (how) {
            Ended.SAVED -> { lastSaved = uri; savedAt = wallNow; saved++ }
            Ended.FAILED -> failed++
            Ended.TOO_SHORT -> interruption = Interruption.TOO_SHORT
            Ended.DISCARDED -> {}
        }
    }
}
