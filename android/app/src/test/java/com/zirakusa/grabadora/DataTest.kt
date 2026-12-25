package com.zirakusa.grabadora

import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.data.Markers
import com.zirakusa.grabadora.data.MapValues
import com.zirakusa.grabadora.data.MetaStore
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.PeakMeter
import com.zirakusa.grabadora.data.Quality
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Run
import com.zirakusa.grabadora.data.Search
import com.zirakusa.grabadora.data.Selection
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.TranscriptInfo
import com.zirakusa.grabadora.data.TranscriptReason
import com.zirakusa.grabadora.data.TranscriptStatus
import com.zirakusa.grabadora.data.TranscriptStore
import com.zirakusa.grabadora.data.Transcripts
import com.zirakusa.grabadora.data.Waveform
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

/** The pure rules of data/: names, clocks, sizes, waveform, flags, search, selection, settings and the summary. */
class DataTest {
    private fun rec(id: Long, name: String, date: Long = id, ms: Long = 3_000) = Recording(id, name, Names.file(name), date, ms, 1000)

    @Test fun fileNames() {
        assertEquals("20261121_063640", Names.default(LocalDateTime.of(2026, 11, 21, 6, 36, 40)))
        assertEquals("Reunión equipo", Names.clean("  Reunión/ equipo.m4a "))
        assertEquals("Notas", Names.clean("..Notas"))
        assertEquals("ab", Names.clean("a:*?\"<>|\\b"))
        assertNull(Names.clean(" / .m4a "))
        assertEquals(Names.MAX, Names.clean("x".repeat(200))!!.length)
        assertEquals("Reunión", Names.of("Reunión.m4a")); assertEquals(".m4a", Names.of(".m4a"))
        assertEquals("Clase", Names.unique("Clase", listOf("Otra")))
        assertEquals("Clase (3)", Names.unique("Clase", listOf("clase", "Clase (2)")))
    }

    @Test fun clocksAndSizes() {
        assertEquals("00:00:03", Clock.timer(3_999)); assertEquals("01:02:03", Clock.timer(3_723_000)); assertEquals("00:00:00", Clock.timer(-5))
        assertEquals("00:03", Clock.duration(2_600)); assertEquals("1:02:03", Clock.duration(3_723_000)); assertEquals("59:59", Clock.duration(3_599_000))
        assertEquals("00:02", Clock.position(2_900))
        assertEquals(3.2, Clock.seconds(3_249), 0.0)
        val es = Locale.forLanguageTag("es-EC")
        assertEquals("512 B", Clock.size(512, es)); assertEquals("44,77 KB", Clock.size(45_844, es))
        assertEquals("3,20 MB", Clock.size(3_355_443, es)); assertEquals("1.50 GB", Clock.size(1_610_612_736, Locale.US))
    }

    @Test fun recordingClockSkipsPauses() {
        var run = Run.start(1_000)
        assertEquals(4_000, run.elapsed(5_000))
        run = run.pause(5_000); assertFalse(run.running); assertEquals(4_000, run.elapsed(60_000))
        run = run.resume(60_000).resume(61_000); assertEquals(6_000, run.elapsed(62_000))
    }

    @Test fun waveform() {
        assertEquals(0f, Waveform.level(-3)); assertEquals(1f, Waveform.level(40_000)); assertEquals(0.5f, Waveform.level(8192), 0.01f)
        assertEquals(20, Waveform.index(1_000))
        val levels = floatArrayOf(0.1f, 0.9f, 0.2f, 0.3f, 0.5f, 0.4f)
        assertArrayEquals(floatArrayOf(0.9f, 0.3f, 0.5f), Waveform.downsample(levels, 3), 0f)
        assertArrayEquals(levels, Waveform.downsample(levels, 10), 0f)
        assertEquals(0, Waveform.downsample(levels, 0).size)
        assertArrayEquals(floatArrayOf(0.5f, 1f), Waveform.normalize(floatArrayOf(0.2f, 0.4f)), 0.001f)
        assertArrayEquals(floatArrayOf(0f, 0f), Waveform.normalize(floatArrayOf(0f, 0f)), 0f)
        assertArrayEquals(floatArrayOf(0f, 1f, 0.6f), Waveform.decode(Waveform.encode(floatArrayOf(0f, 1f, 0.6f))), 0.01f)
        val meter = PeakMeter(2)
        listOf(100, -32767, 5, 0, 8192).forEach(meter::add)
        assertArrayEquals(floatArrayOf(1f, 0.0124f, 0.5f), meter.result(), 0.01f)
    }

    @Test fun markers() {
        var m = Markers.add(emptyList(), 5_000)
        m = Markers.add(m, 1_000); m = Markers.add(m, 5_400); m = Markers.add(m, -1)
        assertEquals(listOf(1_000L, 5_000L), m)
        assertEquals(5_000L, Markers.next(m, 1_000)); assertNull(Markers.next(m, 5_000)); assertEquals(1_000L, Markers.previous(m, 5_000))
        assertEquals(listOf(1_000L), Markers.remove(m, 5_000))
        assertEquals(listOf(3L, 20L), Markers.parse("20, x,3,-4,3")); assertEquals("1000,5000", Markers.serialize(m))
        assertEquals(Markers.MAX, (0 until 200).fold(emptyList<Long>()) { acc, i -> Markers.add(acc, i * 2_000L) }.size)
    }

