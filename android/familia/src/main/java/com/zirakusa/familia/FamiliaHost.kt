package com.zirakusa.familia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.familia.ui.FeedbackKind
import com.zirakusa.familia.ui.FeedbackSheet
import com.zirakusa.familia.ui.HubNotice

/**
 * The app's colours, handed to the shared screens so they look like the rest of the app. [card] holds groups of
 * settings, [chip] fields and unselected choices, [accentText] the accent for text and thin lines (darker on light
 * screens), [onAccent] text drawn on the accent.
 */
data class FamiliaColors(val background: Color, val card: Color, val chip: Color, val text: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val accentText: Color = accent, val danger: Color = Color(0xFFFF6B6B),
    val light: Boolean = false)

val LocalFamiliaColors = staticCompositionLocalOf {
    FamiliaColors(Color.Black, Color(0xFF1C1C1E), Color(0xFF2C2C2E), Color(0xFFF2F2F2), Color(0xFF8E8E92), Color(0xFFFF9A1F), Color.Black)
}
val LocalFamiliaApp = staticCompositionLocalOf { FamiliaApp("App", "0.0.0", "SiriusMagic", "") }

/** An Activity where a shake must never open a form over it (an alarm ringing): «Agitar para reportar» stays off there. */
interface FamiliaQuiet

/**
 * Wraps the whole app, inside its theme: gives the shared screens the app and its colours, applies the letter size,
 * hides the system bars with «Pantalla inmersiva» and opens «Reportar error» (with a screenshot) when the phone is
 * shaken and «Agitar para reportar» is on.
 */
@Composable fun FamiliaHost(app: FamiliaApp, colors: FamiliaColors, content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { Familia.loadOnce(context); if (app.mcp) HubIpc.load(context) }
    val density = LocalDensity.current
    val scaled = if (app.letterSize) Density(density.density, density.fontScale * Familia.letterSize) else density
    CompositionLocalProvider(LocalFamiliaApp provides app, LocalFamiliaColors provides colors, LocalDensity provides scaled) {
        content()
        ImmersiveEffect()
        // The days of Arka's permission go by with the app closed: counted as it opens, and said once if they ended.
        if (app.mcp) { LaunchedEffect(Unit) { HubIpc.refresh() }; HubNotice() }
        var report by remember { mutableStateOf<List<android.net.Uri>?>(null) }
        val quiet = remember(context) { context.findActivity() is FamiliaQuiet }
        ShakeEffect(Familia.shakeToReport && report == null && !quiet) {
            ReportScreenshot.capture(context) { uri -> report = listOfNotNull(uri) }
        }
        report?.let { shots ->
            FeedbackSheet(FeedbackKind.BUG, "shake", shots) { report = null }
        }
    }
}
