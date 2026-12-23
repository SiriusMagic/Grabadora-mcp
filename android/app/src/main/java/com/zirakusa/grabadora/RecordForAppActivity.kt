package com.zirakusa.grabadora

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.zirakusa.familia.Languages
import com.zirakusa.grabadora.data.ExternalRequest
import com.zirakusa.grabadora.data.Origin
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.ui.screens.ForAppPanel
import com.zirakusa.grabadora.ui.theme.Accent
import com.zirakusa.grabadora.ui.theme.RecTheme
import com.zirakusa.grabadora.ui.theme.ThemeMode

/**
 * «Grabar para otra app»: answers the standard «record sound» request. The person taps the red button to record; when
 * saved, the file goes back to the asking app (read permission on that one file only) and also stays in
 * Música › Grabadora. Each request has its own number ([request]): a recording made for one app never goes to another that
 * asked meanwhile or later. A size limit from the asking app is respected (saved and stopped when reached). Anything that is
 * not audio, a recording already in progress or ✕ answer «cancelled».
 */
class RecordForAppActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    private var limit: Long? = null
    private var request = ""
    /** Who asks, as Android says it (null when it doesn't: then nobody gets the file). */
    private val asker: String? get() = callingPackage
    private var denied by mutableStateOf(false)
    private val mic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) begin() else denied = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ExternalRequest.acceptsType(intent.type)) { setResult(RESULT_CANCELED); finish(); return }
        @Suppress("DEPRECATION") val extras = intent.extras
        @Suppress("DEPRECATION")
        limit = ExternalRequest.limit(extras?.get(MediaStore.Audio.Media.EXTRA_MAX_BYTES), extras?.get(MediaStore.EXTRA_SIZE_LIMIT))
        request = savedInstanceState?.getString(REQUEST) ?: java.util.UUID.randomUUID().toString()
        val name = asker?.let(::nameOf)
        enableEdgeToEdge()
        val settings = Settings(SharedValues(this))
        setContent {
            RecTheme(ThemeMode.entries.firstOrNull { it.name == settings.theme } ?: ThemeMode.SYSTEM,
                Accent.entries.firstOrNull { it.name == settings.accent } ?: Accent.ROJO) {
                val mine = Session.request == request
                LaunchedEffect(Session.ended, mine) {
                    if (!mine || Session.active) return@LaunchedEffect
                    val uri = Session.lastSaved
                    if (Session.ended == Ended.SAVED && uri != null) {
                        setResult(RESULT_OK, Intent().setData(uri.toUri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        finish()
                    } else if (Session.ended != null) { setResult(RESULT_CANCELED); finish() }
                }
                BackHandler(!Session.active || !mine) { setResult(RESULT_CANCELED); finish() }
                ForAppPanel(busy = Session.active && !mine, limit = limit, denied = denied, onRecord = ::record,
                    send = { RecorderService.send(this, it, StopDoor.OTHER_APP) }, onCancel = { setResult(RESULT_CANCELED); finish() },
                    app = name?.let { "$it (${asker})" }, mine = mine)
            }
        }
    }

    private fun record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
        else mic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun begin() {
        if (Session.active) return
        Session.expect(request)
        RecorderService.startForApp(this, limit, request, asker.orEmpty(), asker?.let(::nameOf).orEmpty())
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putString(REQUEST, request) }

    /** The name that app gives itself (it can be any: the package goes next to it). */
    private fun nameOf(app: String) = Origin.label(runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString() }.getOrDefault("")).ifEmpty { app }

    private companion object { const val REQUEST = "request" }
}
