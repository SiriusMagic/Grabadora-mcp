package com.zirakusa.grabadora

import com.zirakusa.grabadora.mcp.AccessLog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The Modo MCP access history Arka shows in «Puertos y accesos»: what is written, what never is, and how long. */
@RunWith(RobolectricTestRunner::class)
class AccessLogTest {
    @Test fun recordsWhoAskedWhatAndTheAnswerButNeverTheArguments() {
        AccessLog.init(RuntimeEnvironment.getApplication()); AccessLog.clear()
        val call = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"secret_tool","arguments":{"token":"abc123"}}}"""
        assertEquals("tools/call secret_tool", AccessLog.what(call))
        assertEquals("tools/list", AccessLog.what("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""))
        assertEquals("batch", AccessLog.what("[{}]"))
        assertEquals("", AccessLog.what("no es json"))
        assertEquals("?", AccessLog.clean("<script>"))
        AccessLog.add("relay", "203.0.113.9", 401, AccessLog.what(call), at = 1000)
        AccessLog.add("phone", "com.zirakusa.gatewayhub", 200, "tools/list", at = 2000)
        val log = JSONObject(AccessLog.json()).getJSONArray("log")
        assertEquals(2, log.length())
        assertEquals("phone", log.getJSONObject(0).getString("via"))          // newest first
        val first = log.getJSONObject(1)
        assertEquals("relay", first.getString("via")); assertEquals("203.0.113.9", first.getString("from"))
        assertEquals(401, first.getInt("status")); assertEquals(1000L, first.getLong("at"))
        assertFalse(AccessLog.json().contains("abc123"))                       // arguments never written
        repeat(AccessLog.MAX + 20) { AccessLog.add("relay", "198.51.100.7", 200, "tools/list") }
        assertEquals(AccessLog.MAX, JSONObject(AccessLog.json()).getJSONArray("log").length())
        AccessLog.clear()
    }
}
