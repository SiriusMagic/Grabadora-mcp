package com.zirakusa.grabadora.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskItem
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.KeyValues
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Requests

/** How an answered request ended, for a short notice. */
enum class AskEnd { GONE, CHANGED, RENAMED, ASKED, FAILED }

/** What the person reads: [ask], its recordings as the phone has them and, for a new name, the [name] it will really get. */
class Asked(val ask: Ask, val recordings: List<Recording>, val name: String)

/** The AI's requests in the app: open one, and do exactly what was on the screen, once, or nothing. */
class AskDesk(kv: KeyValues, now: () -> Long = System::currentTimeMillis) {
    private val requests = Requests(kv, now)
    var shown by mutableStateOf<Asked?>(null); private set
    /** A request got its answer: its notification goes. */
    var onDecided: (String) -> Unit = {}
    var onEnd: (AskEnd) -> Unit = {}

    /** Opens the request [id] over the phone's recordings [now]; one that isn't there never closes the one being read. */
    fun review(id: String, now: List<Recording>) {
        val ask = requests.get(id)
        val seen = ask?.let { look(it, now) }
        if (seen == null) { requests.take(id); onDecided(id); if (shown == null) onEnd(AskEnd.GONE); return }
        if (shown == null || shown?.ask?.id == id) shown = seen
    }
    /** Not now: it stays in its notification. */
    fun close() { shown = null }

    /** The person's answer to [seen], what was on the screen; [act] does it with the recordings and the name that were read. */
    fun decide(seen: Asked, yes: Boolean, now: List<Recording>, act: (Asked) -> Boolean = { false }) {
        if (shown !== seen) return
        shown = null; onDecided(seen.ask.id)
        val ask = requests.take(seen.ask.id)
        if (!yes) return
        if (ask != seen.ask) return onEnd(AskEnd.GONE)
        val fresh = look(ask, now)
        if (fresh == null || fresh.name != seen.name) return onEnd(AskEnd.CHANGED)
        onEnd(when { !runCatching { act(seen) }.getOrDefault(false) -> AskEnd.FAILED; ask.kind == AskKind.RENAME -> AskEnd.RENAMED; else -> AskEnd.ASKED })
    }

    /** The recordings [ask] is about, only if every one is still as it was asked. */
    private fun look(ask: Ask, now: List<Recording>): Asked? {
        val found = ask.items.map { item -> now.firstOrNull { it.id == item.id }?.takeIf { AskItem.of(it) == item } ?: return null }
        if (found.isEmpty()) return null
        val name = if (ask.kind != AskKind.RENAME) "" else Names.unique(ask.newName, now.filter { it.id != found.single().id }.map { it.name })
        return Asked(ask, found, name)
    }
}
