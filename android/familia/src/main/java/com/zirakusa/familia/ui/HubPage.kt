package com.zirakusa.familia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.Familia
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.hub.HubLog
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/** «Conexión IPC con Gateway Hub»: the one switch, the channel's locks, «Ir al Hub» and the last calls. */
@Composable internal fun HubPage() {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    val context = LocalContext.current
    Text(stringResource(R.string.familia_hub_intro, app.name), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 15.sp)
    FamiliaGroup {
        FamiliaSwitch(stringResource(R.string.familia_hub), stringResource(if (HubIpc.enabled) R.string.familia_hub_on else R.string.familia_hub_off, app.name),
            HubIpc.enabled, HubIpc::enable)
        Line()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(22.dp), tint = c.accentText)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(stringResource(R.string.familia_hub_secure), fontSize = 16.sp, color = c.text)
                Text(stringResource(R.string.familia_hub_secure_hint), fontSize = 13.sp, color = c.muted)
            }
        }
        Button({ Familia.openArka(context) }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) { Text(stringResource(R.string.familia_hub_go)) }
    }
    FamiliaCaption(stringResource(R.string.familia_hub_activity))
    val log = remember(HubIpc.enabled) { recent() }
    FamiliaGroup {
        if (log.isEmpty()) Text(stringResource(R.string.familia_hub_none), Modifier.padding(20.dp), color = c.muted, fontSize = 14.sp)
        log.forEachIndexed { i, e ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(e.what.ifBlank { "—" }, fontSize = 15.sp, color = c.text)
                    Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.at)), fontSize = 12.sp, color = c.muted)
                }
                Text(if (e.status == 200) "${e.ms} ms" else stringResource(R.string.familia_hub_denied), fontSize = 13.sp,
                    color = if (e.status == 200) c.muted else c.danger)
            }
        }
    }
}

private class LogLine(val at: Long, val what: String, val status: Int, val ms: Long)

private fun recent(): List<LogLine> = runCatching {
    val log = JSONObject(HubLog.json()).getJSONArray("log")
    (0 until minOf(log.length(), 8)).map { log.getJSONObject(it) }.map { LogLine(it.optLong("at"), it.optString("what"), it.optInt("status"), it.optLong("ms")) }
}.getOrDefault(emptyList())
