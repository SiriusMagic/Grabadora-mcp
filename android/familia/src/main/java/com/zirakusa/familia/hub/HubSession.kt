package com.zirakusa.familia.hub

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The signed IPC session with Arka (FAMILIA.md §3). Arka opens it with a fresh random key («handshake», over the
 * signature-protected Binder call); every request then carries a nonce, its time and an HMAC-SHA256 of both and the
 * request, and every answer comes back signed over the same nonce. A request with a wrong MAC, an old time (more than
 * [WINDOW] ms away) or a nonce already seen is refused. A nonce is only forgotten once its request is too old to pass;
 * if too many are remembered new ones are refused (BUSY), never the old ones dropped; and a clock set back ends the
 * session, because old requests would look fresh again. The key lives only in memory: a restarted app answers
 * NO_SESSION and Arka opens a new one. Pure (no Android), so the same code is tested here and copied into Arka.
 */
class HubSession(private val now: () -> Long = System::currentTimeMillis) {
    private var key: ByteArray? = null
    /** Each nonce with the time its request says. */
    private val seen = HashMap<String, Long>()
    /** The latest time this session has known. */
    private var latest = Long.MIN_VALUE

    val isOpen: Boolean @Synchronized get() = key != null

    /** Opens a new session with [keyBase64] (32 random bytes); false (and nothing changes) when it is not one, or is the key in use. */
    @Synchronized fun open(keyBase64: String?): Boolean {
        val k = decode(keyBase64)?.takeIf { it.size == KEY_BYTES } ?: return false
        if (key?.let { MessageDigest.isEqual(it, k) } == true) return false
        key = k; seen.clear(); latest = now()
        return true
    }

    @Synchronized fun close() { key = null; seen.clear() }

    /** Null when the request is genuine and fresh; else the error code (NO_SESSION, BAD_NONCE, STALE, REPLAY, BAD_MAC, BUSY). */
    fun check(request: String, nonce: String?, at: Long, mac: String?): String? = accept(request, nonce, at, mac).error

    /** [check], and who signs the answer: with the key that let the request in, even if the session changes meanwhile. */
    @Synchronized fun accept(request: String, nonce: String?, at: Long, mac: String?): Accepted {
        val k = key ?: return Accepted("NO_SESSION")
        val time = now()
        if (time < latest) { close(); return Accepted("NO_SESSION") }
        latest = time
        if (nonce == null || decode(nonce)?.size != NONCE_BYTES) return Accepted("BAD_NONCE")
        if (at !in time - WINDOW..time + WINDOW) return Accepted("STALE")
        // The same 16 bytes can be written in more than one way: compared by value.
        val id = encode(decode(nonce)!!)
        if (id in seen) return Accepted("REPLAY")
        val given = decode(mac) ?: return Accepted("BAD_MAC")
        if (!MessageDigest.isEqual(given, hmac(k, request(nonce, at, request)))) return Accepted("BAD_MAC")
        if (seen.size >= MAX_SEEN) seen.values.removeAll { it < time - WINDOW }
        if (seen.size >= MAX_SEEN) return Accepted("BUSY")
        seen[id] = at
        return Accepted(null) { response -> encode(hmac(k, answer(nonce, response))) }
    }

    class Accepted(val error: String?, val sign: (String) -> String = { error("refused") })

    /** The MAC of [response] to the request that carried [nonce]. */
    @Synchronized fun sign(nonce: String, response: String): String =
        encode(hmac(key ?: error("no session"), answer(nonce, response)))

    companion object {
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 16
        const val WINDOW = 60_000L
        /** Requests remembered at once: far more than a person's use makes in the two minutes one can stay fresh. */
        const val MAX_SEEN = 4096

        fun request(nonce: String, at: Long, request: String) = "v2\n$nonce\n$at\n$request"
        fun answer(nonce: String, response: String) = "v2r\n$nonce\n$response"
        fun hmac(key: ByteArray, text: String): ByteArray =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(text.toByteArray())
        fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        fun decode(text: String?): ByteArray? = text?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
    }
}
