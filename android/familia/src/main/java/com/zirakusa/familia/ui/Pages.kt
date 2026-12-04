package com.zirakusa.familia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.Familia
import com.zirakusa.familia.Languages
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R
import com.zirakusa.familia.findActivity

/**
 * One shared page over the whole screen: back arrow, title and its content. [look] is the app's «Temas y
 * personalización» (built with [LookPage]); back (arrow or gesture) goes to [FamiliaPage.parent] through [onPage].
 */
@Composable fun FamiliaPageScreen(page: FamiliaPage, onPage: (FamiliaPage?) -> Unit, look: @Composable ColumnScope.() -> Unit) {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    BackHandler { onPage(page.parent) }
    val title = when (page) {
        FamiliaPage.LOOK -> stringResource(R.string.familia_look)
        FamiliaPage.IMMERSIVE -> stringResource(R.string.familia_immersive)
        FamiliaPage.LANGUAGE -> stringResource(R.string.familia_language)
        FamiliaPage.FEEDBACK -> stringResource(R.string.familia_feedback)
        FamiliaPage.ABOUT -> stringResource(R.string.familia_about, app.name)
        FamiliaPage.PRIVACY -> stringResource(R.string.familia_privacy)
        FamiliaPage.TERMS -> stringResource(R.string.familia_terms)
        FamiliaPage.LICENSES -> stringResource(R.string.familia_licenses)
        FamiliaPage.HUB -> stringResource(R.string.familia_hub)
    }
    Column(Modifier.fillMaxSize().background(c.background).systemBarsPadding().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onPage(page.parent) }, Modifier.size(48.dp).clip(CircleShape).background(c.chip)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.familia_back), tint = c.text)
            }
            Text(title, Modifier.padding(start = 16.dp), fontSize = 22.sp, color = c.text)
        }
        when (page) {
            FamiliaPage.LOOK -> look()
            FamiliaPage.IMMERSIVE -> ImmersivePage()
            FamiliaPage.LANGUAGE -> LanguagePage()
            FamiliaPage.FEEDBACK -> FeedbackPage()
            FamiliaPage.ABOUT -> AboutPage(onPage)
            FamiliaPage.PRIVACY -> PrivacyPage()
            FamiliaPage.TERMS, FamiliaPage.LICENSES -> LegalPage(if (page == FamiliaPage.TERMS) "terms" else "licenses")
            FamiliaPage.HUB -> HubPage()
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun ImmersivePage() {
    val c = LocalFamiliaColors.current
    Text(stringResource(R.string.familia_immersive_hint), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 15.sp)
    FamiliaGroup { FamiliaSwitch(stringResource(R.string.familia_immersive), stringResource(R.string.familia_immersive_short), Familia.immersive, Familia::changeImmersive) }
}

/** The names in their own language; the screen opens again in the chosen one. */
@Composable private fun LanguagePage() {
    val app = LocalFamiliaApp.current
    val c = LocalFamiliaColors.current
    val context = LocalContext.current
    val current = Languages.current(context, app.languages)
    FamiliaGroup {
        Languages.offered(app.languages).forEachIndexed { i, (code, name) ->
            if (i > 0) Line()
            val on = code == current
            Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                if (!on) { Languages.choose(context, code); context.findActivity()?.recreate() }
            }.padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontSize = 17.sp, color = c.text)
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color.Transparent)
                    .border(if (on) 7.dp else 2.dp, if (on) c.accent else c.muted, CircleShape))
            }
        }
    }
    Text(stringResource(R.string.familia_language_hint), Modifier.padding(horizontal = 8.dp), color = c.muted, fontSize = 13.sp)
}
