package com.zirakusa.grabadora.mcp

import android.content.Context
import com.zirakusa.familia.hub.HubIpcProvider

/** Arka's door, `content://<applicationId>.hublink` (signature permission; `familia` › hub checks Arka, the switch and HMAC). */
class HubLinkProvider : HubIpcProvider() {
    override fun run(context: Context, request: String): String? { McpMode.load(context); return McpMode.local(request) }
}
