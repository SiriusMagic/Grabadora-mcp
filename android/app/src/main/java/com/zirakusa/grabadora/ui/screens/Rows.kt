package com.zirakusa.grabadora.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Source
import com.zirakusa.grabadora.data.Swipe
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.Dialog
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ACTIONS_WIDTH = 168.dp

/**
 * One recording. A tap shows its mini-player (one row at a time); a second tap opens the player. Swiping left shows
 * Renombrar and Eliminar (also offered to screen readers as actions); a long press starts selection mode.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun RecordingRow(r: Recording, state: RecState, actions: AppActions, onOpen: (Recording) -> Unit) {
    val picked = r.id in state.selection.ids
    val open = state.expanded == r.id && !state.selection.on
    val width = with(LocalDensity.current) { ACTIONS_WIDTH.toPx() }
    val offset = remember(r.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.swiped, state.selection.on) { if (state.swiped != r.id && offset.value != 0f) offset.animateTo(0f) }
    val renameLabel = stringResource(R.string.rename)
    val deleteLabel = stringResource(R.string.delete)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
        if (offset.value < 0f) Row(Modifier.matchParentSize().background(RecColors.Chip), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) {
            SwipeAction(Icons.Outlined.DriveFileRenameOutline, renameLabel, RecColors.Text) { state.act(r, Dialog.RENAME) }
            SwipeAction(Icons.Outlined.Delete, deleteLabel, RecColors.Danger) { state.act(r, Dialog.DELETE) }
        }
        Column(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }.fillMaxWidth()
            .background(if (picked) RecColors.Accent.copy(alpha = 0.14f) else if (open) RecColors.Sheet else RecColors.Card)
            .then(if (state.selection.on) Modifier else Modifier.pointerInput(r.id) {
                detectHorizontalDragGestures(onDragEnd = {
                    scope.launch {
                        val to = Swipe.settle(offset.value, width)
                        state.swiped = if (to < 0f) r.id else null
                        offset.animateTo(to)
                    }
                }) { _, delta -> scope.launch { offset.snapTo(Swipe.clamp(offset.value + delta, width)) } }
            })
            .semantics { if (!state.selection.on) customActions = listOf(CustomAccessibilityAction(renameLabel) { state.act(r, Dialog.RENAME); true },
                CustomAccessibilityAction(deleteLabel) { state.act(r, Dialog.DELETE); true }) }
            .combinedClickable(onLongClick = { state.longPress(r) }) {
                when (state.rowTap(r)) {
                    RecState.RowTap.PREVIEW -> actions.opened(r)
                    RecState.RowTap.OPEN -> onOpen(r)
                    RecState.RowTap.NONE -> {}
                }
            }.animateContentSize().padding(horizontal = 18.dp, vertical = 16.dp)) {
            RowSummary(r, state, picked)
            if (open) MiniPlayer(r, state, actions, onOpen)
        }
    }
}

@Composable private fun RowSummary(r: Recording, state: RecState, picked: Boolean) {
    val l = locale()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (state.selection.on) Check(picked, Modifier.padding(end = 14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(r.name, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dateText(r.date, state.zone, l), Modifier.weight(1f), color = RecColors.Muted, fontSize = 14.sp)
                if (r.markers.isNotEmpty()) {
                    Icon(Icons.Outlined.Bookmark, null, Modifier.size(14.dp), tint = RecColors.AccentText)
                    Text("${r.markers.size}", Modifier.padding(start = 2.dp, end = 10.dp), color = RecColors.AccentText, fontSize = 13.sp)
                }
                Text(Clock.duration(r.durationMs), color = RecColors.Muted, fontSize = 14.sp)
            }
        }
    }
}

/** The mini-player inside a row: the bar, the times, play/pause, share and «Abrir reproductor». */
@Composable private fun MiniPlayer(r: Recording, state: RecState, actions: AppActions, onOpen: (Recording) -> Unit) {
    val length = r.durationMs.coerceAtLeast(1)
    Slider(state.position.toFloat().coerceIn(0f, length.toFloat()), { val to = it.toLong(); state.position = to; actions.seek(to) },
        Modifier.padding(top = 8.dp), valueRange = 0f..length.toFloat(),
        colors = SliderDefaults.colors(thumbColor = RecColors.Accent, activeTrackColor = RecColors.Accent, inactiveTrackColor = RecColors.Chip))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(Clock.position(state.position) + " / " + Clock.duration(r.durationMs), Modifier.weight(1f), color = RecColors.Muted, fontSize = 14.sp)
        RoundButton(Icons.Outlined.Share, stringResource(R.string.share), color = Color.Transparent) { actions.share(listOf(r)) }
        RoundButton(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_player), color = Color.Transparent) { onOpen(r) }
        RoundButton(if (state.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, stringResource(if (state.playing) R.string.pause else R.string.play),
            size = 52.dp, color = RecColors.Accent, tint = RecColors.OnAccent, onClick = actions.togglePlay)
    }
}

@Composable private fun SwipeAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) =
    Column(Modifier.width(ACTIONS_WIDTH / 2).fillMaxHeight().clickable(onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = tint)
        Text(label, color = tint, fontSize = 12.sp)
    }

/** The round check of selection mode. */
@Composable fun Check(on: Boolean, modifier: Modifier = Modifier) =
    Box(modifier.size(24.dp).clip(CircleShape).background(if (on) RecColors.Accent else Color.Transparent)
        .border(2.dp, if (on) RecColors.Accent else RecColors.Muted, CircleShape), contentAlignment = Alignment.Center) {
        if (on) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = RecColors.OnAccent)
    }

/** The source tabs (tapped, never swiped); dimmed and still while selecting. */
@Composable fun SourceTabs(state: RecState) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(CircleShape).background(RecColors.Chip).padding(4.dp)) {
        state.tabs.forEach { tab ->
            val on = tab == state.tab
            Text(stringResource(if (tab == Source.OWN) R.string.tab_own else R.string.tab_other),
                Modifier.weight(1f).clip(CircleShape).background(if (on) RecColors.Accent else Color.Transparent)
                    .clickable(enabled = !state.selection.on) { state.tab = tab; state.expanded = null }.padding(vertical = 9.dp),
                color = if (on) RecColors.OnAccent else RecColors.Text.copy(alpha = if (state.selection.on) 0.4f else 1f), textAlign = TextAlign.Center,
                fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        }
    }

/** «Búsquedas recientes» under the empty search field: a tap searches again; «Borrar historial» forgets them. */
@Composable fun SearchHistoryChips(state: RecState) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.history_title), Modifier.weight(1f).padding(start = 4.dp), color = RecColors.Muted, fontSize = 14.sp)
        TextButton(state::forgetSearches) { Text(stringResource(R.string.history_clear), color = RecColors.AccentText) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.history.forEach { q ->
            Row(Modifier.clip(CircleShape).background(RecColors.Card).clickable { state.query = q }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.History, null, Modifier.size(16.dp), tint = RecColors.Muted)
                Text(q, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}
