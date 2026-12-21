package com.zirakusa.grabadora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat

/**
 * Keeps [PlayerHub] playing with the screen off or the app closed: a foreground service of type media playback with
 * its notification (Reproducir/Pausar, Detener) tied to the media session. Only the person starts it, with play.
 */
class PlaybackService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> PlayerHub.toggle()
            ACTION_STOP -> { PlayerHub.stop(); return START_NOT_STICKY }
        }
        if (PlayerHub.current == null) { stopSelf(); return START_NOT_STICKY }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION, notification(this),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        } catch (_: RuntimeException) { stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); super.onDestroy() }

    companion object {
        const val ACTION_TOGGLE = "com.zirakusa.grabadora.action.PLAY_TOGGLE"
        const val ACTION_STOP = "com.zirakusa.grabadora.action.PLAY_STOP"
        private const val CHANNEL = "playback"
        private const val NOTIFICATION = 21

        /** Updates the notification while it is shown. */
        fun refresh(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (PlayerHub.current == null) { nm.cancel(NOTIFICATION); return }
            if (nm.activeNotifications.any { it.id == NOTIFICATION }) nm.notify(NOTIFICATION, notification(context))
        }

        private fun notification(context: Context): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW)
                .apply { setSound(null, null) })
            val playing = PlayerHub.playing
            val open = PendingIntent.getActivity(context, 3, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            fun action(icon: Int, label: Int, name: String) = Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(label),
                PendingIntent.getService(context, name.hashCode(), Intent(context, PlaybackService::class.java).setAction(name),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
            return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_mic)
                .setContentTitle(PlayerHub.current?.name ?: context.getString(R.string.app_name))
                .setContentText(context.getString(if (playing) R.string.play else R.string.state_paused))
                .setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true)
                .addAction(action(if (playing) R.drawable.ic_widget_stop else R.drawable.ic_widget_mic, if (playing) R.string.pause else R.string.play, ACTION_TOGGLE))
                .addAction(action(R.drawable.ic_widget_check, R.string.stop, ACTION_STOP))
                .setStyle(Notification.MediaStyle().setMediaSession(PlayerHub.session(context).sessionToken).setShowActionsInCompactView(0, 1))
                .build()
        }
    }
}
