package com.zirakusa.familia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.LocalFamiliaColors

/** A rounded card holding settings, in the app's card colour. */
@Composable fun FamiliaGroup(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(LocalFamiliaColors.current.card), content = content)

/** A small title over a group, in the accent («Personalización», «Sistema»…). */
@Composable fun FamiliaCaption(text: String) =
    Text(text, Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp), color = LocalFamiliaColors.current.accentText, fontSize = 14.sp)

@Composable internal fun Line() = HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = LocalFamiliaColors.current.chip)

/** One line of a group: icon, title, optional subtitle and value, and an arrow when it opens something. */
@Composable fun FamiliaItem(icon: ImageVector?, title: String, subtitle: String? = null, value: String? = null, onClick: (() -> Unit)?) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = c.accentText)
        }
        Column(Modifier.weight(1f).padding(start = if (icon != null) 16.dp else 0.dp)) {
            Text(title, fontSize = 17.sp, color = c.text)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 14.sp)
        }
        if (value != null) Text(value, Modifier.padding(start = 8.dp), color = c.muted, fontSize = 15.sp)
        if (onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = c.muted)
    }
}

/** A line with a switch; the whole line toggles it. */
@Composable fun FamiliaSwitch(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalFamiliaColors.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!on) }.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = c.text)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 14.sp)
        }
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent,
            uncheckedTrackColor = c.chip, uncheckedBorderColor = c.muted, uncheckedThumbColor = c.muted))
    }
}
