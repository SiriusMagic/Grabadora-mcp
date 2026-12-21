package com.zirakusa.grabadora.data

/**
 * «Búsquedas recientes»: up to [MAX], newest first, never two alike (accents and letter case do not count), kept in
 * the app's preferences (never in backups). Only on the phone: the AI never sees it.
 */
class SearchHistory(private val kv: KeyValues) {
    fun all(): List<String> = kv.get(KEY).orEmpty().split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.take(MAX)

    /** Remembers [query] (trimmed, up to 100 characters); blank ones are ignored. */
    fun add(query: String): List<String> {
        val q = query.trim().take(100).replace(SEP, ' ')
        if (q.isEmpty()) return all()
        val list = (listOf(q) + all().filterNot { Search.fold(it) == Search.fold(q) }).take(MAX)
        kv.put(KEY, list.joinToString(SEP.toString()))
        return list
    }

    fun remove(query: String): List<String> {
        val list = all().filterNot { it == query }
        kv.put(KEY, list.joinToString(SEP.toString()).ifEmpty { null })
        return list
    }

    fun clear(): List<String> { kv.put(KEY, null); return emptyList() }

    companion object { const val MAX = 10; private const val KEY = "search_history"; private const val SEP = '\u001F' }
}
