package com.zirakusa.grabadora.data

/** What playing does about the phone's events (pure, with tests): calls, audio focus, headphones, headset buttons. */
enum class PlayEvent { FOCUS_LOST, FOCUS_PAUSED, FOCUS_BACK, NOISY, CALL }
enum class PlayReaction { PAUSE, RESUME, NOTHING }

object PlayRules {
    /** Never during a call: the person would hear it on the call. */
    fun canPlay(inCall: Boolean) = !inCall

    fun react(event: PlayEvent, playing: Boolean, pausedByFocus: Boolean): PlayReaction = when (event) {
        PlayEvent.FOCUS_LOST, PlayEvent.NOISY, PlayEvent.CALL, PlayEvent.FOCUS_PAUSED -> if (playing) PlayReaction.PAUSE else PlayReaction.NOTHING
        PlayEvent.FOCUS_BACK -> if (!playing && pausedByFocus) PlayReaction.RESUME else PlayReaction.NOTHING
    }

    /** Headset «next» / «previous»: the recording below or above in the list (newest first); null at the ends. */
    fun next(ids: List<Long>, current: Long): Long? = ids.indexOf(current).takeIf { it >= 0 }?.let { ids.getOrNull(it + 1) }
    fun previous(ids: List<Long>, current: Long): Long? = ids.indexOf(current).takeIf { it > 0 }?.let { ids[it - 1] }

    /** «Anterior» early in a recording goes to the one above; later, back to its start (as players do). */
    fun restartFirst(positionMs: Long) = positionMs > 3_000
}
