package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ui.GuardTouches
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecColors
import java.time.ZoneId

/** What the AI asked, whole: every recording and the name it will really get. Only a tap here does it. */
@Composable fun AskDialog(state: RecState, actions: AppActions) {
    val asked = state.asks.shown ?: return
    val n = asked.recordings.size
    val rename = asked.ask.kind == AskKind.RENAME
    Sheet(if (rename) stringResource(R.string.ask_rename_title) else pluralStringResource(R.plurals.ask_transcribe_title, n, n), state.asks::close,
        stringResource(R.string.ask_confirm), refuse = stringResource(R.string.ask_no), onRefuse = { actions.answer(asked, false) }, onAction = { actions.answer(asked, true) }) {
        GuardTouches()
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            asked.recordings.forEach { Take(it, state.zone) }
            if (rename) {
                val r = asked.recordings.single()
                Text(stringResource(R.string.ask_new_name, Names.file(asked.name, r.extension)), fontSize = 17.sp)
                if (asked.name != asked.ask.newName) Text(stringResource(R.string.ask_clash, asked.ask.newName), color = RecColors.Muted, fontSize = 14.sp)
            } else Text(stringResource(R.string.ask_transcribe_text), color = RecColors.Muted, fontSize = 14.sp)
        }
    }
}

/** «Se grabaron 2 s desde el widget»: kept until the person says so here. */
@Composable fun ShortTakeDialog(state: RecState, actions: AppActions) {
    val r = state.shortTake ?: return
    val answer = { keep: Boolean -> state.endShort(r.id); actions.shortTake(r, keep) }
    Sheet(stringResource(R.string.short_title), { answer(true) }, stringResource(R.string.discard), RecColors.Danger, refuse = stringResource(R.string.short_keep),
        onAction = { answer(false) }) {
        GuardTouches()
        Take(r, state.zone)
        Text(stringResource(R.string.short_text), color = RecColors.Muted, fontSize = 14.sp)
    }
}

/** A recording in a question: file name (anything invisible in sight), date, length and size. */
@Composable private fun ColumnScope.Take(r: Recording, zone: ZoneId) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(Names.plain(r.fileName), fontSize = 17.sp)
    Text(listOf(fullDateText(r.date, zone), Clock.duration(r.durationMs), Clock.size(r.size, locale())).joinToString(" · "), color = RecColors.Muted, fontSize = 14.sp)
}
