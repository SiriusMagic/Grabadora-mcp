package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.data.Origin
import com.zirakusa.grabadora.data.Source
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.data.Clock
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.ui.theme.RecColors
import java.time.ZoneId

/** «Detalles»: file name, folder, size, date, length (and flags, when it has some), and who started and stopped it ([Origin]). */
@Composable fun DetailsDialog(r: Recording, zone: ZoneId, onClose: () -> Unit) {
    val l = locale()
    Sheet(stringResource(R.string.details), onClose, null) { Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Detail(stringResource(R.string.details_name), r.fileName)
        Detail(stringResource(R.string.details_location), r.location)
        Detail(stringResource(R.string.details_size), Clock.size(r.size, l))
        Detail(stringResource(R.string.details_date), fullDateText(r.date, zone))
        Detail(stringResource(R.string.details_duration), Clock.duration(r.durationMs))
        if (r.markers.isNotEmpty()) Detail(stringResource(R.string.details_markers), r.markers.joinToString("  ") { Clock.position(it) })
        val o = r.origin
        if (o != null) {
            Detail(stringResource(R.string.details_started), startText(o) + "\n" + fullDateText(o.startedAt, zone))
            if (o.stop != null) Detail(stringResource(R.string.details_stopped), stopText(o, o.stop) + "\n" + fullDateText(o.stoppedAt, zone))
        } else Detail(stringResource(R.string.details_started), stringResource(if (r.source == Source.OTHER) R.string.origin_other_recorder else R.string.origin_unknown))
    } }
}

@Composable private fun startText(o: Origin): String = when (o.start) {
    StartDoor.APP -> stringResource(R.string.origin_app)
    StartDoor.READY_PANEL -> stringResource(R.string.origin_ready)
    StartDoor.WIDGET -> stringResource(R.string.origin_widget)
    StartDoor.OTHER_APP -> if (o.app.isEmpty()) stringResource(R.string.origin_other_unknown)
        else stringResource(R.string.origin_other_app, o.label.ifEmpty { o.app }, o.app)
}

@Composable private fun stopText(o: Origin, stop: StopDoor): String = when (stop) {
    StopDoor.APP -> stringResource(R.string.stopped_app)
    StopDoor.LOCK_SCREEN -> stringResource(R.string.stopped_lock)
    StopDoor.WIDGET -> stringResource(R.string.stopped_widget)
    StopDoor.OTHER_APP -> stringResource(R.string.stopped_other_app)
    StopDoor.INTERRUPTION -> stringResource(o.why?.let(::interruptionText) ?: R.string.stopped_system)
    StopDoor.SYSTEM -> stringResource(R.string.stopped_system)
}

@Composable private fun Detail(title: String, value: String) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(title, color = RecColors.Muted, fontSize = 13.sp)
    Text(value, fontSize = 16.sp)
}
