package com.zirakusa.familia

/**
 * The text of a report from «Opiniones y sugerencias», built from already translated lines so it can be tested. The
 * technical lines (version, Android, screen) are only added when the person ticks the box; nothing is sent by itself.
 */
object FeedbackText {
    const val MAX_DETAILS = 2000

    fun body(typeLine: String, categoryLine: String?, details: String, technical: List<String>?): String = buildString {
        append(typeLine)
        if (categoryLine != null) append('\n').append(categoryLine)
        append("\n\n").append(details.trim().take(MAX_DETAILS))
        if (!technical.isNullOrEmpty()) {
            append("\n\n")
            technical.forEachIndexed { i, line -> if (i > 0) append('\n'); append(line) }
        }
    }
}

/** The Ajustes search, as in Calculadora: case and accents do not matter, every word must appear somewhere. */
object SettingsSearch {
    const val MAX_LENGTH = 60

    fun normalize(text: String): String = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    fun matches(query: String, vararg texts: String): Boolean {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = texts.joinToString(" ") { normalize(it) }
        return words.all { it in haystack }
    }
}
