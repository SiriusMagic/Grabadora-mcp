package com.zirakusa.grabadora.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * One recording as the app shows it. [id] is MediaStore's id (or, on Android 8–9, one made from the file name);
 * [date] in epoch millis; [markers] the flags put while recording (millis from the start); [own] is false for
 * recordings this install did not make (before reinstalling), which Android asks the user about before changing.
 */
data class Recording(val id: Long, val name: String, val fileName: String, val date: Long, val durationMs: Long,
    val size: Long, val location: String = Names.FOLDER, val markers: List<Long> = emptyList(), val uri: String = "",
    val own: Boolean = true, val source: Source = Source.OWN) {
    /** «.m4a» or «.amr», from the file name. */
    val extension get() = Format.of(fileName).extension
    val mime get() = Format.of(fileName).mime
}

/** Where a recording comes from: Grabadora's own folder, or the phone's «Recordings» folder (other recorders, calls). */
enum class Source { OWN, OTHER }

/** «Formato»: AAC in .m4a (default) or AMR wideband in .amr (voice, about 6 times smaller). */
enum class Format(val key: String, val extension: String, val mime: String) {
    M4A("m4a", ".m4a", "audio/mp4"), AMR("amr", ".amr", "audio/amr");

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: M4A
        /** The format of a file, by its ending (anything unknown is treated as .m4a). */
        fun of(fileName: String) = entries.firstOrNull { fileName.endsWith(it.extension, ignoreCase = true) } ?: M4A
        /** AMR wideband: 16 kHz, 23,85 kbps, one channel. */
        const val AMR_RATE = 16_000
        const val AMR_BITS = 23_850
    }
}

/** File names: «20261121_063640» by default, safe characters only, .m4a or .amr, never two alike. */
object Names {
    const val FOLDER = "Music/Grabadora"
    const val EXTENSION = ".m4a"
    /** The endings Grabadora writes. */
    val EXTENSIONS = Format.entries.map { it.extension }
    const val MAX = 80
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
    private val BAD = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    fun default(at: LocalDateTime): String = STAMP.format(at)

    /** A name that is safe as a file: no folder or reserved characters, no leading dot, no .m4a/.amr; null when empty. */
    fun clean(text: String): String? {
        var t = text.replace(BAD, "").trim()
        EXTENSIONS.firstOrNull { t.endsWith(it, ignoreCase = true) }?.let { t = t.dropLast(it.length).trim() }
        t = t.trimStart('.', ' ').take(MAX).trim()
        return t.ifEmpty { null }
    }

    fun file(name: String, extension: String = EXTENSION) = name + extension

    /** «Reunión.m4a» → «Reunión». */
    fun of(fileName: String) = if ('.' in fileName.drop(1)) fileName.substringBeforeLast('.') else fileName

    /** [name], or «name (2)», «name (3)»… when another recording already has it (letter case does not count). */
    fun unique(name: String, taken: Collection<String>): String {
        val lower = taken.map { it.lowercase() }.toSet()
        if (name.lowercase() !in lower) return name
        return generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { it.lowercase() !in lower }
    }
}
