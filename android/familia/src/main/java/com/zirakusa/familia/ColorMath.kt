package com.zirakusa.familia

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure colour helpers of «Mío» (Stone's palette and mixer), without Android so they can be tested. */
object ColorMath {
    fun argb(color: Color): Int {
        fun ch(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt()
        return (ch(color.alpha) shl 24) or (ch(color.red) shl 16) or (ch(color.green) shl 8) or ch(color.blue)
    }

    /** Text and icons drawn on [accent]: near-black on bright colours, white on dark ones. */
    fun ink(accent: Color): Color = if (accent.luminance() > .4f) Color(0xFF111111) else Color.White

    /** A darker shade of [accent], for text and thin lines on light screens. */
    fun deep(accent: Color): Color {
        val (h, s, v) = hsv(accent)
        return fromHsv(h, s, (v * .72f).coerceAtMost(.75f))
    }

    /** «#3FA7FF» (or «3FA7FF»): the colour, or null when it is not six hex digits. */
    fun parseHex(text: String): Color? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 || digits.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
        return Color(0xFF000000 or digits.toLong(16))
    }

    fun hex(color: Color): String = "#%06X".format(argb(color) and 0xFFFFFF)

    /** Hue 0..360, saturation and value 0..1. */
    fun hsv(color: Color): Triple<Float, Float, Float> {
        val r = color.red; val g = color.green; val b = color.blue
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return Triple(h, if (max == 0f) 0f else d / max, max)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Color {
        val hue = ((h % 360f) + 360f) % 360f
        val c = v * s
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((hue / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
    }

    /** Stone's touch palette: hue left to right, pale at the top and deep at the bottom ([x], [y] from 0 to 1). */
    fun paletteAt(x: Float, y: Float): Color {
        val cx = x.coerceIn(0f, 1f); val cy = y.coerceIn(0f, 1f)
        val saturation = if (cy < .5f) .15f + cy / .5f * .85f else 1f
        val value = if (cy < .5f) 1f else 1f - (cy - .5f) / .5f * .75f
        return fromHsv(cx * 359.9f, saturation, value)
    }

    /** Where [color] sits on the palette, for the ring that marks it. */
    fun paletteSpot(color: Color): Pair<Float, Float> {
        val (h, s, v) = hsv(color)
        val y = if (v < .999f) .5f + (1f - v) / .75f * .5f else ((s - .15f) / .85f * .5f).coerceIn(0f, .5f)
        return h / 360f to y.coerceIn(0f, 1f)
    }
}
