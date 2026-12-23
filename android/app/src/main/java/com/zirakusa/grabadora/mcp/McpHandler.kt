package com.zirakusa.grabadora.mcp

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Grabadora's MCP answers (JSON-RPC, one message or a batch). They reach only Arka, over the signed IPC door
 * ([HubLinkProvider] › `familia` hub): no server, port, relay, HTTP or token. [access] says what the caller may do
 * (Arka gets WRITE; READ keeps the rules for read-only callers tested). Bodies over 1 MiB are refused.
 */
class McpHandler(private val data: RecorderData, private val version: String, private val access: Access = Access.WRITE) {

    /** The answer to [body], or null when it needs none (notifications only). */
    fun answer(body: String): String? {
        if (body.length > MAX_BODY) return rpcError(null, -32600, "Request too large.").toString()
        return try {
            val text = body.trim()
            if (text.startsWith("[")) {
                val array = JSONArray(text)
                (0 until array.length()).mapNotNull { rpc(array.getJSONObject(it)) }.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() }
            } else rpc(JSONObject(text))?.toString()
        } catch (_: JSONException) { rpcError(null, -32700, "Invalid JSON").toString() }
    }

    private fun rpc(message: JSONObject): JSONObject? {
        val id = message.opt("id")
        if (id == null || id == JSONObject.NULL) return null // a notification: nothing to answer
        val params = message.optJSONObject("params") ?: JSONObject()
        val result = when (val method = message.optString("method")) {
            "initialize" -> JSONObject()
                .put("protocolVersion", params.optString("protocolVersion").takeIf { it in VERSIONS } ?: VERSIONS.first())
                .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                .put("serverInfo", JSONObject().put("name", "grabadora").put("title", "Grabadora").put("version", version))
                .put("instructions", "The phone's sound recorder (Grabadora). rec_list lists the recordings (name, date, length, flags; " +
                    "optional search), rec_get gives one recording's details and its flags, rec_status says whether it is recording now " +
                    "and why the last recordings stopped (calls, other apps…). rec_rename and rec_transcribe only ask: the person reads it in " +
                    "Grabadora and confirms there, so never say it is done. rec_audio only answers while the person lets the AI listen. " +
                    "The AI never records and cannot stop, share or delete: that " +
                    "is only done by the person on the phone. Codes, cards and accounts in names and transcripts come as ••••••. Errors carry a code (structuredContent.error.code).")
            "ping" -> JSONObject()
            "tools/list" -> JSONObject().put("tools", JSONArray(RecTools.available(access).map {
                JSONObject().put("name", it.name).put("description", it.description).put("inputSchema", it.schema)
                    .put("annotations", JSONObject().put("readOnlyHint", !it.write).put("destructiveHint", false))
            }))
            "tools/call" -> call(params)
            "resources/list" -> JSONObject().put("resources", JSONArray())
            "resources/templates/list" -> JSONObject().put("resourceTemplates", JSONArray())
            "prompts/list" -> JSONObject().put("prompts", JSONArray())
            else -> return rpcError(id, -32601, "Method not found: $method")
        }
        return JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
    }

    private fun call(params: JSONObject): JSONObject = try {
        val out = RecTools.call(params.optString("name"), params.optJSONObject("arguments") ?: JSONObject(), access, data)
        JSONObject().put("content", content(out)).put("structuredContent", out)
    } catch (failure: ToolFailure) {
        val error = JSONObject().put("error", JSONObject().put("code", failure.code).put("message", failure.message))
        JSONObject().put("isError", true).put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "${failure.code}: ${failure.message}")))
            .put("structuredContent", error)
    }

    /**
     * What a client shows: the answer as text, except rec_audio's base64 (it is only in structuredContent, so it isn't sent
     * twice). A recording that fits in one part also goes as an MCP audio block, for models that listen directly.
     */
    private fun content(out: JSONObject): JSONArray {
        val audio = out.optString("audio_base64").takeIf { out.has("audio_base64") } ?: return JSONArray().put(text(out.toString()))
        val shown = JSONObject(out.toString()).apply { remove("audio_base64") }.put("audio_base64", "(in structuredContent)")
        return JSONArray().put(text(shown.toString())).apply {
            if (out.optLong("parts") == 1L) put(JSONObject().put("type", "audio").put("data", audio).put("mimeType", out.optString("mime_type")))
        }
    }
    private fun text(t: String) = JSONObject().put("type", "text").put("text", t)

    private fun rpcError(id: Any?, code: Int, message: String) = JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
        .put("error", JSONObject().put("code", code).put("message", message))

    companion object {
        val VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")
        const val MAX_BODY = 1 shl 20
    }
}
