package com.zirakusa.familia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ColorMath
import com.zirakusa.familia.Familia
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import kotlin.math.roundToInt

/**
 * Ajustes › Temas y personalización, as in Stone: a live preview on top, then the app's [theme] (null: the app has one
 * look only) and [accent] choices,
 * the letter size (when the app does not have its own), the app's [icon] card and «Restablecer personalización».
 * Every change shows at once and is saved. [onReset] puts the app's own theme and accent back.
 */
@Composable fun ColumnScope.LookPage(theme: (@Composable ColumnScope.() -> Unit)?, accent: @Composable ColumnScope.() -> Unit,
    icon: (@Composable () -> Unit)? = null, extra: (@Composable ColumnScope.() -> Unit)? = null, onReset: () -> Unit) {
    val c = LocalFamiliaColors.current
    Text(stringResource(R.string.familia_look_intro, LocalFamiliaApp.current.name), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 15.sp)
    LookPreview()
    if (theme != null) LookCard(stringResource(R.string.familia_theme), theme)
    LookCard(stringResource(R.string.familia_accent), accent)
    if (LocalFamiliaApp.current.letterSize) LookCard(stringResource(R.string.familia_letter_size)) { LetterSize() }
    extra?.invoke(this)
    icon?.invoke()
    OutlinedButton({ Familia.resetLook(); onReset() }, Modifier.fillMaxWidth(), border = BorderStroke(1.dp, c.danger.copy(alpha = .35f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.danger.copy(alpha = .85f))) { Text(stringResource(R.string.familia_reset)) }
}

/** A titled card of the look page. */
@Composable fun LookCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalFamiliaColors.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.card).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 18.sp, color = c.text)
        content()
    }
}

/** Stone's live preview: a tiny screen of the app in the current colours, letters and accent. */
@Composable private fun LookPreview() {
    val c = LocalFamiliaColors.current
    val app = LocalFamiliaApp.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.background)
        .border(1.dp, c.chip, RoundedCornerShape(24.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(c.accent))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(app.name, fontSize = 17.sp, color = c.text)
                Text(stringResource(R.string.familia_preview_line), fontSize = 13.sp, color = c.muted)
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.familia_preview_card), Modifier.weight(1f), fontSize = 15.sp, color = c.text)
            Box(Modifier.clip(CircleShape).background(c.accent).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text(stringResource(R.string.familia_preview_button), fontSize = 13.sp, color = c.onAccent)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i -> Box(Modifier.height(6.dp).width(if (i == 0) 36.dp else 18.dp).clip(CircleShape).background(if (i == 0) c.accent else c.chip)) }
        }
    }
}

/** The app's themes as chips («Sistema», «Claro», «Oscuro», «Negro»…). */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun ThemeChoices(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = LocalFamiliaColors.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(i == selected, { onSelect(i) }, { Text(label) }, colors = FilterChipDefaults.filterChipColors(
                containerColor = c.chip, labelColor = c.text, selectedContainerColor = c.accent, selectedLabelColor = c.onAccent),
                border = null)
        }
    }
}

/**
 * The app's accents as circles plus Stone's «Mío» (touch palette and mixer). Picking one of the app's turns «Mío» off;
 * [selected] is the app's own choice (ignored while «Mío» is on).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun AccentChoices(colors: List<Color>, names: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = LocalFamiliaColors.current
    val custom = Familia.customAccent
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEachIndexed { i, color ->
            val on = custom == null && i == selected
            Circle(color, names.getOrElse(i) { "" }, on, ColorMath.ink(color)) { Familia.changeCustomAccent(null); onSelect(i) }
        }
        val mine = stringResource(R.string.familia_mine)
        Box(Modifier.size(42.dp).clip(CircleShape).background(custom ?: Color.Transparent)
            .border(if (custom != null) 3.dp else 1.dp, if (custom != null) c.text else c.muted.copy(alpha = .4f), CircleShape)
            .clickable(role = Role.RadioButton) { if (custom == null) Familia.changeCustomAccent(colors.getOrElse(selected) { Color(0xFF3FA7FF) }) }
            .semantics { contentDescription = mine; this.selected = custom != null }, contentAlignment = Alignment.Center) {
            if (custom == null) Box(Modifier.fillMaxSize().background(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, .85f, 1f) })),
                contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), tint = Color.White) }
            else Icon(Icons.Outlined.Check, null, tint = ColorMath.ink(custom))
        }
    }
    Text(if (custom != null) stringResource(R.string.familia_mine) else names.getOrElse(selected) { "" }, fontSize = 13.sp, color = c.muted)
    if (custom != null) {
        ColorPalette(custom) { Familia.changeCustomAccent(it) }
        AccentMixer(custom) { Familia.changeCustomAccent(it) }
    }
}

@Composable private fun Circle(fill: Color, name: String, on: Boolean, ink: Color, onClick: () -> Unit) {
    val c = LocalFamiliaColors.current
    Box(Modifier.size(42.dp).clip(CircleShape).background(fill)
        .border(if (on) 3.dp else 1.dp, if (on) c.text else Color.Transparent, CircleShape)
        .clickable(role = Role.RadioButton, onClick = onClick).semantics { contentDescription = name; selected = on },
        contentAlignment = Alignment.Center) { if (on) Icon(Icons.Outlined.Check, null, tint = ink) }
}

/** Letter size, with a live sample (85 % to 130 %). */
@Composable private fun LetterSize() {
    val c = LocalFamiliaColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("A", fontSize = 13.sp, color = c.muted)
        Slider(Familia.letterSize, { Familia.changeLetterSize((it * 20).roundToInt() / 20f, save = false) }, Modifier.weight(1f).padding(horizontal = 8.dp),
            valueRange = .85f..1.3f, onValueChangeFinished = { Familia.changeLetterSize(Familia.letterSize) },
            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.chip))
        Text("A", fontSize = 20.sp, color = c.muted)
    }
    Text(stringResource(R.string.familia_letter_sample, (Familia.letterSize * 100).roundToInt()), fontSize = 15.sp, color = c.text)
}
