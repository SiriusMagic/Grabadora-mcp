package com.zirakusa.grabadora

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.zirakusa.familia.Languages
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.ui.screens.LockedPanel
import com.zirakusa.grabadora.ui.theme.RecTheme
import com.zirakusa.grabadora.ui.theme.ThemeMode
import com.zirakusa.grabadora.ui.theme.Accent

/**
 * The recording notification's tap. Unlocked, it opens Grabadora. Over the lock screen it shows only the recording
 * panel (pause, mark, save, discard): never the list, search or settings; «Abrir Grabadora» asks to unlock first.
 * No permission is needed for this.
 */
class RecordPanelActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked != true) { openApp(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) setShowWhenLocked(true)
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        enableEdgeToEdge()
        setContent {
            RecTheme(ThemeMode.DARK, Accent.ROJO) {
                LockedPanel(send = { RecorderService.send(this, it, StopDoor.LOCK_SCREEN) }, onOpenApp = {
                    keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() = openApp()
                    })
                }, onClose = ::finish)
            }
        }
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
