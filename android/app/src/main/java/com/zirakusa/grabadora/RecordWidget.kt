package com.zirakusa.grabadora

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.zirakusa.grabadora.data.WidgetFace
import com.zirakusa.grabadora.data.WidgetLogic

/**
 * The record widget (2×1). A tap starts recording (through [RecordFromWidgetActivity], so Android sees the person's
 * tap); while recording it shows the clock and a tap saves (not in the first second); then «Guardada» for two seconds. Under five
 * seconds, Grabadora also tells the person and asks whether to keep it ([com.zirakusa.grabadora.data.ShortTakes]).
 * The rule of what it shows is [WidgetLogic] (pure).
 */
class RecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private val main = Handler(Looper.getMainLooper())

        /** Repaints every record widget with the recorder's state now. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, RecordWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val face = WidgetLogic.face(Session.status == RecStatus.RECORDING, Session.status == RecStatus.PAUSED, Session.savedAt, System.currentTimeMillis())
            manager.updateAppWidget(ids, views(app, face))
            if (face == WidgetFace.SAVED) main.postDelayed({ refresh(app) }, WidgetLogic.SAVED_MS + 100)
        }

        private fun views(context: Context, face: WidgetFace) = RemoteViews(context.packageName, R.layout.widget_record).apply {
            val busy = face == WidgetFace.RECORDING || face == WidgetFace.PAUSED
            setImageViewResource(R.id.widget_icon, when (face) {
                WidgetFace.IDLE -> R.drawable.ic_widget_mic
                WidgetFace.SAVED -> R.drawable.ic_widget_check
                else -> R.drawable.ic_widget_stop
            })
            setContentDescription(R.id.widget_icon, context.getString(if (busy) R.string.save else R.string.record))
            setViewVisibility(R.id.widget_clock, if (busy) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_label, if (busy) View.GONE else View.VISIBLE)
            setTextViewText(R.id.widget_label, context.getString(if (face == WidgetFace.SAVED) R.string.widget_saved else R.string.record))
            if (busy) setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() - Session.run.elapsed(SystemClock.elapsedRealtime()), null,
                face == WidgetFace.RECORDING)
            val tap = if (busy) PendingIntent.getService(context, 1, Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_TAP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            else PendingIntent.getActivity(context, 2, Intent(context, RecordFromWidgetActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setOnClickPendingIntent(R.id.widget_root, tap)
        }
    }
}
