package com.zirakusa.familia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.Familia
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import com.zirakusa.familia.hub.HubGrant
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.hub.HubLog
import com.zirakusa.familia.hub.HubOff
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * «Conexión IPC con Gateway Hub»: the one switch, only here; how long it lasts, until when, the last use and «Apagar
 * ahora»; why it is off when it went off by itself; the channel's locks, «Ir al Hub» and the last calls.
 */
@Composable internal fun HubPage() {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    val context = LocalContext.current
    GuardTouches()
    var days by rememberSaveable { mutableIntStateOf(HubGrant.DEFAULT_DAYS) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { HubIpc.refresh(); tick++; delay(15_000) } }
    val grant = HubIpc.grant
    val on = HubIpc.enabled && grant != null
    Text(stringResource(R.string.familia_hub_intro, app.name), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 15.sp)
    FamiliaGroup {
        FamiliaSwitch(stringResource(R.string.familia_hub), stringResource(if (on) R.string.familia_hub_on else R.string.familia_hub_off, app.name),
            on) { HubIpc.enable(it, days) }
        Line()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (on) {
                Text(stringResource(R.string.familia_hub_until, date(grant.at.wall + grant.left)), fontSize = 16.sp, color = c.text)
                Text(remember(tick) { HubIpc.lastUse }.let { if (it > 0) stringResource(R.string.familia_hub_last, date(it)) else stringResource(R.string.familia_hub_last_never) },
                    fontSize = 14.sp, color = c.muted)
            } else offReason(HubIpc.why)?.let { Text(stringResource(it), fontSize = 15.sp, color = c.text) }
            Text(stringResource(R.string.familia_hub_only_you), fontSize = 13.sp, color = c.muted)
        }
        if (on) Button({ HubIpc.enable(false) }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = Color.Black)) { Text(stringResource(R.string.familia_hub_off_now)) }
    }
    FamiliaCaption(stringResource(R.string.familia_hub_how_long))
    FamiliaGroup {
        val chosen = if (on) grant.days else days
        HubGrant.DAYS.forEachIndexed { i, n ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().selectable(chosen == n, role = Role.RadioButton) { days = n; if (HubIpc.enabled) HubIpc.enable(true, n) }
                .padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(pluralStringResource(R.plurals.familia_hub_days, n, n), Modifier.weight(1f), fontSize = 17.sp, color = c.text)
                Box(Modifier.size(24.dp).border(if (chosen == n) 7.dp else 2.dp, if (chosen == n) c.accent else c.muted, CircleShape))
            }
        }
    }
    Text(stringResource(R.string.familia_hub_how_long_hint), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 13.sp)
    FamiliaGroup {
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
    val log = remember(on, tick) { recent() }
    FamiliaGroup {
        if (log.isEmpty()) Text(stringResource(R.string.familia_hub_none), Modifier.padding(20.dp), color = c.muted, fontSize = 14.sp)
        log.forEachIndexed { i, e ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(e.what.ifBlank { "—" }, fontSize = 15.sp, color = c.text)
                    Text(date(e.at), fontSize = 12.sp, color = c.muted)
                }
                Text(if (e.status == 200) "${e.ms} ms" else stringResource(R.string.familia_hub_denied), fontSize = 13.sp,
                    color = if (e.status == 200) c.muted else c.danger)
            }
        }
    }
}

private fun date(at: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))

/** What the person reads when it went off for a reason they may not know (null: they did it, or never turned it on). */
private fun offReason(why: HubOff): Int? = when (why) {
    HubOff.ARKA -> R.string.familia_hub_why_arka
    HubOff.EXPIRED -> R.string.familia_hub_why_expired
    HubOff.CLOCK -> R.string.familia_hub_why_clock
    HubOff.UPDATED -> R.string.familia_hub_why_updated
    HubOff.NEVER, HubOff.PERSON -> null
}

/** Said once over the app, wherever it is: the connection went off by itself, and why. */
@Composable internal fun HubNotice() {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    val reason = HubIpc.notice?.let(::offReason) ?: return
    AlertDialog(HubIpc::seen, confirmButton = { TextButton(HubIpc::seen) { Text(stringResource(R.string.familia_hub_notice_ok), color = c.accentText) } },
        title = { Text(stringResource(R.string.familia_hub_notice, app.name)) },
        text = { Text(stringResource(reason) + "\n\n" + stringResource(R.string.familia_hub_notice_where)) },
        containerColor = c.card, titleContentColor = c.text, textContentColor = c.text)
}

/**
 * While this is on screen its window ignores touches that arrive through another app's window drawn on top, so nobody
 * can put a false picture over a button that gives permission or sends something.
 */
@Composable fun GuardTouches() {
    val root = LocalView.current.rootView
    DisposableEffect(root) {
        val before = root.filterTouchesWhenObscured
        root.filterTouchesWhenObscured = true
        onDispose { root.filterTouchesWhenObscured = before }
    }
}

private class LogLine(val at: Long, val what: String, val status: Int, val ms: Long)

private fun recent(): List<LogLine> = runCatching {
    val log = JSONObject(HubLog.json()).getJSONArray("log")
    (0 until minOf(log.length(), 8)).map { log.getJSONObject(it) }.map { LogLine(it.optLong("at"), it.optString("what"), it.optInt("status"), it.optLong("ms")) }
}.getOrDefault(emptyList())
