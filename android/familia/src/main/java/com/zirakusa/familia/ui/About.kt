package com.zirakusa.familia.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import com.zirakusa.familia.findActivity

/** «Sobre <App>», as Stone's «Sobre Stone»: icon, name, version, «Calificarnos» and the legal pages. */
@Composable internal fun AboutPage(onPage: (FamiliaPage?) -> Unit) {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The Activity's icon: an app with two faces (Contactos inside Teléfono) shows the one in use.
        val icon = remember {
            runCatching {
                val pm = context.packageManager
                (context.findActivity()?.let { pm.getActivityIcon(it.componentName) } ?: pm.getApplicationIcon(context.packageName))
                    .toBitmap(256, 256).asImageBitmap()
            }.getOrNull()
        }
        if (icon != null) Image(icon, null, Modifier.size(104.dp).clip(RoundedCornerShape(28.dp)))
        Text(app.name, Modifier.padding(top = 14.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.text)
        Text(stringResource(R.string.familia_version, app.version), Modifier.padding(top = 6.dp, bottom = 8.dp), color = c.muted)
    }
    FamiliaGroup {
        FamiliaItem(Icons.Outlined.ThumbUp, stringResource(R.string.familia_rate)) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/${app.repo}".toUri())) }
        }
    }
    FamiliaGroup {
        FamiliaItem(Icons.Outlined.Policy, stringResource(R.string.familia_privacy)) { onPage(FamiliaPage.PRIVACY) }
        Line()
        FamiliaItem(Icons.Outlined.Description, stringResource(R.string.familia_terms)) { onPage(FamiliaPage.TERMS) }
        Line()
        FamiliaItem(Icons.Outlined.Verified, stringResource(R.string.familia_licenses)) { onPage(FamiliaPage.LICENSES) }
    }
    Text(stringResource(R.string.familia_copyright, app.name), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = c.muted, fontSize = 12.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** The app's own privacy text, then what every app of the family promises. */
@Composable internal fun PrivacyPage() {
    val c = LocalFamiliaColors.current
    if (LocalFamiliaApp.current.privacy.isNotBlank()) FamiliaGroup {
        Text(LocalFamiliaApp.current.privacy, Modifier.padding(20.dp), fontSize = 15.sp, lineHeight = 22.sp, color = c.text)
    }
    LegalPage("privacy")
}

/**
 * `assets/familia/<name>_<language>.md` («privacy», «terms» or «licenses»): Spanish for Spanish, English for every
 * other language; «{app}» becomes the app's name and «[mcp] » lines show only in apps with Modo MCP. Only `## ` headings and `- ` bullets are styled.
 */
@Composable internal fun LegalPage(name: String) {
    val c = LocalFamiliaColors.current
    val context = LocalContext.current
    val app = LocalFamiliaApp.current
    val language = if (LocalConfiguration.current.locales[0].language == "es") "es" else "en"
    val lines = remember(name, language) {
        runCatching { context.assets.open("familia/${name}_$language.md").bufferedReader().use { it.readLines() } }.getOrDefault(emptyList())
            // «[mcp] » lines only for apps with Modo MCP (Tienda has none).
            .mapNotNull { line -> if (line.startsWith(MCP)) line.removePrefix(MCP).takeIf { app.mcp } else line }
            .map { it.replace("{app}", app.name).replace("{repo}", app.repo) }
    }
    SelectionContainer {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            lines.forEach { line ->
                when {
                    line.startsWith("## ") -> Text(line.removePrefix("## "), Modifier.padding(top = 18.dp, bottom = 6.dp), color = c.accentText,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    line.startsWith("- ") -> Row(Modifier.padding(bottom = 6.dp)) {
                        Text("•", Modifier.padding(end = 8.dp), color = c.muted)
                        Text(line.removePrefix("- "), fontSize = 14.sp, lineHeight = 20.sp, color = c.text)
                    }
                    line.isNotBlank() -> Text(line, Modifier.padding(bottom = 8.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.text)
                }
            }
        }
    }
}

private const val MCP = "[mcp] "
