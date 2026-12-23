package com.zirakusa.grabadora

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import com.zirakusa.grabadora.data.StartDoor

/**
 * The widget's tap: an invisible screen, so Android sees the person starting the microphone (Android 14 asks for that).
 * With the microphone allowed it starts recording and closes at once; otherwise it opens Grabadora to ask first.
 */
class RecordFromWidgetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when {
            Session.active || savedInstanceState != null -> {}   // only a new tap records, never Android bringing this back
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                RecorderService.start(this, StartDoor.WIDGET)
            else -> startActivity(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_RECORD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }
}
