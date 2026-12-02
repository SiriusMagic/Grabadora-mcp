package com.zirakusa.familia.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.Familia
import com.zirakusa.familia.FamiliaApp
import com.zirakusa.familia.FeedbackText
import com.zirakusa.familia.ImmersiveEffect
import com.zirakusa.familia.LocalFamiliaApp
import com.zirakusa.familia.LocalFamiliaColors
import com.zirakusa.familia.R

enum class FeedbackKind(val label: Int, val icon: ImageVector, val send: Int) {
    BUG(R.string.familia_report_bug, Icons.Outlined.BugReport, R.string.familia_send_report),
    FEATURE(R.string.familia_suggest, Icons.Outlined.Lightbulb, R.string.familia_send_suggestion),
    OPINION(R.string.familia_opinion, Icons.AutoMirrored.Outlined.Chat, R.string.familia_opinion),
}

/** What can go wrong in any app of the family («Reportar error» › Categoría). */
private val categories = listOf(R.string.familia_cat_broken, R.string.familia_cat_closes, R.string.familia_cat_slow,
    R.string.familia_cat_looks, R.string.familia_cat_words, R.string.familia_cat_other)

/** Ajustes › Opiniones y sugerencias: «Agitar para reportar» on top, then Stone's form. */
@Composable internal fun FeedbackPage() {
    FamiliaGroup { FamiliaSwitch(stringResource(R.string.familia_shake), stringResource(R.string.familia_shake_hint), Familia.shakeToReport, Familia::changeShake) }
    FeedbackForm(FeedbackKind.OPINION, "settings", emptyList())
}

/** The form over whatever was on screen, opened by a shake with its screenshot already attached. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FeedbackSheet(kind: FeedbackKind, screen: String, attachments: List<Uri>, close: () -> Unit) {
    ModalBottomSheet(close, containerColor = LocalFamiliaColors.current.background, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ImmersiveEffect()
        Column(Modifier.fillMaxHeight(.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            FeedbackForm(kind, screen, attachments, onShared = close)
        }
    }
}

@Composable private fun FeedbackForm(initialKind: FeedbackKind, screen: String, initialAttachments: List<Uri>, onShared: () -> Unit = {}) {
    val c = LocalFamiliaColors.current
    val app = LocalFamiliaApp.current
    val context = LocalContext.current
    var kind by remember { mutableStateOf(initialKind) }
    var details by remember { mutableStateOf("") }
    var category by remember { mutableIntStateOf(R.string.familia_cat_other) }
    var technical by remember { mutableStateOf(false) }
    var attachments by remember(initialAttachments) { mutableStateOf(initialAttachments) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { attachments = (attachments + it).distinct().take(MAX_FILES) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
        FeedbackHeader(kind)
        FeedbackKindCards(kind) { kind = it }
        if (kind == FeedbackKind.BUG) {
            SectionLabel(R.string.familia_category)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { option ->
                    FilterChip(category == option, { category = option }, { Text(stringResource(option)) }, border = null,
                        colors = FilterChipDefaults.filterChipColors(containerColor = c.chip, labelColor = c.text,
                            selectedContainerColor = c.accent, selectedLabelColor = c.onAccent))
                }
            }
        }
        SectionLabel(R.string.familia_details)
        OutlinedTextField(details, { details = it.take(FeedbackText.MAX_DETAILS) }, Modifier.fillMaxWidth().heightIn(min = 150.dp), minLines = 5,
            shape = RoundedCornerShape(18.dp), placeholder = { Text(stringResource(R.string.familia_details_hint)) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, cursorColor = c.accent, unfocusedBorderColor = c.chip,
                focusedTextColor = c.text, unfocusedTextColor = c.text, unfocusedContainerColor = c.card, focusedContainerColor = c.card))
        Text("${details.length} / ${FeedbackText.MAX_DETAILS}", Modifier.fillMaxWidth().padding(top = 6.dp), color = c.muted, fontSize = 13.sp, textAlign = TextAlign.End)
        SectionLabel(R.string.familia_attachments, Icons.Outlined.Image)
        if (attachments.isNotEmpty()) AttachmentThumbnails(attachments) { attachments = attachments - it }
        if (attachments.size < MAX_FILES) DashedAddButton { picker.launch("image/*") }
        TechnicalInfoRow(technical, { technical = it }) { Toast.makeText(context, R.string.familia_nothing_automatic, Toast.LENGTH_LONG).show() }
        Button({
            if (share(context, app, kind, category, details, attachments, technical, screen)) onShared()
            else Toast.makeText(context, R.string.familia_no_share_app, Toast.LENGTH_LONG).show()
        }, Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp), enabled = details.isNotBlank(), shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent, disabledContainerColor = c.chip, disabledContentColor = c.muted)) {
            Icon(Icons.AutoMirrored.Outlined.Send, null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(kind.send), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

private const val MAX_FILES = 4

/** Nothing is sent by itself: Android's share sheet opens and the person chooses where it goes. */
private fun share(context: Context, app: FamiliaApp, kind: FeedbackKind, category: Int, details: String, attachments: List<Uri>,
    technical: Boolean, screen: String): Boolean {
    val screenName = context.getString(if (screen == "shake") R.string.familia_screen_shake else R.string.familia_screen_settings)
    val body = FeedbackText.body(context.getString(R.string.familia_type_line, context.getString(kind.label)),
        if (kind == FeedbackKind.BUG) context.getString(R.string.familia_category_line, context.getString(category)) else null,
        details, if (!technical) null else listOf(context.getString(R.string.familia_technical_header),
            context.getString(R.string.familia_app_version, app.name, app.version),
            context.getString(R.string.familia_android_version, Build.VERSION.RELEASE ?: "?", Build.VERSION.SDK_INT),
            context.getString(R.string.familia_current_screen, screenName)))
    val intent = Intent(if (attachments.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
        .setType(if (attachments.isEmpty()) "text/plain" else "image/*")
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.familia_subject, app.name))
        .putExtra(Intent.EXTRA_TEXT, body)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (attachments.size == 1) intent.putExtra(Intent.EXTRA_STREAM, attachments.single())
    if (attachments.size > 1) intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(attachments))
    if (attachments.isNotEmpty()) intent.clipData = ClipData.newRawUri(app.name, attachments.first()).also { clip ->
        attachments.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    }
    return runCatching { context.startActivity(Intent.createChooser(intent, context.getString(R.string.familia_share_title, app.name))) }.isSuccess
}
