package com.zirakusa.grabadora

import com.zirakusa.grabadora.data.Blocked
import com.zirakusa.grabadora.data.ExternalRequest
import com.zirakusa.grabadora.data.Format
import com.zirakusa.grabadora.data.Interruption
import com.zirakusa.grabadora.data.InterruptionEntry
import com.zirakusa.grabadora.data.InterruptionLog
import com.zirakusa.grabadora.data.Interruptions
import com.zirakusa.grabadora.data.MapValues
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.PlayEvent
import com.zirakusa.grabadora.data.PlayReaction
import com.zirakusa.grabadora.data.PlayRules
import com.zirakusa.grabadora.data.Reaction
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.SearchHistory
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.Source
import com.zirakusa.grabadora.data.Swipe
import com.zirakusa.grabadora.data.Tabs
import com.zirakusa.grabadora.data.WidgetFace
import com.zirakusa.grabadora.data.WidgetLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules of 1.0.0: interruptions, the 1-second rule, AMR, search history, widget, other apps, swipe, tabs, playing. */
class RulesTest {
    @Test fun interruptionsSaveOrPause() {
        listOf(Interruption.CALL, Interruption.MIC_TAKEN, Interruption.FOCUS_LOST, Interruption.SHUTDOWN, Interruption.LOW_STORAGE, Interruption.SIZE_LIMIT)
            .forEach { e ->
                assertEquals(e.name, Reaction.SAVE_AND_STOP, Interruptions.react(e, recording = true, paused = false, pausedByFocus = false))
                assertEquals(e.name, Reaction.SAVE_AND_STOP, Interruptions.react(e, recording = false, paused = true, pausedByFocus = false))
                assertEquals(e.name, Reaction.NOTHING, Interruptions.react(e, recording = false, paused = false, pausedByFocus = false))
            }
        assertEquals(Reaction.PAUSE, Interruptions.react(Interruption.FOCUS_PAUSED, true, false, false))
        assertEquals(Reaction.NOTHING, Interruptions.react(Interruption.FOCUS_PAUSED, false, true, false))
        // Only a pause caused by another sound comes back by itself; the person's own pause stays.
        assertEquals(Reaction.RESUME, Interruptions.react(Interruption.FOCUS_BACK, false, true, pausedByFocus = true))
        assertEquals(Reaction.NOTHING, Interruptions.react(Interruption.FOCUS_BACK, false, true, pausedByFocus = false))
        assertEquals(Reaction.NOTHING, Interruptions.react(Interruption.FOCUS_BACK, true, false, pausedByFocus = true))
    }

    @Test fun startingNeedsNoCallAndRoom() {
        assertEquals(Blocked.IN_CALL, Interruptions.blocked(inCall = true, freeBytes = Long.MAX_VALUE))
        assertEquals(Blocked.LOW_STORAGE, Interruptions.blocked(false, 100L * 1024 * 1024))
        assertNull(Interruptions.blocked(false, 300L * 1024 * 1024))
        assertNull(Interruptions.blocked(false, -1))                                       // unknown space: let it try
        assertNull(Interruptions.blocked(false, 100L * 1024 * 1024, resuming = true))       // a pause can go on with little space
        assertEquals(Blocked.IN_CALL, Interruptions.blocked(true, 0, resuming = true))
        assertTrue(Interruptions.runningOut(10L * 1024 * 1024)); assertFalse(Interruptions.runningOut(-1)); assertFalse(Interruptions.runningOut(60L * 1024 * 1024))
        assertFalse(Interruptions.keep(999)); assertTrue(Interruptions.keep(1_000))
        assertTrue(Interruptions.micTaken(silenced = true, activeRecordings = 1)); assertFalse(Interruptions.micTaken(false, 3))
        assertTrue(Interruptions.micTaken(null, 2)); assertFalse(Interruptions.micTaken(null, 1))
    }

    @Test fun interruptionLog() {
        val log = InterruptionLog(MapValues())
        repeat(25) { log.add(InterruptionEntry(Interruption.CALL, it.toLong(), it % 2 == 0)) }
        log.add(InterruptionEntry(Interruption.TOO_SHORT, 99, false))
        val all = log.all()
        assertEquals(InterruptionLog.MAX, all.size); assertEquals(Interruption.TOO_SHORT, all[0].what); assertEquals(24L, all[1].at); assertTrue(all[1].saved)
        log.clear(); assertTrue(log.all().isEmpty())
        assertEquals(Interruption.MIC_TAKEN, Interruption.from("mic_taken")); assertNull(Interruption.from("nope"))
    }

