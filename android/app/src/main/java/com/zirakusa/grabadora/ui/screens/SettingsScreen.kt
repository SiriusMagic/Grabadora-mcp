package com.zirakusa.grabadora.ui.screens

import androidx.compose.foundation.background
import com.zirakusa.familia.hub.HubIpc
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.grabadora.IconCard
import com.zirakusa.grabadora.R
import com.zirakusa.grabadora.data.Format
import com.zirakusa.grabadora.data.Quality
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.mcp.McpMode
import com.zirakusa.grabadora.ui.AppActions
import com.zirakusa.grabadora.ui.Page
import com.zirakusa.grabadora.ui.RecState
import com.zirakusa.grabadora.ui.theme.Accent
import com.zirakusa.grabadora.ui.theme.RecColors
import com.zirakusa.grabadora.ui.theme.ThemeMode
import androidx.compose.foundation.layout.ColumnScope
import com.zirakusa.familia.ui.AccentChoices
import com.zirakusa.familia.ui.LookPage
import com.zirakusa.familia.ui.ThemeChoices
import androidx.compose.runtime.saveable.rememberSaveable
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.FamiliaMcp
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment

/**
 * «Ajustes»: the app's own options, then the family's settings from Stone (module `familia`): Temas y personalización,
 * Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias and Sobre Grabadora.
 */
@Composable fun SettingsScreen(state: RecState, actions: AppActions) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
    LaunchedEffect(state.openHub) { if (state.openHub) { page = FamiliaPage.HUB; state.openHub = false } }
    page?.let { shown ->
        FamiliaPageScreen(shown, { page = it }) { AppLook(state.themeMode, state.accent, state::changeTheme, state::changeAccent) }
        return
    }
    val l = locale()
    Column(Modifier.fillMaxSize().background(RecColors.Background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeader(stringResource(R.string.settings)) { state.page = Page.LIST }
        Caption(stringResource(R.string.recording_caption))
        Group {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.format), fontSize = 18.sp)
                Segmented(listOf(stringResource(R.string.format_m4a), stringResource(R.string.format_amr)), state.format.ordinal, Modifier.fillMaxWidth()) {
                    state.changeFormat(Format.entries[it])
                }
                if (state.format == Format.M4A) {
                    Text(stringResource(R.string.quality), Modifier.padding(top = 6.dp), fontSize = 18.sp)
                    Segmented(Quality.entries.map { stringResource(R.string.kbps, it.kbps) }, state.quality.ordinal, Modifier.fillMaxWidth()) {
                        state.changeQuality(Quality.entries[it])
                    }
                    Text(stringResource(R.string.sample_rate), Modifier.padding(top = 6.dp), fontSize = 18.sp)
                    Segmented(Settings.RATES.map { String.format(l, "%.1f kHz", it / 1000.0) }, Settings.RATES.indexOf(state.sampleRate), Modifier.fillMaxWidth()) {
                        state.changeSampleRate(Settings.RATES[it])
                    }
                }
                Text(stringResource(if (state.format == Format.AMR) R.string.format_amr_hint else R.string.quality_hint), color = RecColors.Muted, fontSize = 14.sp)
            }
            HorizontalDivider(color = RecColors.Chip)
            Item(stringResource(R.string.older), stringResource(if (state.olderAllowed) R.string.older_on else R.string.older_hint),
                onClick = if (state.olderAllowed) null else actions.older)
        }
        val status = stringResource(if (HubIpc.enabled) com.zirakusa.familia.R.string.familia_hub_status_on else R.string.mcp_status_off)
        // Grabadora's own privacy switch (FAMILIA.md §3: it lives in the app's Ajustes, never in Arka). The audio leaves only
        // with this on (rec_audio): for a model to transcribe a recording. The person decides here.
        Group {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mcp_listen), fontSize = 18.sp)
                    Text(stringResource(R.string.mcp_listen_hint), color = RecColors.Muted, fontSize = 14.sp)
                }
                Switch(McpMode.aiListen, McpMode::allowListening, Modifier.padding(start = 8.dp),
                    colors = SwitchDefaults.colors(checkedTrackColor = RecColors.Accent))
            }
        }
        FamiliaSettingsRows({ page = it }, FamiliaMcp(HubIpc.enabled, status, ipc = true) { page = FamiliaPage.HUB })
    }
}

/**
 * Ajustes › Temas y personalización: the family's page (module `familia`, copied from Stone) with this app's themes,
 * accents (plus Stone's «Mío») and icon. «Restablecer personalización» brings back the app's own (SYSTEM, ROJO).
 */
@Composable fun ColumnScope.AppLook(mode: ThemeMode, accent: Accent, onMode: (ThemeMode) -> Unit, onAccent: (Accent) -> Unit) = LookPage(
    theme = { ThemeChoices(listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark, R.string.theme_black).map { stringResource(it) }, mode.ordinal) { onMode(ThemeMode.entries[it]) } },
    accent = { AccentChoices(Accent.entries.map { it.color }, Accent.entries.map { stringResource(accentNames.getValue(it)) }, accent.ordinal) {
        onAccent(Accent.entries[it])
    } },
    icon = { IconCard(RecColors.Card, RecColors.Text, RecColors.Muted, RecColors.Accent) },
    onReset = { onMode(ThemeMode.SYSTEM); onAccent(Accent.ROJO) })

private val accentNames = mapOf(
    Accent.ROJO to R.string.accent_red, Accent.NARANJA to R.string.accent_orange, Accent.ROSA to R.string.accent_pink,
    Accent.MORADO to R.string.accent_purple, Accent.AZUL to R.string.accent_blue, Accent.VERDE to R.string.accent_green,
)
