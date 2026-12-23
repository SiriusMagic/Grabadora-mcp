package com.zirakusa.familia.hub

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.zirakusa.familia.R

/**
 * Arka asked to be switched on. It can't be, from there: the app leaves one notification that opens «Conexión IPC con
 * Gateway Hub» in its own Ajustes, where the person decides. At most one every [EVERY] ms, always the same one.
 */
object HubAsk {
    /** In the app's own start intent: open Ajustes on that page. It only shows it; nothing is switched. */
    const val OPEN = "com.zirakusa.familia.hub.OPEN"
    private const val CHANNEL = "familia_hub"
    private const val ID = 0x48554231
    private const val EVERY = 10 * 60_000L
    private var last = -EVERY

    fun opens(intent: Intent?) = intent?.getBooleanExtra(OPEN, false) == true

    @Synchronized fun notify(context: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - last < EVERY) return false
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
        val app = context.applicationInfo.loadLabel(context.packageManager)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.familia_hub), NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(ID, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.familia_ic_hub)
            .setContentTitle(context.getString(R.string.familia_hub_ask, app)).setContentText(context.getString(R.string.familia_hub_ask_hint))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(R.string.familia_hub_ask_hint)))
            .setAutoCancel(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, ID, open.putExtra(OPEN, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build())
        last = now
        return true
    }

    /** Tests: as if nobody had asked yet. */
    @androidx.annotation.VisibleForTesting fun forget() { last = -EVERY }
}
