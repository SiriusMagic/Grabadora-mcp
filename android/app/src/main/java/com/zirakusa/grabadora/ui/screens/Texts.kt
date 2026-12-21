package com.zirakusa.grabadora.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The phone's language. */
@Composable fun locale(): Locale = LocalConfiguration.current.locales[0]

/** «21 nov 2026 6:36» in the phone's language (no dots after the abbreviations). */
fun dateText(millis: Long, zone: ZoneId, locale: Locale): String =
    DateTimeFormatter.ofPattern("d MMM yyyy H:mm", locale).format(Instant.ofEpochMilli(millis).atZone(zone)).replace(".", "")

/** «21/11/2026 06:36:40» for «Detalles». */
fun fullDateText(millis: Long, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").format(Instant.ofEpochMilli(millis).atZone(zone))

/** «1,5×», «0,75×» with the phone's decimal mark. */
fun speedText(speed: Float, locale: Locale): String =
    (if (speed * 100 % 10 == 0f) String.format(locale, "%.1f", speed) else String.format(locale, "%.2f", speed)) + "×"

/** What the person is told about an interruption (the list's notice and the notification say the same). */
fun interruptionText(event: com.zirakusa.grabadora.data.Interruption): Int = when (event) {
    com.zirakusa.grabadora.data.Interruption.CALL -> com.zirakusa.grabadora.R.string.int_call
    com.zirakusa.grabadora.data.Interruption.MIC_TAKEN -> com.zirakusa.grabadora.R.string.int_mic
    com.zirakusa.grabadora.data.Interruption.FOCUS_LOST -> com.zirakusa.grabadora.R.string.int_focus_lost
    com.zirakusa.grabadora.data.Interruption.FOCUS_PAUSED -> com.zirakusa.grabadora.R.string.int_focus_paused
    com.zirakusa.grabadora.data.Interruption.FOCUS_BACK -> com.zirakusa.grabadora.R.string.int_focus_back
    com.zirakusa.grabadora.data.Interruption.SHUTDOWN -> com.zirakusa.grabadora.R.string.int_shutdown
    com.zirakusa.grabadora.data.Interruption.LOW_STORAGE -> com.zirakusa.grabadora.R.string.int_storage
    com.zirakusa.grabadora.data.Interruption.SIZE_LIMIT -> com.zirakusa.grabadora.R.string.int_size
    com.zirakusa.grabadora.data.Interruption.TOO_SHORT -> com.zirakusa.grabadora.R.string.int_short
}

/** Why a recording could not start. */
fun blockedText(why: com.zirakusa.grabadora.data.Blocked): Int =
    if (why == com.zirakusa.grabadora.data.Blocked.IN_CALL) com.zirakusa.grabadora.R.string.blocked_call else com.zirakusa.grabadora.R.string.blocked_storage
