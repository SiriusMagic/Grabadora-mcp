package com.zirakusa.familia

import android.os.Bundle
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.hub.HubLog
import com.zirakusa.familia.hub.HubSession
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.SecureRandom

/** «Conexión IPC con Gateway Hub»: only Arka, the single switch, the signed session and the log. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubIpcTest {
    private val echo: (String) -> String? = { """{"jsonrpc":"2.0","id":1,"result":{}}""" }
    private val request = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"calc_add","arguments":{"numbers":[1,2]}}}"""
    private val key = HubSession.encode(ByteArray(32).also(SecureRandom()::nextBytes))

    @Before fun setUp() {
        HubIpc.load(org.robolectric.RuntimeEnvironment.getApplication())
        HubIpc.enable(false); HubLog.clear()
    }

    private fun call(method: String, extras: Bundle? = null, arka: Boolean = true) = HubIpc.answer(method, extras, arka, "com.zirakusa.gatewayhub", echo)
    private fun signed(session: HubSession, nonce: String, at: Long = System.currentTimeMillis(), body: String = request) = Bundle().apply {
        putString("request", body); putString("nonce", nonce); putLong("at", at)
        putString("mac", HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.request(nonce, at, body))))
    }
    private fun nonce() = HubSession.encode(ByteArray(16).also(SecureRandom()::nextBytes))

    @Test fun onlyArkaAndOnlyWhenOn() {
        assertEquals("NOT_SAME_DEVELOPER", call("status", arka = false).getString("error"))
        assertEquals("IPC_OFF", call("tool", Bundle().apply { putString("request", request) }).getString("error"))
        assertTrue(call("connect").getBoolean("remote")); assertTrue(HubIpc.enabled)
        assertFalse(call("disconnect").getBoolean("remote")); assertFalse(HubIpc.enabled)
        assertEquals("IPC_ONLY", call("link").getString("error"))
    }

    @Test fun signedSessionRefusesForgedStaleAndReplayed() {
        call("connect")
        // Before a session, an unsigned request still works (Arka 0.8.3 and older).
        assertNull(call("tool", Bundle().apply { putString("request", request) }).getString("error"))
        assertTrue(call("handshake", Bundle().apply { putString("key", key) }).getBoolean("ok"))
        assertEquals("BAD_NONCE", call("tool", Bundle().apply { putString("request", request) }).getString("error"))
        val n = nonce()
        val ok = call("tool", signed(HubIpc.session, n))
        assertNull(ok.getString("error"))
        val mac = HubSession.encode(HubSession.hmac(HubSession.decode(key)!!, HubSession.answer(n, ok.getString("response")!!)))
        assertEquals(mac, ok.getString("mac"))                                   // the answer is signed too
        assertEquals("REPLAY", call("tool", signed(HubIpc.session, n)).getString("error"))
        assertEquals("STALE", call("tool", signed(HubIpc.session, nonce(), at = 0)).getString("error"))
        val forged = signed(HubIpc.session, nonce()).apply { putString("request", request.replace("[1,2]", "[9,9]")) }
        assertEquals("BAD_MAC", call("tool", forged).getString("error"))
        call("disconnect"); call("connect")                                       // off forgets the session
        assertFalse(HubIpc.session.isOpen)
        assertEquals("BAD_REQUEST", call("handshake", Bundle().apply { putString("key", "corta") }).getString("error"))
    }

    @Test fun logKeepsWhatNotArguments() {
        call("connect"); call("tool", Bundle().apply { putString("request", request) }); call("status", arka = false)
        val log = JSONObject(HubLog.json()).getJSONArray("log")
        assertEquals(403, log.getJSONObject(0).getInt("status"))
        assertEquals("tools/call calc_add", log.getJSONObject(1).getString("what"))
        assertFalse(HubLog.json().contains("numbers"))
    }
}
