package com.zirakusa.familia.hub

import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * «Conexión IPC con Gateway Hub» (FAMILIA.md §3): the app's tools reach the outside only through Arka, over Android IPC.
 * No server, no port, no relay. Locks, all required: Android's signature permission on the provider, the caller being
 * Arka's own package with the same signature ([isArka]), the permission the person gave in this app ([enabled]: off from
 * the start, for 1, 7 or 30 days, see [HubGrant]) and, always, an open [HubSession] with an HMAC on every request and
 * answer. Arka can switch it off, never on, and can't make it last longer.
 */
object HubIpc {
    val ARKA = setOf("com.zirakusa.gatewayhub", "com.zirakusa.gatewayhub.prueba")

    /** Whether Arka may use the tools, as of the last [refresh] (every request makes one). */
    var enabled by mutableStateOf(false); private set
    /** What is left of the permission (null: off). */
    var grant by mutableStateOf<HubGrant?>(null); private set
    /** Why it is off. */
    var why by mutableStateOf(HubOff.NEVER); private set
    /** It went off without the person touching it: said once in the app, until [seen]. */
    var notice by mutableStateOf<HubOff?>(null); private set
    /** When Arka last ran something here (0: never). */
    val lastUse: Long get() = prefs?.getLong("used", 0) ?: 0
    private var prefs: SharedPreferences? = null
    private var name = "la app"
    private var clock: () -> HubMoment = { HubMoment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), -1) }
    val session = HubSession()

    @Synchronized fun load(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        name = app.applicationInfo.loadLabel(app.packageManager).toString()
        clock = { HubMoment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)) }
        open(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
    }

    /** Reads what was kept. Nothing is spent yet: [HubClockReceiver] must see the permission as it was before the clock moved. */
    private fun open(p: SharedPreferences) {
        prefs = p; HubLog.prefs = p
        // Until this version Arka could switch it on, and it never ended: that permission doesn't count any more.
        if (p.contains("enabled")) {
            val was = p.getBoolean("enabled", false)
            p.edit(commit = true) {
                remove("enabled")
                if (was) { putString("why", HubOff.UPDATED.name); putString("notice", HubOff.UPDATED.name) }
            }
        }
        val kept = p.getString("grant", null)
        grant = HubGrant.parse(kept); enabled = grant != null
        why = off(p.getString("why", null)) ?: HubOff.NEVER
        notice = off(p.getString("notice", null))
        if (kept != null && grant == null) end(HubOff.CLOCK)
    }
    private fun off(name: String?) = HubOff.entries.firstOrNull { it.name == name }

    /** Only from a tap of the person in this app: on for [days] from now (it starts again if it was on), or off. */
    @Synchronized fun enable(on: Boolean, days: Int = HubGrant.DEFAULT_DAYS) {
        if (!on) { end(HubOff.PERSON); return }
        val g = HubGrant.of(days, clock())
        // Not written: not given (a restart must not find it older or missing).
        if (prefs?.edit()?.putString("grant", g.json())?.remove("notice")?.commit() != true) return
        grant = g; enabled = true; notice = null
    }

    /** Counts the time gone by and switches off when it is over or can't be known. True when Arka may still use the tools. */
    @Synchronized fun refresh(): Boolean = settle { spend(clock()) }

    /** Android says the phone's clock was set. */
    @Synchronized fun clockSet(): Boolean = settle { clockSet(clock()) }

    private fun settle(count: HubGrant.() -> HubGrant.Result): Boolean {
        val before = grant ?: return false
        val result = before.count()
        val after = result.grant
        if (after == null) { end(result.off ?: HubOff.CLOCK); return false }
        // Kept now and then, and always when the clock or the start changed.
        val moved = after.at.boot != before.at.boot || abs((after.at.wall - before.at.wall) - (after.at.elapsed - before.at.elapsed)) > 1000
        if (moved || before.left - after.left >= SAVE) {
            prefs?.edit(commit = true) { putString("grant", after.json()) }
            grant = after
        }
        return true
    }

    /** Off, at once: it also forgets the session. When nobody in the app or Arka asked for it, the person is told once. */
    private fun end(reason: HubOff) {
        val was = enabled || prefs?.contains("grant") == true
        grant = null; enabled = false
        session.close()
        if (!was) return
        val tell = reason.takeIf { it == HubOff.EXPIRED || it == HubOff.CLOCK }
        why = reason; notice = tell
        prefs?.edit(commit = true) { remove("grant"); putString("why", reason.name); if (tell != null) putString("notice", tell.name) else remove("notice") }
    }

    /** The person read the [notice]. */
    @Synchronized fun seen() { notice = null; prefs?.edit { remove("notice") } }

    /** Arka itself: its package, with the same signature as this app. */
    fun isArka(context: Context, caller: String?): Boolean = caller in ARKA &&
        context.packageManager.checkSignatures(context.packageName, caller!!) == PackageManager.SIGNATURE_MATCH

    /**
     * One call from the provider. [arka]: [isArka] said yes; [run] answers one JSON-RPC request (null: not ready);
     * [asked]: Arka would like to be switched on, tell the person.
     * Methods: status, connect, disconnect, handshake, tool, access_log, link (no public link any more).
     */
    fun answer(method: String, extras: Bundle?, arka: Boolean, caller: String, run: (String) -> String?, now: Long = System.currentTimeMillis(), asked: () -> Unit = {}): Bundle {
        if (!arka) { HubLog.add(caller, 403, method, 0, now); return error("NOT_SAME_DEVELOPER", "Solo Arka (Gateway Hub) puede usar este canal.") }
        val on = refresh()
        return when (method) {
            "status" -> status()
            // Arka can only ask: the person switches it on in this app.
            "connect" -> if (on) status() else { asked(); status().apply { putString("error", "NEEDS_PERSON"); putString("message", offText()) } }
            "disconnect" -> { synchronized(this) { end(HubOff.ARKA) }; status() }
            "handshake" -> if (!on) error("IPC_OFF", offText()) else if (session.open(extras?.getString("key"))) Bundle().apply {
                putBoolean("ok", true); putInt("v", 2)
            } else error("BAD_REQUEST", "Clave de sesión no válida.")
            "access_log" -> accessLog(extras, on, caller, now)
            "tool" -> tool(extras, on, caller, run, now)
            else -> error("IPC_ONLY", "Sin enlace público: esta app solo habla con Arka por IPC.")
        }
    }

    /**
     * The log only leaves while the permission lasts and with a session open. Signed (request «access_log») it is checked
     * and the answer comes signed; Arka up to 1.1.0 asks for it unsigned, and still gets it.
     */
    private fun accessLog(extras: Bundle?, on: Boolean, caller: String, now: Long): Bundle {
        if (!on) return error("IPC_OFF", offText())
        if (!session.isOpen) return error("NO_SESSION", UNSIGNED)
        val signed = extras != null && SIGNED.any(extras::containsKey)
        if (!signed) return Bundle().apply { putString("log", HubLog.json()) }
        val pass = accept("access_log", extras, caller, "access_log", now)
        if (pass.error != null) return error(pass.error, UNSIGNED)
        val log = HubLog.json()
        return Bundle().apply { putString("log", log); putString("mac", pass.sign(log)) }
    }

    private fun accept(request: String, extras: Bundle, caller: String, what: String, now: Long): HubSession.Accepted =
        session.accept(request, extras.getString("nonce"), extras.getLong("at"), extras.getString("mac"))
            .also { if (it.error != null) HubLog.add(caller, 401, what, 0, now) }

    private fun tool(extras: Bundle?, on: Boolean, caller: String, run: (String) -> String?, now: Long): Bundle {
        val request = extras?.getString("request")
        val what = HubLog.what(request)
        if (!on) { HubLog.add(caller, 403, what, 0, now); return error("IPC_OFF", offText()) }
        if (request.isNullOrBlank() || request.length > MAX_REQUEST) return error("BAD_REQUEST", "Petición vacía o demasiado grande.")
        val pass = accept(request, extras, caller, what, now)
        if (pass.error != null) return error(pass.error, UNSIGNED)
        val start = System.nanoTime()
        val response = run(request) ?: return error("NOT_READY", "La app aún no está lista.")
        // Switched off while it was working: the answer stays here.
        if (!enabled) { HubLog.add(caller, 403, what, 0, now); return error("IPC_OFF", offText()) }
        HubLog.add(caller, 200, what, (System.nanoTime() - start) / 1_000_000, now)
        prefs?.edit { putLong("used", now) }
        return Bundle().apply { putString("response", response); putString("mac", pass.sign(response)) }
    }

    /**
     * What Arka reads: on or off, until when (by this phone's clock), why it is off and where the person switches it on;
     * and, for older Arka versions, the old keys (remote = the hub may use the tools).
     */
    fun status() = Bundle().apply {
        val g = grant?.takeIf { enabled }
        putBoolean("ipc", true); putBoolean("remote", enabled); putBoolean("enabled", enabled); putBoolean("localMcp", enabled)
        putBoolean("session", session.isOpen); putString("state", if (enabled) "IPC" else "OFF")
        putBoolean("person_only", true)
        if (g != null) { putInt("days", g.days); putLong("left", g.left); putLong("until", g.at.wall + g.left) }
        else { putString("why", why.name); putString("where", place()) }
    }

    fun error(code: String, message: String) = Bundle().apply { putString("error", code); putString("message", message) }

    private fun place() = "$name › Ajustes › Conexión IPC con Gateway Hub"
    private fun offText() = "Enciéndelo en ${place()}. Solo la persona puede hacerlo, en esa app."

    /** Tests: another clock, and the app as if it had just started. */
    @VisibleForTesting internal fun restart(from: SharedPreferences, at: () -> HubMoment) { session.close(); clock = at; open(from) }

    private const val PREFS = "hub_ipc"
    private const val UNSIGNED = "Petición sin firma válida: Arka tiene que abrir una sesión nueva. Si no lo hace, actualiza Arka."
    private val SIGNED = listOf("mac", "nonce", "at")
    private const val SAVE = 60_000L
    const val MAX_REQUEST = 1 shl 20
}

