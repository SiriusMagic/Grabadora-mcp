package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Subject
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.TranscriptReason
import com.zirakusa.grabadora.data.TranscriptStatus
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.RecColors

/**
 * «Transcripción» in the player: ask Arka for the text, see how far it got, then read it, copy it, send it to Notas, or
 * send it and delete the recording («Borrar y enviar a Notas», asked first).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun TranscriptCard(r: Recording, state: RecState, actions: AppActions, modifier: Modifier = Modifier) {
    val t = state.transcript(r.id)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(RecColors.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.transcript_title), color = RecColors.Text, fontSize = 17.sp)
        when (t.status) {
            TranscriptStatus.DONE -> {
                Text(t.text.ifBlank { stringResource(R.string.transcript_empty) }, Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    color = RecColors.Text, fontSize = 15.sp, lineHeight = 22.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action(Icons.Outlined.ContentCopy, stringResource(R.string.transcript_copy)) { actions.copy(t.text) }
                    Action(Icons.AutoMirrored.Outlined.NoteAdd, stringResource(R.string.transcript_to_notes)) { actions.toNotes(r, false) }
                    Action(Icons.Outlined.DeleteSweep, stringResource(R.string.transcript_delete_to_notes)) { state.askDeleteToNotes = true }
                }
            }
            TranscriptStatus.WAITING, TranscriptStatus.WORKING -> {
                // Arka answers at once with 0 %: it is loading the voice model and writing the first block (that can
                // take a while with a big model), so the bar moves on its own until the first real percentage.
                val starting = t.status == TranscriptStatus.WORKING && t.progress <= 0f
                Text(when {
                    t.status == TranscriptStatus.WAITING -> stringResource(R.string.transcript_waiting)
                    starting -> stringResource(R.string.transcript_starting)
                    else -> stringResource(R.string.transcript_working, (t.progress * 100).toInt())
                }, color = RecColors.Muted, fontSize = 15.sp)
                if (t.status == TranscriptStatus.WORKING && !starting) LinearProgressIndicator({ t.progress }, Modifier.fillMaxWidth(), color = RecColors.Accent, trackColor = RecColors.Chip)
                else LinearProgressIndicator(Modifier.fillMaxWidth(), color = RecColors.Accent, trackColor = RecColors.Chip)
            }
            else -> {
                // The words scroll if they don't fit: the buttons are never pushed out of the card.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(when (t.status) {
                        TranscriptStatus.FAILED -> R.string.transcript_failed
                        TranscriptStatus.NO_MODEL -> R.string.transcript_no_model
                        TranscriptStatus.NO_ARKA -> R.string.transcript_no_arka
                        else -> R.string.transcript_hint
                    }), color = if (t.status == TranscriptStatus.NONE) RecColors.Muted else RecColors.Danger, fontSize = 14.sp)
                    t.reason?.let { why ->
                        Text(stringResource(when (why) {
                            TranscriptReason.MODEL_OPEN -> R.string.transcript_why_model
                            TranscriptReason.AUDIO_DENIED -> R.string.transcript_why_denied
                            TranscriptReason.AUDIO_UNREADABLE -> R.string.transcript_why_unreadable
                            TranscriptReason.AUDIO_UNSUPPORTED -> R.string.transcript_why_unsupported
                            TranscriptReason.WHISPER -> R.string.transcript_why_whisper
                            TranscriptReason.REFUSED -> R.string.transcript_why_refused
                            TranscriptReason.ARKA_STOPPED -> R.string.transcript_why_stopped
                            TranscriptReason.NO_ANSWER -> R.string.transcript_why_silent
                            TranscriptReason.BUSY -> R.string.transcript_why_busy
                        }), color = RecColors.Muted, fontSize = 13.sp)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (t.needsArka) Action(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.transcript_open_arka), actions.openArka)
                    Button({ actions.transcribe(r) }, colors = ButtonDefaults.buttonColors(containerColor = RecColors.Accent, contentColor = RecColors.OnAccent)) {
                        Icon(Icons.Outlined.Subject, null)
                        Text(stringResource(if (t.status == TranscriptStatus.NONE) R.string.transcript_ask else R.string.transcript_retry), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
    if (state.askDeleteToNotes) Sheet(stringResource(R.string.transcript_delete_ask_title), { state.askDeleteToNotes = false },
        stringResource(R.string.transcript_delete_to_notes), RecColors.Danger, onAction = { state.askDeleteToNotes = false; actions.toNotes(r, true) }) {
        Text(stringResource(R.string.transcript_delete_ask), color = RecColors.Muted, fontSize = 15.sp)
    }
}

@Composable private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) =
    AssistChip(onClick, { Text(label) }, leadingIcon = { Icon(icon, null, tint = RecColors.AccentText) },
        colors = AssistChipDefaults.assistChipColors(containerColor = RecColors.Chip))