    @Test fun searchAndSort() {
        val list = listOf(rec(1, "Reunión de equipo"), rec(2, "Clase de química"), rec(3, "Idea"))
        assertEquals(listOf(3L, 2L, 1L), Search.sorted(list).map { it.id })
        assertEquals(listOf(1L), Search.filter(list, "reunion EQUIPO").map { it.id })
        assertEquals(listOf(2L), Search.filter(list, "quimica").map { it.id })
        assertEquals(3, Search.filter(list, "  ").size); assertTrue(Search.filter(list, "nada").isEmpty())
    }

    @Test fun selectionRules() {
        val list = listOf(rec(1, "a"), rec(2, "b"))
        var s = Selection.NONE.start(1)
        assertTrue(s.on); assertTrue(s.canRename); assertTrue(s.canDetails); assertTrue(s.canShare)
        s = s.toggle(2); assertEquals(2, s.count); assertFalse(s.canRename); assertFalse(s.canDetails); assertTrue(s.canDelete); assertTrue(s.allOf(list))
        s = s.toggleAll(list); assertEquals(0, s.count); assertFalse(s.canShare); assertTrue(s.on)
        s = s.toggleAll(list).keep(list.take(1)); assertEquals(setOf(1L), s.ids); assertEquals(listOf("a"), s.picked(list).map { it.name })
        assertFalse(Selection.NONE.allOf(emptyList()))
    }

    @Test fun settingsAndMeta() {
        val values = MapValues()
        val s = Settings(values)
        assertEquals(Quality.NORMAL, s.quality); assertEquals(44_100, s.sampleRate)
        s.quality = Quality.HIGH; s.sampleRate = 48_000; assertEquals(256_000, Settings(values).quality.bitRate); assertEquals(48_000, Settings(values).sampleRate)
        values.put("rate", "8000"); values.put("quality", "999"); assertEquals(44_100, s.sampleRate); assertEquals(Quality.NORMAL, s.quality)
        val meta = MetaStore(values)
        meta.save(7, 3_000, listOf(1_000)); meta.move(7, 9)
        assertEquals(listOf(1_000L), meta.markers(9)); assertEquals(3_000, meta.duration(9)); assertEquals(0, meta.duration(7))
        meta.forget(9); assertTrue(meta.markers(9).isEmpty())
    }

    @Test fun summaryLines() {
        val t = SummaryLines.Texts("Grabando · %1\$s", "En pausa · %1\$s", "Última: %1\$s · %2\$s") { "$it grabaciones" }
        assertEquals(emptyList<String>(), SummaryLines.lines(emptyList(), RecStatus.IDLE, 0, t))
        val list = listOf(rec(1, "Vieja", 10), rec(2, "Clase", 20, 62_000))
        assertEquals(listOf("Grabando · 00:01:05", "2 grabaciones", "Última: Clase · 01:02"), SummaryLines.lines(list, RecStatus.RECORDING, 65_000, t))
        assertEquals("En pausa · 00:00:02", SummaryLines.lines(list, RecStatus.PAUSED, 2_000, t).first())
    }