/** The clock was set: the permission is counted before anything trusts the new time. Not exported; only Android sends it. */
class HubClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED) return
        HubIpc.load(context); HubIpc.clockSet()
    }
}

/**
 * Who used the channel, so the person sees it in Arka › Puertos: when, which app called, the answer (200, 401 bad
 * signature, 403 not Arka or switched off), what was asked («tools/call nombre») and how long it took. Never the
 * arguments or the answer. The last [MAX], only on the phone (outside backups).
 */
object HubLog {
    const val MAX = 200
    internal var prefs: SharedPreferences? = null
    private val lock = Any()

    fun add(from: String, status: Int, what: String, ms: Long, at: Long = System.currentTimeMillis()) {
        val p = prefs ?: return
        synchronized(lock) {
            val old = runCatching { JSONArray(p.getString("log", null) ?: "[]") }.getOrDefault(JSONArray())
            val next = JSONArray().put(JSONObject().put("at", at).put("via", "phone").put("from", clean(from))
                .put("status", status).put("what", safe(what)).put("ms", ms))
            for (i in 0 until minOf(old.length(), MAX - 1)) old.optJSONObject(i)?.let { next.put(it) }
            p.edit { putString("log", next.toString()) }
        }
    }

    /** `{"v":2,"log":[…]}`, newest first (the same shape Arka read before, plus «ms»). */
    fun json(): String = JSONObject().put("v", 2)
        .put("log", runCatching { JSONArray(prefs?.getString("log", null) ?: "[]") }.getOrDefault(JSONArray())).toString()

    fun clear() { prefs?.edit { remove("log") } }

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

    fun clean(from: String) = from.trim().takeIf { it.length in 2..100 && it.all { c -> c.isLetterOrDigit() || c in ".:_" } } ?: "?"
    private fun safe(what: String) = what.filter { it.isLetterOrDigit() || it in "/_.- " }.take(80)
}

/**
 * The provider every app declares (signature permission, `com.zirakusa.gatewayhub.link` meta-data): it only checks
 * that Arka is calling and hands each JSON-RPC request to [run].
 */
abstract class HubIpcProvider : ContentProvider() {
    /** Answers one JSON-RPC request with the app's tools (null: not ready yet). */
    abstract fun run(context: Context, request: String): String?

    override fun onCreate(): Boolean { context?.let(HubIpc::load); return true }
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method !in METHODS) return null
        val context = context ?: return null
        HubIpc.load(context)
        val caller = callingPackage ?: "?"
        return HubIpc.answer(method, extras, HubIpc.isArka(context, caller), caller, { run(context, it) }, asked = { HubAsk.notify(context) })
    }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private companion object { val METHODS = setOf("link", "connect", "disconnect", "status", "handshake", "tool", "access_log") }
}
