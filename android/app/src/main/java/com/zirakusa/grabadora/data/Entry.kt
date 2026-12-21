package com.zirakusa.grabadora.data

/** The record widget (2×1): what it shows, from the recorder's state. Pure, with tests. */
enum class WidgetFace { IDLE, RECORDING, PAUSED, SAVED }

object WidgetLogic {
    /** «Guardada» stays this long on the widget after saving. */
    const val SAVED_MS = 2_000L

    fun face(recording: Boolean, paused: Boolean, savedAt: Long, now: Long): WidgetFace = when {
        recording -> WidgetFace.RECORDING
        paused -> WidgetFace.PAUSED
        savedAt > 0 && now - savedAt in 0 until SAVED_MS -> WidgetFace.SAVED
        else -> WidgetFace.IDLE
    }

    /** A tap on the widget while recording saves, except in the first second (a double tap must not save nothing). */
    fun tapSaves(elapsedMs: Long) = elapsedMs >= Interruptions.MIN_MS
}

/**
 * «Grabar para otra app» (the standard «record sound» request): the size limit the asking app gave, in bytes, or null
 * for none. Both extras are accepted; a limit too small to hold a second of sound is raised to [MIN_BYTES].
 */
object ExternalRequest {
    const val MIN_BYTES = 8L * 1024

    fun limit(maxBytes: Any?, sizeLimit: Any?): Long? {
        val asked = listOf(maxBytes, sizeLimit).mapNotNull { (it as? Number)?.toLong() }.filter { it > 0 }.minOrNull() ?: return null
        return asked.coerceAtLeast(MIN_BYTES)
    }

    /** The asking app may say which kind of audio it wants; anything that is not audio is refused (cancelled). */
    fun acceptsType(type: String?) = type == null || type == "*/*" || type.startsWith("audio/")
}

/** Swiping a row to the left shows Renombrar and Eliminar: where it settles when let go (pure, with tests). */
object Swipe {
    /** [offset] is how far the row moved (negative to the left); [actions] the width of the two buttons. */
    fun settle(offset: Float, actions: Float): Float = if (offset < -actions / 2) -actions else 0f
    fun clamp(offset: Float, actions: Float): Float = offset.coerceIn(-actions, 0f)
}

/** The source tabs under the title: Grabadora's own always; others only when they have something. One tab: no bar. */
object Tabs {
    fun of(list: List<Recording>): List<Source> = listOf(Source.OWN) + Source.entries.filter { it != Source.OWN && list.any { r -> r.source == it } }
    fun visible(list: List<Recording>) = of(list).size > 1
    fun pick(list: List<Recording>, tab: Source) = list.filter { it.source == tab }
}
