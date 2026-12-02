package com.zirakusa.familia.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ColorMath
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R

/** Stone's touch palette: hue left to right, pale at the top and deep at the bottom; a ring marks the current one. */
@Composable fun ColorPalette(current: Color, onPick: (Color) -> Unit) {
    val hues = (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }
    Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(130.dp).clip(RoundedCornerShape(16.dp))
        .border(1.dp, Color.White.copy(alpha = .15f), RoundedCornerShape(16.dp))
        .pointerInput(Unit) { detectTapGestures { onPick(ColorMath.paletteAt(it.x / size.width, it.y / size.height)) } }
        .pointerInput(Unit) { detectDragGestures { change, _ -> onPick(ColorMath.paletteAt(change.position.x / size.width, change.position.y / size.height)) } }) {
        drawRect(Brush.horizontalGradient(hues))
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = .85f), .5f to Color.Transparent, 1f to Color.Black.copy(alpha = .75f)))
        val (x, y) = ColorMath.paletteSpot(current)
        val center = Offset(x * size.width, y * size.height)
        drawCircle(Color.White, 11.dp.toPx(), center, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = .5f), 13.dp.toPx(), center, style = Stroke(1.dp.toPx()))
    }
}

/** Stone's mixer: a hex field plus hue, saturation and brightness. */
@Composable fun AccentMixer(color: Color, onChange: (Color) -> Unit) {
    val c = LocalFamiliaColors.current
    val (h, s, v) = remember(color) { ColorMath.hsv(color) }
    var hexText by remember(color) { mutableStateOf(ColorMath.hex(color)) }
    var hexError by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(color))
        OutlinedTextField(hexText, { text ->
            hexText = text.take(7).uppercase()
            val parsed = ColorMath.parseHex(hexText)
            hexError = parsed == null
            if (parsed != null) onChange(parsed)
        }, Modifier.weight(1f), singleLine = true, isError = hexError, label = { Text(stringResource(R.string.familia_hex)) },
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, cursorColor = c.accent, focusedTextColor = c.text,
                unfocusedTextColor = c.text, unfocusedBorderColor = c.chip))
    }
    MixerSlider(R.string.familia_hue, h, 0f..360f) { onChange(ColorMath.fromHsv(it, s, v)) }
    MixerSlider(R.string.familia_saturation, s, 0f..1f) { onChange(ColorMath.fromHsv(h, it, v)) }
    MixerSlider(R.string.familia_brightness, v, .25f..1f) { onChange(ColorMath.fromHsv(h, s, it)) }
    Text(stringResource(R.string.familia_color_hint), color = c.muted, fontSize = 12.sp)
}

@Composable private fun MixerSlider(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val c = LocalFamiliaColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.width(88.dp), fontSize = 13.sp, color = c.muted)
        Slider(value.coerceIn(range), onChange, Modifier.weight(1f), valueRange = range,
            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.chip))
    }
}