    @Test fun amrFormat() {
        val kv = MapValues(); val settings = Settings(kv)
        assertEquals(Format.M4A, settings.format)
        settings.format = Format.AMR; assertEquals(Format.AMR, Settings(kv).format)
        settings.format = Format.M4A; assertNull(kv.get("format"))
        assertEquals("Voz.amr", Names.file("Voz", Format.AMR.extension))
        assertEquals("Voz", Names.clean("Voz.amr")); assertEquals("Voz", Names.clean("Voz.M4A"))
        val r = Recording(1, "Voz", "Voz.amr", 0, 1, 1)
        assertEquals(".amr", r.extension); assertEquals("audio/amr", r.mime)
        assertEquals("audio/mp4", Recording(2, "x", "x.m4a", 0, 1, 1).mime)
        assertEquals(Format.M4A, Format.of("raro.ogg")); assertEquals(Format.AMR, Format.from("amr"))
    }

    @Test fun searchHistory() {
        val kv = MapValues(); val h = SearchHistory(kv)
        assertTrue(h.add("  ").isEmpty())
        h.add("reunión"); h.add("clase"); h.add("REUNION")
        assertEquals(listOf("REUNION", "clase"), h.all())                                  // the same search, accents and case aside
        (1..12).forEach { h.add("b$it") }
        assertEquals(SearchHistory.MAX, SearchHistory(kv).all().size); assertEquals("b12", h.all().first())
        assertEquals(9, h.remove("b12").size)
        assertTrue(h.clear().isEmpty()); assertTrue(h.all().isEmpty())
    }

    @Test fun widget() {
        assertEquals(WidgetFace.IDLE, WidgetLogic.face(false, false, 0, 10_000))
        assertEquals(WidgetFace.RECORDING, WidgetLogic.face(true, false, 0, 10_000))
        assertEquals(WidgetFace.PAUSED, WidgetLogic.face(false, true, 0, 10_000))
        assertEquals(WidgetFace.SAVED, WidgetLogic.face(false, false, 9_000, 10_000))
        assertEquals(WidgetFace.IDLE, WidgetLogic.face(false, false, 7_000, 10_000))       // «Guardada» for two seconds
        assertFalse(WidgetLogic.tapSaves(400)); assertTrue(WidgetLogic.tapSaves(1_200))
    }

    @Test fun recordForAnotherApp() {
        assertNull(ExternalRequest.limit(null, null)); assertNull(ExternalRequest.limit(0L, -5))
        assertEquals(500_000L, ExternalRequest.limit(500_000L, null))
        assertEquals(300_000L, ExternalRequest.limit(500_000, 300_000L))                   // the smaller limit wins
        assertEquals(ExternalRequest.MIN_BYTES, ExternalRequest.limit(10, null))
        assertNull(ExternalRequest.limit("100", null))
        assertTrue(ExternalRequest.acceptsType(null)); assertTrue(ExternalRequest.acceptsType("audio/amr")); assertTrue(ExternalRequest.acceptsType("*/*"))
        assertFalse(ExternalRequest.acceptsType("image/png"))
    }

    @Test fun swipeAndTabs() {
        assertEquals(-200f, Swipe.settle(-120f, 200f)); assertEquals(0f, Swipe.settle(-80f, 200f))
        assertEquals(-200f, Swipe.clamp(-900f, 200f)); assertEquals(0f, Swipe.clamp(40f, 200f))
        val own = Recording(1, "a", "a.m4a", 0, 1, 1); val other = Recording(2, "b", "b.m4a", 0, 1, 1, source = Source.OTHER)
        assertEquals(listOf(Source.OWN), Tabs.of(listOf(own))); assertFalse(Tabs.visible(listOf(own)))
        assertEquals(listOf(Source.OWN, Source.OTHER), Tabs.of(listOf(own, other))); assertTrue(Tabs.visible(listOf(other)))
        assertEquals(listOf(other), Tabs.pick(listOf(own, other), Source.OTHER))
    }

    @Test fun playing() {
        assertFalse(PlayRules.canPlay(inCall = true)); assertTrue(PlayRules.canPlay(false))
        listOf(PlayEvent.NOISY, PlayEvent.CALL, PlayEvent.FOCUS_LOST, PlayEvent.FOCUS_PAUSED).forEach {
            assertEquals(it.name, PlayReaction.PAUSE, PlayRules.react(it, playing = true, pausedByFocus = false))
            assertEquals(it.name, PlayReaction.NOTHING, PlayRules.react(it, playing = false, pausedByFocus = false))
        }
        assertEquals(PlayReaction.RESUME, PlayRules.react(PlayEvent.FOCUS_BACK, false, pausedByFocus = true))
        assertEquals(PlayReaction.NOTHING, PlayRules.react(PlayEvent.FOCUS_BACK, false, pausedByFocus = false))  // unplugged: stays paused
        val ids = listOf(5L, 4L, 3L)
        assertEquals(4L, PlayRules.next(ids, 5)); assertNull(PlayRules.next(ids, 3)); assertNull(PlayRules.next(ids, 9))
        assertEquals(4L, PlayRules.previous(ids, 3)); assertNull(PlayRules.previous(ids, 5))
        assertTrue(PlayRules.restartFirst(5_000)); assertFalse(PlayRules.restartFirst(1_000))
    }
}
