package com.zirakusa.familia.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zirakusa.familia.Familia
import com.zirakusa.familia.Languages
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.R
import com.zirakusa.familia.SettingsSearch

/** The pages every app shares, copied from Stone's Ajustes. Privacy, terms and licenses open from «Sobre <App>». */
/** [HUB]: «Conexión IPC con Gateway Hub», for the apps that talk to the outside only through Arka. */
enum class FamiliaPage { LOOK, IMMERSIVE, LANGUAGE, FEEDBACK, ABOUT, PRIVACY, TERMS, LICENSES, HUB;
    /** Where the back arrow goes: legal pages back to «Sobre», the rest out to Ajustes. */
    val parent: FamiliaPage? get() = if (this == PRIVACY || this == TERMS || this == LICENSES) ABOUT else null
}

/**
 * «Modo MCP» in Ajustes: [on] and a short [status] («Conectado», «Apagado»…). [open] is Arka for the apps that follow
 * the family contract (`Familia.openArka`), or the app's own page. Null for apps without Modo MCP (Tienda).
 */
class FamiliaMcp(val on: Boolean, val status: String, val ipc: Boolean = false, val open: () -> Unit)

/** One line of the shared part of Ajustes, with the words it is found by. */
class FamiliaRow(val icon: ImageVector, val title: String, val keywords: String, val value: String? = null, val open: () -> Unit)

class FamiliaSection(val title: String, val rows: List<FamiliaRow>) {
    /** The lines that match the app's search bar ([query] empty: all). */
    fun visible(query: String) = rows.filter { SettingsSearch.matches(query, it.title, it.keywords, title) }
}

/**
 * The shared part of Ajustes, in Stone's order: Personalización (Temas y personalización, Pantalla inmersiva, Idioma),
 * Sistema (Modo MCP) and Ayuda y acerca de <App> (Opiniones y sugerencias, Sobre <App>).
 */
@Composable fun familiaSections(onOpen: (FamiliaPage) -> Unit, mcp: FamiliaMcp?): List<FamiliaSection> {
    val app = LocalFamiliaApp.current
    val context = LocalContext.current
    val language = Languages.label(Languages.current(context, app.languages))
    return listOf(
        FamiliaSection(stringResource(R.string.familia_section_look), listOf(
            FamiliaRow(Icons.Outlined.Palette, stringResource(R.string.familia_look), stringResource(R.string.familia_kw_look)) { onOpen(FamiliaPage.LOOK) },
            FamiliaRow(Icons.Outlined.Fullscreen, stringResource(R.string.familia_immersive), stringResource(R.string.familia_kw_immersive),
                stringResource(if (Familia.immersive) R.string.familia_on else R.string.familia_off)) { onOpen(FamiliaPage.IMMERSIVE) },
            FamiliaRow(Icons.Outlined.Language, stringResource(R.string.familia_language), stringResource(R.string.familia_kw_language), language) { onOpen(FamiliaPage.LANGUAGE) },
        )),
        FamiliaSection(stringResource(R.string.familia_section_system), listOfNotNull(mcp?.let {
            FamiliaRow(Icons.Outlined.Hub, stringResource(if (it.ipc) R.string.familia_hub else R.string.familia_mcp), stringResource(R.string.familia_kw_mcp), it.status, it.open)
        })),
        FamiliaSection(stringResource(R.string.familia_section_help, app.name), listOf(
            FamiliaRow(Icons.Outlined.ThumbUp, stringResource(R.string.familia_feedback), stringResource(R.string.familia_kw_feedback)) { onOpen(FamiliaPage.FEEDBACK) },
            FamiliaRow(Icons.Outlined.Info, stringResource(R.string.familia_about, app.name), stringResource(R.string.familia_kw_about)) { onOpen(FamiliaPage.ABOUT) },
        )),
    )
}

/** Draws [sections] as captions over rounded groups; with [query] (the app's search bar) only the matching lines. */
@Composable fun FamiliaSettingsRows(sections: List<FamiliaSection>, query: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sections.forEach { section ->
            val visible = section.visible(query)
            if (visible.isEmpty()) return@forEach
            FamiliaCaption(section.title)
            FamiliaGroup {
                visible.forEachIndexed { i, row ->
                    if (i > 0) Line()
                    FamiliaItem(row.icon, row.title, value = row.value, onClick = row.open)
                }
            }
        }
    }
}

/** Shortcut: the shared sections drawn at once. */
@Composable fun FamiliaSettingsRows(onOpen: (FamiliaPage) -> Unit, mcp: FamiliaMcp?) = FamiliaSettingsRows(familiaSections(onOpen, mcp))
