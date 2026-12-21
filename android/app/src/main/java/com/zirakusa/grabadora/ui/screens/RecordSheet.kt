package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.RecStatus
import com.zirakusa.grabadora.Session
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.theme.RecColors

/** What the recording panel can ask: the same in the app, over the lock screen and for another app. */
class PanelActions(val pause: () -> Unit, val resume: () -> Unit, val mark: () -> Unit, val done: () -> Unit, val discard: () -> Unit)

fun AppActions.panel() = PanelActions(pause, resume, mark, done, discard)

/**
 * The sheet while recording, grown out of the record capsule: «Grabando» with ✕ (asks before discarding), the name,
 * the live waveform with its ruler and red playhead, «00:00:01», «Grabando» or «En pausa», and Marcar · pause · Guardar.
 */
@Composable fun RecordSheet(actions: AppActions) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
        .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f).clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(RecColors.Sheet)
            .navigationBarsPadding().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RecordPanel(actions.panel())
        }
    }
}

/** The panel's content (inside a column that gives it room). */
@Composable fun ColumnScope.RecordPanel(actions: PanelActions, title: String = stringResource(R.string.state_recording)) {
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val recording = Session.status == RecStatus.RECORDING
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(start = 8.dp), color = RecColors.Muted, fontSize = 15.sp)
        RoundButton(Icons.Outlined.Close, stringResource(R.string.discard), color = Color.Transparent) { askDiscard = true }
    }
    Text(Session.name, Modifier.padding(horizontal = 24.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val marks = Session.markers.size
    Text(if (marks == 0) stringResource(R.string.mark_hint) else pluralStringResource(R.plurals.markers, marks, marks),
        Modifier.padding(top = 4.dp), color = RecColors.Muted, fontSize = 14.sp)
    LiveWave(Session.levels, Session.elapsed, Session.markers, Modifier.fillMaxWidth().weight(1f).padding(vertical = 24.dp))
    Text(Clock.timer(Session.elapsed), fontSize = 52.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.SansSerif, textAlign = TextAlign.Center)
    val state = when {
        recording -> stringResource(R.string.state_recording)
        Session.pausedByFocus -> stringResource(R.string.state_paused_focus)
        else -> stringResource(R.string.state_paused)
    }
    Text(state, Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp), color = if (recording) RecColors.Record else RecColors.Muted, fontSize = 17.sp,
        textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp).padding(top = 24.dp).height(96.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Outlined.Flag, stringResource(R.string.mark), size = 60.dp, onClick = actions.mark)
        RecordButton(if (recording) Icons.Outlined.Pause else Icons.Outlined.Mic, stringResource(if (recording) R.string.pause else R.string.resume),
            size = 92.dp, onClick = if (recording) actions.pause else actions.resume)
        RoundButton(Icons.Outlined.Check, stringResource(R.string.save), size = 60.dp, onClick = actions.done)
    }
    if (askDiscard) Sheet(stringResource(R.string.discard_title), { askDiscard = false }, stringResource(R.string.discard), RecColors.Danger,
        onAction = { askDiscard = false; actions.discard() }) {
        Text(stringResource(R.string.discard_text), color = RecColors.Muted, fontSize = 15.sp)
    }
}

/** A full-screen column for the panel outside the app (lock screen, another app). */
@Composable fun PanelPage(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().background(RecColors.Sheet).padding(vertical = 16.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally, content = content)