    @Test fun transcriptsAreKeptAndSentToNotes() {
        val kv = MapValues()
        val store = TranscriptStore(kv)
        assertEquals(TranscriptStatus.NONE, store.get(7).status)
        assertTrue(store.get(7).canAsk)
        store.waiting(7); assertTrue(store.get(7).busy)
        store.progress(7, 1.5f); assertEquals(1f, store.get(7).progress, 0f)
        store.done(7, "Hola.", "1\n00:00:00,000 --> 00:00:01,000\nHola.\n\n")
        assertEquals(TranscriptInfo(TranscriptStatus.DONE, 0f, "Hola."), store.get(7))
        store.progress(7, 0.2f); assertEquals(TranscriptStatus.DONE, store.get(7).status)      // a late progress never undoes it
        assertTrue(store.srt(7)!!.contains("-->"))
        store.forget(7); assertEquals(TranscriptStatus.NONE, store.get(7).status); assertEquals(null, store.srt(7))
        assertEquals(TranscriptStatus.DONE, Transcripts.status(null))
        assertEquals(TranscriptStatus.NO_MODEL, Transcripts.status("NO_MODEL"))
        assertEquals(TranscriptStatus.FAILED, Transcripts.status("ANYTHING"))
        // Arka says which step failed; the screen keeps it until the next try.
        assertEquals(TranscriptStatus.FAILED, Transcripts.status("AUDIO_DENIED"))
        assertEquals(TranscriptReason.AUDIO_DENIED, Transcripts.reason("AUDIO_DENIED"))
        assertEquals(null, Transcripts.reason("FAILED")); assertEquals(null, Transcripts.reason(null))
        store.failed(9, TranscriptStatus.FAILED, Transcripts.reason("MODEL_OPEN"))
        assertEquals(TranscriptReason.MODEL_OPEN, store.get(9).reason); assertTrue(store.get(9).canAsk)
        store.waiting(9); assertEquals(null, store.get(9).reason)
        // Arka closed (or went silent) while it was on its way: the card stops waiting and lets the person try again.
        var clock = 1_000L
        val timed = TranscriptStore(MapValues()) { clock }
        timed.waiting(3); assertTrue(timed.gaveUp(3, TranscriptReason.ARKA_STOPPED))
        assertEquals(TranscriptInfo(TranscriptStatus.FAILED, reason = TranscriptReason.ARKA_STOPPED), timed.get(3)); assertTrue(timed.get(3).canAsk)
        timed.done(4, "Listo.", null); assertFalse(timed.gaveUp(4, TranscriptReason.ARKA_STOPPED)); assertEquals(TranscriptStatus.DONE, timed.get(4).status)
        timed.waiting(5); clock += TranscriptStore.SILENT_MS; timed.progress(5, 0.5f); assertTrue(timed.get(5).busy)
        clock += TranscriptStore.SILENT_MS + 1
        assertEquals(TranscriptReason.NO_ANSWER, timed.get(5).reason); assertTrue(timed.get(5).canAsk)
        val zone = java.time.ZoneId.of("America/Guayaquil")
        val date = java.time.ZonedDateTime.of(2026, 12, 3, 10, 25, 0, 0, zone).toInstant().toEpochMilli()
        val r = Recording(5, "Reunión", "Reunión.m4a", date, 62_000, 1_000)
        val older = Recording(4, "Antes", "Antes.m4a", date - 1000, 5_000, 1_000)
        store.done(4, "x", null)
        assertEquals(listOf(5L), Transcripts.pending(listOf(older, r, Recording(6, "Vacía", "Vacía.m4a", date, 0, 0)), store).map { it.id })
        assertEquals("🎙 Reunión", Transcripts.noteTitle(r))
        assertEquals("Texto.\n\n— Grabadora · 3 dic 2026, 10:25 · 01:02", Transcripts.noteBody(r, " Texto. ", zone))
    }

    /** Arka 2 closed or in use: its first answer and the provider say it, in any order; Arka 1.1.2 sends no reason. */
    @Test fun arkaCannotNow() {
        assertEquals(TranscriptReason.ARKA_STOPPED, Transcripts.notNow("open_arka")); assertEquals(TranscriptReason.BUSY, Transcripts.notNow("busy"))
        assertEquals(null, Transcripts.notNow(null)); assertEquals(null, Transcripts.notNow("other"))
        val store = TranscriptStore(MapValues())
        store.waiting(1); store.notNow(1, TranscriptReason.BUSY); store.failedWith(1, "NO_ANSWER"); assertEquals(TranscriptReason.BUSY, store.get(1).reason)
        store.waiting(2); store.failedWith(2, "NO_ANSWER"); assertEquals(TranscriptReason.NO_ANSWER, store.get(2).reason)
        store.notNow(2, TranscriptReason.BUSY); assertEquals(TranscriptReason.BUSY, store.get(2).reason); assertTrue(store.get(2).canAsk); assertFalse(store.get(2).needsArka)
        store.waiting(2); store.failedWith(2, "NO_ANSWER"); assertEquals(TranscriptReason.NO_ANSWER, store.get(2).reason)     // a new try starts clean
        store.waiting(3); store.failedWith(3, "ARKA_STOPPED"); assertTrue(store.get(3).needsArka)
        store.failedWith(3, "NO_MODEL"); assertTrue(store.get(3).needsArka); assertEquals(TranscriptStatus.NO_MODEL, store.get(3).status)
        store.done(4, "Listo.", null); store.notNow(4, TranscriptReason.BUSY); assertEquals("Listo.", store.get(4).text); assertEquals(TranscriptStatus.DONE, store.get(4).status)
    }

    /** «Estados y errores» of the list: its silhouette until read, an error only when nothing is shown, and the player. */
    @Test fun listLoadStates() {
        val state = com.zirakusa.grabadora.ui.RecState(MapValues())
        assertFalse(state.loaded); assertFalse(state.loadFailed)                               // the silhouette, not «Sin grabaciones»
        state.showFailed(); assertTrue(state.loadFailed)                                        // nothing to show: say it, Reintentar
        state.show(listOf(rec(1, "Clase"))); assertTrue(state.loaded); assertFalse(state.loadFailed)
        state.showFailed(); assertFalse(state.loadFailed); assertEquals(1, state.recordings.size)  // a later failure keeps the list
        state.playFailed = true; state.open(state.recordings.first()); assertFalse(state.playFailed)   // each opening tries again
    }
}
