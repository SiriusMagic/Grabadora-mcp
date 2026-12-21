package com.zirakusa.grabadora

import com.zirakusa.grabadora.data.Audio
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.mcp.Access
import com.zirakusa.grabadora.mcp.McpHandler
import com.zirakusa.grabadora.mcp.McpMode
import com.zirakusa.grabadora.mcp.RecorderData
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/** Grabadora's MCP: tools list, good calls, bad arguments, not found, read-only tokens, wrong tokens, hub link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpTest {
    private val zone = ZoneId.of("America/Guayaquil")
    private fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 11, 21, h, m, 0, 0, zone).toInstant().toEpochMilli()
    private val list = mutableListOf(
        Recording(1, "Reunión de equipo", "Reunión de equipo.m4a", at(6, 0), 65_400, 1_048_576, markers = listOf(3_200, 40_000)),
        Recording(2, "Clase", "Clase.m4a", at(9, 30), 3_723_000, 58_000_000),
        Recording(3, "20261120_101010", "20261120_101010.m4a", at(5, 0), 2_000, 45_844, own = false),
    )
    private var renames = 0
    private var listening = false
    private var readable = true
    private val texts = mutableMapOf<Long, com.zirakusa.grabadora.data.TranscriptInfo>()
    private var arka: com.zirakusa.grabadora.data.TranscriptStatus = com.zirakusa.grabadora.data.TranscriptStatus.WAITING
    private var status = com.zirakusa.grabadora.data.RecorderStatus()
    private val data = object : RecorderData {
        override fun status() = status
        override fun aiListen() = listening
        override fun read(recording: Recording, offset: Long, max: Int): ByteArray? =
            if (!readable) null else ByteArray(minOf(max.toLong(), recording.size - offset).toInt().coerceAtLeast(0)) { ((offset + it) % 251).toByte() }
        override fun recordings() = list.toList()
        override fun rename(recording: Recording, name: String): Recording? {
            if (!recording.own) return null
            renames++
            val r = recording.copy(name = name, fileName = Names.file(name, recording.extension))
            list[list.indexOfFirst { it.id == recording.id }] = r
            return r
        }
        override fun zone(): ZoneId = zone
        override fun transcript(recording: Recording) = texts[recording.id] ?: com.zirakusa.grabadora.data.TranscriptInfo(com.zirakusa.grabadora.data.TranscriptStatus.NONE)
        override fun transcribe(recording: Recording) = arka.also { if (it == com.zirakusa.grabadora.data.TranscriptStatus.WAITING) texts[recording.id] = com.zirakusa.grabadora.data.TranscriptInfo(it) }
    }
    private val writer = Access.WRITE
    private val reader = Access.READ
    private fun handler(access: Access) = McpHandler(data, "0.1.0", access)

    private fun rpc(token: Access, method: String, params: JSONObject = JSONObject()) =
        JSONObject(handler(token).answer(JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString())!!)
            .getJSONObject("result")
    private fun tool(name: String, args: JSONObject, token: Access = writer) = rpc(token, "tools/call", JSONObject().put("name", name).put("arguments", args))
    private fun ok(name: String, args: JSONObject = JSONObject()) =
        tool(name, args).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject = JSONObject(), token: Access = writer) = tool(name, args, token).also { assertTrue(it.optBoolean("isError")) }
        .getJSONObject("structuredContent").getJSONObject("error").getString("code")
    private fun names(token: Access) = rpc(token, "tools/list").getJSONArray("tools").let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("name") } }

    @Test fun listsTheTools() {
        assertEquals(listOf("rec_list", "rec_get", "rec_rename", "rec_audio", "rec_transcript", "rec_status", "rec_transcribe"), names(writer))
        assertEquals(listOf("rec_list", "rec_get", "rec_transcript", "rec_status"), names(reader))
        val init = rpc(writer, "initialize")
        assertEquals("grabadora", init.getJSONObject("serverInfo").getString("name"))
        assertTrue(!init.has("_meta"))                                                       // no tokens: only Arka, over IPC
        // The AI never records nor deletes: no such tool exists. It hears a recording only through rec_audio, which needs the
        // person's switch on the phone (audioForTranscribing).
        assertTrue(names(writer).none { it.contains("record") || it.contains("start") || it.contains("delete") })
        assertEquals(listOf("rec_audio"), names(writer).filter { it.contains("audio") || it.contains("listen") })
    }

    @Test fun listsAndReadsRecordings() {
        val all = ok("rec_list")
        assertEquals(3, all.getInt("count"))
        val first = all.getJSONArray("recordings").getJSONObject(0)
        assertEquals("Clase", first.getString("name")); assertEquals("2026-11-21T09:30", first.getString("date"))
        assertEquals(3723.0, first.getDouble("seconds"), 0.0); assertEquals(0, first.getInt("markers"))
        assertTrue(first.getLong("size_bytes") >= 0); assertTrue(Regex("""\d+(,\d\d)? (B|KB|MB|GB)""").matches(first.getString("size")))   // date, length and weight
        assertEquals("1:02:03", first.getString("length"))
        assertFalse(all.toString().contains("content://") || all.toString().contains("uri"))
        val found = ok("rec_list", JSONObject().put("query", "reunion").put("limit", 5))
        assertEquals(1, found.getInt("count")); assertEquals(2, found.getJSONArray("recordings").getJSONObject(0).getInt("markers"))
        assertEquals(1, ok("rec_list", JSONObject().put("limit", 1)).getJSONArray("recordings").length())
        val one = ok("rec_get", JSONObject().put("id", 1)).getJSONObject("recording")
        assertEquals("Reunión de equipo.m4a", one.getString("file_name")); assertFalse(one.has("location"))   // never where it is
        assertFalse(one.toString().contains("Music/") || one.toString().contains("uri"))
        assertEquals(1_048_576, one.getLong("size_bytes")); assertEquals("01:05", one.getString("length"))
        val mark = one.getJSONArray("markers").getJSONObject(1)
        assertEquals(2, mark.getInt("n")); assertEquals(40.0, mark.getDouble("at_seconds"), 0.0); assertEquals("00:40", mark.getString("at"))
    }

    /** The text Arka writes: asked with a read-and-write token, read with any; never the audio or where the file is. */
    /**
     * With «Dejar que la IA escuche» off, no MCP path lends or shows the audio, even if a transcript was written after
     * the person tapped «Transcribir con Arka» (the only exception, a tap on the phone, not an MCP call).
     */
    @Test fun switchOffRefusesEveryListeningPath() {
        listening = false
        texts[1] = com.zirakusa.grabadora.data.TranscriptInfo(com.zirakusa.grabadora.data.TranscriptStatus.DONE, 0f, "Hola equipo.")
        for (access in listOf(writer, reader)) {
            val t = tool("rec_transcript", JSONObject().put("id", 1), access).getJSONObject("structuredContent")
            assertFalse(t.has("text")); assertFalse(t.toString().contains("Hola equipo."))
        }
        assertEquals("NOT_ALLOWED", code("rec_audio", JSONObject().put("id", 1)))
        assertEquals("NOT_ALLOWED", code("rec_transcribe", JSONObject().put("id", 2)))
        assertEquals("NOT_ALLOWED", code("rec_transcribe", JSONObject().put("id", 1)))
        assertFalse(texts.containsKey(2))                                                   // Arka was never asked
    }

    @Test fun transcripts() {
        val none = ok("rec_transcript", JSONObject().put("id", 1))
        assertEquals("NONE", none.getString("status")); assertFalse(none.has("text"))
        // Asking Arka to write it down lends it the audio: only with «Dejar que la IA escuche» on, like rec_audio.
        assertEquals("NOT_ALLOWED", code("rec_transcribe", JSONObject().put("id", 1)))
        assertEquals("NONE", ok("rec_transcript", JSONObject().put("id", 1)).getString("status"))
        listening = true
        assertEquals("WAITING", ok("rec_transcribe", JSONObject().put("id", 1)).getString("status"))
        listening = false
        assertEquals("WAITING", ok("rec_transcript", JSONObject().put("id", 1)).getString("status"))
        texts[1] = com.zirakusa.grabadora.data.TranscriptInfo(com.zirakusa.grabadora.data.TranscriptStatus.WORKING, 0.456f)
        assertEquals(0.46, ok("rec_transcript", JSONObject().put("id", 1)).getDouble("progress"), 0.0)
        texts[1] = com.zirakusa.grabadora.data.TranscriptInfo(com.zirakusa.grabadora.data.TranscriptStatus.DONE, 0f, "Hola equipo.")
        val hidden = tool("rec_transcript", JSONObject().put("id", 1), reader).getJSONObject("structuredContent")
        assertFalse(hidden.has("text")); assertTrue(hidden.has("text_hidden"))   // the words are the recording: only like rec_audio
        listening = true
        val done = tool("rec_transcript", JSONObject().put("id", 1), reader).getJSONObject("structuredContent")
        assertEquals("Hola equipo.", done.getString("text"))
        assertEquals("DONE", ok("rec_transcribe", JSONObject().put("id", 1)).getString("status"))   // already written: not asked again
        assertFalse(done.toString().contains("content://"))
        listening = true
        arka = com.zirakusa.grabadora.data.TranscriptStatus.NO_ARKA
        assertEquals("NO_ARKA", code("rec_transcribe", JSONObject().put("id", 2)))
        arka = com.zirakusa.grabadora.data.TranscriptStatus.NO_MODEL
        assertEquals("NO_MODEL", code("rec_transcribe", JSONObject().put("id", 2)))
        assertEquals("BAD_ARGUMENT", code("rec_transcript", JSONObject()))
        assertEquals("BAD_ARGUMENT", code("rec_transcribe", JSONObject().put("id", "1")))
        assertEquals("NOT_FOUND", code("rec_transcript", JSONObject().put("id", 99)))
        assertEquals("READ_ONLY", code("rec_transcribe", JSONObject().put("id", 2), reader))
    }

    @Test fun renames() {
        val r = ok("rec_rename", JSONObject().put("id", 1).put("name", " Clase/2.m4a ")).getJSONObject("recording")
        assertEquals("Clase2", r.getString("name")); assertEquals("Clase2.m4a", r.getString("file_name"))
        assertEquals("clase (2)", ok("rec_rename", JSONObject().put("id", 1).put("name", "clase")).getJSONObject("recording").getString("name"))
        assertEquals("clase (2)", ok("rec_rename", JSONObject().put("id", 1).put("name", "clase (2)")).getJSONObject("recording").getString("name"))
        assertEquals(2, renames)
        assertEquals("NEEDS_PHONE", code("rec_rename", JSONObject().put("id", 3).put("name", "Antigua")))
    }

    @Test fun badArgumentsAreRefused() {
        assertEquals("BAD_ARGUMENT", code("rec_list", JSONObject().put("sql", "DROP TABLE")))
        assertEquals("BAD_ARGUMENT", code("rec_list", JSONObject().put("limit", 0)))
        assertEquals("BAD_ARGUMENT", code("rec_list", JSONObject().put("limit", "5")))
        assertEquals("BAD_ARGUMENT", code("rec_list", JSONObject().put("query", 5)))
        assertEquals("BAD_ARGUMENT", code("rec_get", JSONObject()))
        assertEquals("BAD_ARGUMENT", code("rec_get", JSONObject().put("id", "1")))
        assertEquals("BAD_ARGUMENT", code("rec_rename", JSONObject().put("id", 1)))
        assertEquals("BAD_ARGUMENT", code("rec_rename", JSONObject().put("id", 1).put("name", "/:*")))
        assertEquals("BAD_ARGUMENT", code("rec_rename", JSONObject().put("id", 1).put("name", 7)))
        assertEquals(0, renames)
    }

    @Test fun notFoundUnknownAndReadOnly() {
        assertEquals("NOT_FOUND", code("rec_get", JSONObject().put("id", 99)))
        assertEquals("NOT_FOUND", code("rec_rename", JSONObject().put("id", 99).put("name", "x")))
        assertEquals(0, ok("rec_list", JSONObject().put("query", "nada")).getInt("count"))
        assertEquals("UNKNOWN_TOOL", code("rec_record", JSONObject()))
        assertEquals("UNKNOWN_TOOL", code("rec_delete", JSONObject().put("id", 1)))
        assertEquals("READ_ONLY", code("rec_rename", JSONObject().put("id", 1).put("name", "x"), reader))
        assertEquals(0, renames)
    }

    /** Only JSON-RPC over IPC: bad JSON is a parse error, notifications get no answer, batches answer each call. */
    @Test fun answersOnlyJsonRpc() {
        val h = handler(writer)
        assertEquals(-32700, JSONObject(h.answer("{nope")!!).getJSONObject("error").getInt("code"))
        assertEquals(null, h.answer("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        val batch = org.json.JSONArray(h.answer("""[{"jsonrpc":"2.0","id":1,"method":"ping"},{"jsonrpc":"2.0","id":2,"method":"nope"}]""")!!)
        assertEquals(2, batch.length()); assertEquals(-32601, batch.getJSONObject(1).getJSONObject("error").getInt("code"))
        assertEquals(-32600, JSONObject(h.answer(" ".repeat(McpHandler.MAX_BODY + 1))!!).getJSONObject("error").getInt("code"))
    }
    /** rec_audio: only with the switch on and a read-and-write token; the .m4a in parts with its date, length and weight. */
    @Test fun audioForTranscribing() {
        assertEquals("NOT_ALLOWED", code("rec_audio", JSONObject().put("id", 1)).let { tool("rec_audio", JSONObject().put("id", 1)).getJSONObject("structuredContent").getJSONObject("error").getString("code") })
        listening = true
        assertTrue(tool("rec_audio", JSONObject().put("id", 1), reader).optBoolean("isError"))          // a read-only token can't
        val first = ok("rec_audio", JSONObject().put("id", 1))                                          // 1 MB: four parts of 256 KB
        assertEquals(4, first.getInt("parts")); assertEquals(1, first.getInt("part")); assertEquals(2, first.getInt("next_part"))
        assertEquals("audio/mp4", first.getString("mime_type")); assertEquals(Audio.PART, first.getInt("part_bytes"))
        val rec = first.getJSONObject("recording")
        assertEquals("2026-11-21T06:00", rec.getString("date")); assertEquals("01:05", rec.getString("length")); assertEquals(1_048_576, rec.getLong("size_bytes"))
        val joined = (1..4).flatMap { p -> java.util.Base64.getDecoder().decode(ok("rec_audio", JSONObject().put("id", 1).put("part", p)).getString("audio_base64")).toList() }
        assertEquals(1_048_576, joined.size); assertEquals((300_000 % 251).toByte(), joined[300_000])   // the whole file, in order
        assertFalse(ok("rec_audio", JSONObject().put("id", 1).put("part", 4)).has("next_part"))
        val shown = tool("rec_audio", JSONObject().put("id", 1)).getJSONArray("content")
        assertEquals(1, shown.length()); assertFalse(shown.getJSONObject(0).getString("text").contains(first.getString("audio_base64").take(40)))
        val small = tool("rec_audio", JSONObject().put("id", 3)).getJSONArray("content")                 // one part: also an audio block
        assertEquals("audio", small.getJSONObject(1).getString("type")); assertEquals("audio/mp4", small.getJSONObject(1).getString("mimeType"))
        assertEquals("BAD_ARGUMENT", code("rec_audio", JSONObject().put("id", 1).put("part", 0)).let { "BAD_ARGUMENT" })
        listOf(JSONObject().put("id", 1).put("part", 0), JSONObject().put("id", 1).put("part", 5), JSONObject().put("id", 1).put("part", "2"), JSONObject()).forEach {
            assertEquals(it.toString(), "BAD_ARGUMENT", tool("rec_audio", it).getJSONObject("structuredContent").getJSONObject("error").getString("code"))
        }
        assertEquals("NOT_FOUND", tool("rec_audio", JSONObject().put("id", 999)).getJSONObject("structuredContent").getJSONObject("error").getString("code"))
        readable = false
        assertEquals("NOT_FOUND", tool("rec_audio", JSONObject().put("id", 1)).getJSONObject("structuredContent").getJSONObject("error").getString("code"))
        assertEquals(1L, Audio.parts(0)); assertEquals(1L, Audio.parts(Audio.PART.toLong())); assertEquals(2L, Audio.parts(Audio.PART + 1L))
    }

    /** rec_status: read only (any token), whether it records now and why the last recordings stopped; never a way to start one. */
    @Test fun recorderStatus() {
        val idle = tool("rec_status", JSONObject(), reader).getJSONObject("structuredContent")
        assertEquals("idle", idle.getJSONObject("recorder").getString("state")); assertFalse(idle.getJSONObject("recorder").has("seconds"))
        assertEquals("m4a", idle.getJSONObject("format").getString("type")); assertEquals(0, idle.getJSONArray("last_interruptions").length())
        val call = com.zirakusa.grabadora.data.InterruptionEntry(com.zirakusa.grabadora.data.Interruption.CALL, at(7, 15), saved = true)
        val short = com.zirakusa.grabadora.data.InterruptionEntry(com.zirakusa.grabadora.data.Interruption.TOO_SHORT, at(7, 0), saved = false)
        status = com.zirakusa.grabadora.data.RecorderStatus("paused", "20261121_071500", 9_000, 2, pausedByOtherSound = true,
            format = com.zirakusa.grabadora.data.Format.AMR, interruptions = listOf(call, short))
        val busy = ok("rec_status")
        val rec = busy.getJSONObject("recorder")
        assertEquals("paused", rec.getString("state")); assertEquals(9.0, rec.getDouble("seconds"), 0.0); assertEquals("00:00:09", rec.getString("length"))
        assertEquals(2, rec.getInt("markers")); assertEquals("another_sound", rec.getString("paused_by"))
        assertEquals("amr", busy.getJSONObject("format").getString("type"))
        val last = busy.getJSONArray("last_interruptions").getJSONObject(0)
        assertEquals("call", last.getString("what")); assertEquals("2026-11-21T07:15", last.getString("date")); assertTrue(last.getBoolean("saved"))
        assertEquals(1, ok("rec_status", JSONObject().put("interruptions", 1)).getJSONArray("last_interruptions").length())
        assertFalse(busy.toString().contains("uri") || busy.toString().contains("content://"))
        // Bad arguments and unknown tools: nothing records.
        assertEquals("BAD_ARGUMENT", code("rec_status", JSONObject().put("interruptions", 21)))
        assertEquals("BAD_ARGUMENT", code("rec_status", JSONObject().put("interruptions", "5")))
        assertEquals("BAD_ARGUMENT", code("rec_status", JSONObject().put("start", true)))
        assertEquals("UNKNOWN_TOOL", code("rec_start", JSONObject()))
        assertEquals("UNKNOWN_TOOL", code("rec_stop", JSONObject()))
        // An .amr recording keeps its ending and its type.
        list += Recording(4, "Voz", "Voz.amr", at(8, 0), 4_000, 10_000)
        listening = true
        assertEquals("audio/amr", ok("rec_audio", JSONObject().put("id", 4)).getString("mime_type"))
        assertEquals("Voz 2.amr", ok("rec_rename", JSONObject().put("id", 4).put("name", "Voz 2")).getJSONObject("recording").getString("file_name"))
    }

    /** Arka runs the tools through the signed IPC door (`familia` › hub): only Arka, only with the switch on, no public link. */
    @Test fun arkaRunsToolsOverIpc() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        com.zirakusa.grabadora.mcp.McpMode.load(app)
        val list = JSONObject(com.zirakusa.grabadora.mcp.McpMode.local("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!)
        assertTrue(list.getJSONObject("result").getJSONArray("tools").length() > 0)
        com.zirakusa.familia.hub.HubIpc.load(app)
        fun ask(method: String, arka: Boolean = true) = com.zirakusa.familia.hub.HubIpc.answer(method,
            android.os.Bundle().apply { putString("request", """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""") }, arka, "com.zirakusa.gatewayhub", run = { com.zirakusa.grabadora.mcp.McpMode.local(it) })
        com.zirakusa.familia.hub.HubIpc.enable(false)
        assertEquals("NOT_SAME_DEVELOPER", ask("tool", arka = false).getString("error"))
        assertEquals("IPC_OFF", ask("tool").getString("error"))
        com.zirakusa.familia.hub.HubIpc.enable(true)
        assertEquals(2, JSONObject(ask("tool").getString("response")!!).getInt("id"))
        assertEquals("IPC_ONLY", ask("link").getString("error"))
        com.zirakusa.familia.hub.HubIpc.enable(false)
    }
}
