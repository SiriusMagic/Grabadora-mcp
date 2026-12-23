package com.zirakusa.grabadora

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zirakusa.grabadora.data.Ask
import com.zirakusa.grabadora.data.AskKind
import com.zirakusa.grabadora.data.Requests
import com.zirakusa.grabadora.mcp.ToolFailure

/**
 * When the AI asks for something, the phone shows a notification that only opens it in Grabadora, where the person reads it
 * whole and decides. It has no button that acts and carries only a number that means nothing outside: an app that reads
 * or presses notifications gets nowhere.
 */
object AskNotes {
    private const val CHANNEL = "requests"
    /** Apart from the recorder's own notifications: a made-up request number can't take one of them away. */
    private const val TAG = "ask"

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Keeps [ask] in the app, then tells the person; what can't be told is not kept (false: notifications are off). */
    fun propose(context: Context, ask: Ask): Boolean {
        val app = context.applicationContext
        if (!allowed(app)) return false
        val requests = Requests(SharedValues(app))
        val kept = requests.add(ask) ?: throw ToolFailure("TOO_MANY", "Too many requests: ${Requests.PENDING} may wait at once and ${Requests.RECENT} be made every ten minutes. Ask the person to answer the ones on the phone.")
        return post(app, kept).also { if (!it) requests.take(kept.id) }
    }

    private fun post(app: Context, ask: Ask): Boolean {
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, app.getString(R.string.requests_channel), NotificationManager.IMPORTANCE_HIGH))
        val n = ask.items.size
        val title = if (ask.kind == AskKind.RENAME) app.getString(R.string.ask_rename_title) else app.resources.getQuantityString(R.plurals.ask_transcribe_title, n, n)
        val hint = app.getString(R.string.ask_hint)
        val id = ask.id.hashCode()
        val review = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra(MainActivity.ASK, ask.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_mic).setContentTitle(title)
            .setContentText(hint).setStyle(NotificationCompat.BigTextStyle().bigText(hint)).setOnlyAlertOnce(true).setTimeoutAfter(Requests.LIFE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setContentIntent(review).build()
        return try { NotificationManagerCompat.from(app).notify(TAG, id, note); true } catch (_: SecurityException) { false }
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(TAG, id.hashCode())
}
