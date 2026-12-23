package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ui.GuardTouches
import com.zirakusa.grabadora.Ended
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.RecorderService
import com.zirakusa.grabadora.Session
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.ui.theme.RecColors

private fun actionsOf(send: (String) -> Unit) = PanelActions(pause = { send(RecorderService.ACTION_PAUSE) }, resume = { send(RecorderService.ACTION_RESUME) },
    mark = { send(RecorderService.ACTION_MARK) }, done = { send(RecorderService.ACTION_STOP) }, discard = { send(RecorderService.ACTION_DISCARD) })

/** Over the lock screen: only the recording (or «Grabación guardada»), and «Abrir Grabadora», which asks to unlock. */
@Composable fun LockedPanel(send: (String) -> Unit, onOpenApp: () -> Unit, onClose: () -> Unit) = PanelPage {
    Column(Modifier.statusBarsPadding()) {}
    if (Session.active) RecordPanel(actionsOf(send))
    else Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(if (Session.ended == Ended.SAVED) R.string.saved else R.string.app_name), fontSize = 22.sp)
        TextButton(onClose, Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.close), color = RecColors.AccentText) }
    }
    Text(stringResource(R.string.locked_hint), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = RecColors.Muted, fontSize = 13.sp,
        textAlign = TextAlign.Center)
    TextButton(onOpenApp) { Text(stringResource(R.string.open_app), color = RecColors.AccentText) }
}

/**
 * «Grabar para otra app»: who asks ([app]), the explanation and the red button, then the same recording panel, only for the
 * request it was made for ([mine]). A tap through something painted on top doesn't count.
 */
@Composable fun ForAppPanel(busy: Boolean, limit: Long?, denied: Boolean, onRecord: () -> Unit, send: (String) -> Unit, onCancel: () -> Unit,
    app: String? = null, mine: Boolean = Session.forApp) = PanelPage {
    GuardTouches()
    Column(Modifier.statusBarsPadding()) {}
    if (Session.active && mine) RecordPanel(actionsOf(send), stringResource(R.string.for_app_title))
    else Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.for_app_title), fontSize = 24.sp)
        Text(stringResource(when { busy -> R.string.for_app_busy; denied -> R.string.mic_denied; else -> R.string.for_app_hint }),
            color = RecColors.Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
        if (app != null) Text(stringResource(R.string.for_app_who, app), fontSize = 16.sp, textAlign = TextAlign.Center)
        if (limit != null) Text(stringResource(R.string.for_app_limit, Clock.size(limit, locale())), color = RecColors.Muted, fontSize = 14.sp)
        Spacer(Modifier.padding(8.dp))
        if (!busy) RecordButton(null, stringResource(R.string.record), size = 96.dp, onClick = onRecord)
        TextButton(onCancel) { Text(stringResource(R.string.cancel), color = RecColors.Text) }
    }
}

/**
 * «Empezar a grabar» from the launcher shortcut (or any app): the panel opens ready, with the big red button focused.
 * Nothing records until the person taps it, and not through something painted on top.
 */
@Composable fun ReadyPanel(onRecord: () -> Unit, onCancel: () -> Unit) {
    GuardTouches()
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
        .clickable(onClickLabel = stringResource(R.string.cancel), onClick = onCancel), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(RecColors.Sheet)
            .clickable(enabled = false) {}.navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.shortcut_record_long), fontSize = 22.sp)
            Text(stringResource(R.string.ready_hint), color = RecColors.Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
            RecordButton(null, stringResource(R.string.record), Modifier.focusRequester(focus).focusable(), size = 110.dp, onClick = onRecord)
            TextButton(onCancel) { Text(stringResource(R.string.cancel), color = RecColors.Text) }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
