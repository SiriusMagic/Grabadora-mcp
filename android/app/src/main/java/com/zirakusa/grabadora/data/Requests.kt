package com.zirakusa.grabadora.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** What the AI may ask for: a new name for a recording, or its text (Arka gets to read the audio). */
enum class AskKind { RENAME, TRANSCRIBE }

/** A recording as it was when the AI asked: if any of this is different later, it is not the same one. */
data class AskItem(val id: Long, val name: String, val date: Long, val size: Long) {
    companion object { fun of(r: Recording) = AskItem(r.id, r.fileName, r.date, r.size) }
}

/** Something the AI asked for and only the person can do, inside the app. It never changes once made. [newName]: for [AskKind.RENAME], without its ending. */
data class Ask(val id: String, val at: Long, val kind: AskKind, val items: List<AskItem>, val newName: String = "")

/**
 * What waits for the person's answer, kept in the app's preferences (as in SMS and Teléfono). Few at a time ([PENDING]) and
 * few in a while ([RECENT] every [WINDOW]), so the AI can't flood the phone with notices; each is good for [LIFE] and one answer.
 */
class Requests(private val kv: KeyValues, private val now: () -> Long = System::currentTimeMillis) {
    /** Keeps [ask] (its id and time are given here). The same one still waiting is not kept twice. Null: too many. */
    fun add(ask: Ask): Ask? = synchronized(LOCK) {
        val time = now()
        val recent = times().filter { time - it in 0 until WINDOW }
        if (recent.size >= RECENT) return null
        val all = pending()
        val same = all.firstOrNull { it.copy(id = "", at = 0) == ask.copy(id = "", at = 0) }
        if (same == null && all.size >= PENDING) return null
        kv.put(TIMES, JSONArray(recent + time).toString())
        same ?: ask.copy(id = id(), at = time).also { save(all + it) }
    }

    fun get(id: String): Ask? = synchronized(LOCK) { pending().firstOrNull { it.id == id } }

    /** The one with [id], out of the list: whoever takes it is the only one who can act on it. */
    fun take(id: String): Ask? = synchronized(LOCK) {
        val all = pending()
        all.firstOrNull { it.id == id }?.also { save(all - it) }
    }

    fun pending(): List<Ask> = synchronized(LOCK) {
        val time = now()
        runCatching {
            val a = JSONArray(kv.get(ASKS) ?: "[]")
            (0 until a.length()).map { read(a.getJSONObject(it)) }
        }.getOrDefault(emptyList()).filter { time - it.at in 0 until LIFE }
    }

    private fun read(o: JSONObject) = Ask(o.getString("id"), o.getLong("at"), AskKind.valueOf(o.getString("kind")),
        o.getJSONArray("items").let { a -> (0 until a.length()).map(a::getJSONObject) }.map { AskItem(it.getLong("id"), it.getString("name"), it.getLong("date"), it.getLong("size")) },
        o.getString("new"))
    private fun save(all: List<Ask>) = kv.put(ASKS, JSONArray(all.map { a ->
        JSONObject().put("id", a.id).put("at", a.at).put("kind", a.kind.name).put("new", a.newName)
            .put("items", JSONArray(a.items.map { JSONObject().put("id", it.id).put("name", it.name).put("date", it.date).put("size", it.size) }))
    }).toString())
    private fun times(): List<Long> = runCatching { JSONArray(kv.get(TIMES) ?: "[]").let { a -> (0 until a.length()).map(a::getLong) } }.getOrDefault(emptyList())
    private fun id() = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val PENDING = 3
        const val RECENT = 5
        const val WINDOW = 10 * 60_000L
        const val LIFE = 60 * 60_000L
        private const val ASKS = "asks"; private const val TIMES = "ask_times"
        private val LOCK = Any()
    }
}
