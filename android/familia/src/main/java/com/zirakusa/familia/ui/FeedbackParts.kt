package com.zirakusa.familia.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Visual pieces of Stone's feedback form; the state lives in FeedbackForm. */
@Composable internal fun FeedbackHeader(kind: FeedbackKind) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
            Icon(kind.icon, null, Modifier.size(28.dp), tint = c.accentText)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(stringResource(kind.label), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(stringResource(R.string.familia_header_hint), color = c.muted, fontSize = 14.sp)
        }
    }
}

/** Three equal cards (report, suggest, opinion); the chosen one is outlined in the accent. */
@Composable internal fun FeedbackKindCards(selected: FeedbackKind, onSelect: (FeedbackKind) -> Unit) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FeedbackKind.entries.forEach { kind ->
            val active = kind == selected
            val shape = RoundedCornerShape(18.dp)
            Row(Modifier.weight(1f).heightIn(min = 60.dp).clip(shape).background(if (active) c.accent.copy(alpha = .12f) else c.card)
                .border(if (active) 2.dp else 1.dp, if (active) c.accent else c.chip, shape)
                .clickable { onSelect(kind) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(kind.icon, null, Modifier.size(22.dp), tint = if (active) c.accentText else c.muted)
                Text(stringResource(kind.label), Modifier.padding(start = 6.dp), fontSize = 13.sp, lineHeight = 16.sp, color = c.text,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 2)
            }
        }
    }
}

@Composable internal fun SectionLabel(text: Int, icon: ImageVector? = null) {
    val c = LocalFamiliaColors.current
    Row(Modifier.padding(top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp).padding(end = 6.dp), tint = c.accentText)
        Text(stringResource(text), color = c.accentText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/** Dashed «+ Agregar captura» button. */
@Composable internal fun DashedAddButton(onClick: () -> Unit) {
    val accent = LocalFamiliaColors.current.accentText
    Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).drawBehind {
        drawRoundRect(accent, cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
    }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AddCircleOutline, null, tint = accent)
        Text(stringResource(R.string.familia_add_attachment), Modifier.padding(start = 10.dp), color = accent, fontWeight = FontWeight.SemiBold)
    }
}

/** Screenshot previews with a remove button. */
@Composable internal fun AttachmentThumbnails(items: List<Uri>, remove: (Uri) -> Unit) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { uri ->
            Box(Modifier.size(width = 84.dp, height = 112.dp).clip(RoundedCornerShape(12.dp)).background(c.chip)) {
                val thumb = thumbnail(uri)
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                IconButton({ remove(uri) }, Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).background(Color(0xCC000000), CircleShape)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.familia_remove_attachment), Modifier.size(16.dp), tint = Color.White)
                }
            }
        }
    }
}

/** A small copy of the picture (about 300 px), read off the main thread. */
@Composable private fun thumbnail(uri: Uri): ImageBitmap? {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 300 && bounds.outHeight / (sample * 2) >= 300) sample *= 2
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }?.asImageBitmap()
            }.getOrNull()
        }
    }
    return image
}

/** Opt-in for version, Android and screen; the ⓘ says nothing is sent by itself. */
@Composable internal fun TechnicalInfoRow(checked: Boolean, onChange: (Boolean) -> Unit, onInfo: () -> Unit) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent, uncheckedColor = c.muted))
        Text(stringResource(R.string.familia_include_technical), Modifier.weight(1f), color = c.text, fontSize = 14.sp)
        IconButton(onInfo) { Icon(Icons.Outlined.Info, stringResource(R.string.familia_nothing_automatic), tint = c.muted) }
    }
}
