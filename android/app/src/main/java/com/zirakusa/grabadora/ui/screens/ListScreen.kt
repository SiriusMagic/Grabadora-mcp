package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.Session
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.Notice
import com.zirakusa.grabadora.ui.Page
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecColors
import com.zirakusa.familia.ui.FamiliaErrorState
import com.zirakusa.familia.ui.FamiliaSkeletonList

/**
 * «Grabadora»: one main screen. A collapsing title with Buscar and Ajustes, the source tabs (hidden with only one), the
 * recordings (a tap shows the mini-player, a second tap the player; swipe for Renombrar/Eliminar; long press to
 * select, with the bottom bar) and the record capsule, centred and floating, that grows into the recording panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ListScreen(state: RecState, actions: AppActions, onOpen: (Recording) -> Unit) {
    val shown = state.shown
    val collapse = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Box(Modifier.fillMaxSize().background(RecColors.Background)) {
        Column(Modifier.fillMaxSize().then(if (state.selection.on || state.searching) Modifier.statusBarsPadding() else Modifier)) {
            when {
                state.selection.on -> SelectionHeader(state)
                state.searching -> SearchBar(state)
                else -> LargeTopAppBar(title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Medium) },
                    actions = {
                        IconButton({ state.searching = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
                        IconButton({ state.page = Page.SETTINGS }) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                    }, scrollBehavior = collapse,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = RecColors.Background, scrolledContainerColor = RecColors.Background,
                        titleContentColor = RecColors.Text, actionIconContentColor = RecColors.Text))
            }
            if (!state.searching && state.tabs.size > 1) SourceTabs(state)
            if (state.searching && state.query.isBlank() && state.history.isNotEmpty()) SearchHistoryChips(state)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.loadFailed) FamiliaErrorState(actions.leave, title = stringResource(R.string.load_failed_title),
                    message = stringResource(R.string.load_failed_text), icon = Icons.Outlined.MicOff, onRetry = actions.reload)
                else if (!state.loaded) FamiliaSkeletonList(Modifier.padding(top = 4.dp), rows = 5, avatar = 0.dp)
                else if (shown.isEmpty()) Empty(state.recordings.isEmpty())
                else LazyColumn(Modifier.fillMaxSize().nestedScroll(collapse.nestedScrollConnection),
                    contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, if (state.selection.on) 16.dp else 112.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { r -> RecordingRow(r, state, actions, onOpen) }
                }
            }
            if (state.selection.on) SelectionBar(state, actions)
        }
        if (!state.selection.on) NoticeLine(state, Modifier.align(Alignment.BottomCenter))
        if (!state.selection.on && !Session.active && !state.ready) RecordCapsule(Modifier.align(Alignment.BottomCenter)) { state.door = StartDoor.APP; actions.record() }
        ActionDialogs(state, actions)
    }
}

/** The one floating button: a red capsule, centred above the gesture bar; it grows into the recording panel. */
@Composable fun RecordCapsule(modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.record)
    Row(modifier.navigationBarsPadding().padding(bottom = 20.dp).height(64.dp).clip(CircleShape).background(RecColors.Record)
        .semantics(mergeDescendants = true) { contentDescription = label }
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(start = 18.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White))
        }
        Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

/** «Sin grabaciones»: a microphone in soft circles (or «Sin resultados» while searching). */
@Composable private fun Empty(none: Boolean) = Column(Modifier.fillMaxSize().padding(bottom = 80.dp), verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(168.dp).clip(CircleShape).background(RecColors.Record.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(116.dp).clip(CircleShape).background(RecColors.Record.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(if (none) Icons.Outlined.Mic else Icons.Outlined.Search, null, Modifier.size(56.dp), tint = RecColors.Record)
        }
    }
    Text(stringResource(if (none) R.string.empty else R.string.no_results), Modifier.padding(top = 24.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium)
    Text(stringResource(if (none) R.string.empty_hint else R.string.no_results_hint), Modifier.padding(top = 6.dp, start = 40.dp, end = 40.dp),
        color = RecColors.Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
}

/**
 * What went wrong or cut in (no microphone, a failed recording, a call that saved it, no playing in a call…), above
 * the record capsule, until closed with ✕ or the next try.
 */
@Composable private fun NoticeLine(state: RecState, modifier: Modifier) {
    val text = Session.refused?.let { blockedText(it) } ?: Session.interruption?.let { interruptionText(it) } ?: when (state.notice) {
        Notice.MIC_DENIED -> R.string.mic_denied
        Notice.RECORD_FAILED -> R.string.record_failed
        Notice.PLAY_IN_CALL -> R.string.play_in_call
        null -> return
    }
    val close = { if (Session.refused != null) Session.refused = null else if (Session.interruption != null) Session.interruption = null else state.notice = null }
    Row(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 96.dp).clip(RoundedCornerShape(16.dp))
        .background(RecColors.Card).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = RecColors.Danger)
        Text(stringResource(text), Modifier.weight(1f), color = RecColors.Text, fontSize = 14.sp)
        RoundButton(Icons.Outlined.Close, stringResource(R.string.close), color = Color.Transparent, onClick = close)
    }
}
