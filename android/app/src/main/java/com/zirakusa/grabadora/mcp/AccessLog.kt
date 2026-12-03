package com.zirakusa.grabadora.mcp

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Who tried to use Grabadora's Modo MCP, so the person can see it in Arka › MCP › «Puertos y accesos». One line per
 * request: when, how («relay»: through the public link, the hub or anyone with it; «phone»: an app on this phone), from
 * where (the address Cloudflare saw, or the calling app), the answer (401 wrong token, 403 not allowed, 429 too many…)
 * and what was asked («tools/call nombre»). Never the token, the arguments or the answer. The last [MAX] lines, only on
 * the phone (outside backups); only Arka (same signature) reads them, through [HubLinkProvider] «access_log».
 */
object AccessLog {
    const val MAX = 200
    private const val PREFS = "mcp_access"
    private const val KEY = "log"
    @Volatile private var prefs: SharedPreferences? = null
    private val lock = Any()

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun add(via: String, from: String, status: Int, what: String, at: Long = System.currentTimeMillis()) {
        val p = prefs ?: return
        synchronized(lock) {
            val old = runCatching { JSONArray(p.getString(KEY, null) ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray().put(JSONObject().put("at", at).put("via", if (via == "relay") "relay" else "phone")
                .put("from", clean(from)).put("status", status).put("what", safe(what)))
            for (i in 0 until minOf(old.length(), MAX - 1)) old.optJSONObject(i)?.let { next.put(it) }
            p.edit { putString(KEY, next.toString()) }
        }
    }

    /** The log for Arka: `{"v":1,"log":[…]}`, newest first. */
    fun json(): String = JSONObject().put("v", 1)
        .put("log", runCatching { JSONArray(prefs?.getString(KEY, null) ?: "[]") }.getOrDefault(JSONArray())).toString()

    fun clear() { prefs?.edit { remove(KEY) } }

    /** What a JSON-RPC body asked for: «tools/call nombre», «tools/list», «batch»; never its arguments. */
    fun what(body: String?): String {
        val text = body?.trim().orEmpty()
        if (text.startsWith("[")) return "batch"
        return runCatching {
            val o = JSONObject(text)
            val method = o.optString("method")
            val tool = if (method == "tools/call") o.optJSONObject("params")?.optString("name").orEmpty() else ""
            safe(if (tool.isBlank()) method else "$method $tool")
        }.getOrDefault("")
    }

    /** Only an address (IPv4/IPv6), «local» or an app id is kept as the origin. */
    fun clean(from: String) = from.trim().takeIf { it.length in 2..100 && it.all { c -> c.isLetterOrDigit() || c in ".:_" } } ?: "?"

    private fun safe(what: String) = what.filter { it.isLetterOrDigit() || it in "/_.- " }.take(80)
}
