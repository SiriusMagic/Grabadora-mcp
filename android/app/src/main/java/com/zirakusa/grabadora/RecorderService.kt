package com.zirakusa.grabadora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.zirakusa.grabadora.data.Blocked
import com.zirakusa.grabadora.data.Format
import com.zirakusa.grabadora.data.Interruption
import com.zirakusa.grabadora.data.InterruptionEntry
import com.zirakusa.grabadora.data.InterruptionLog
import com.zirakusa.grabadora.data.Interruptions
import com.zirakusa.grabadora.data.Names
import com.zirakusa.grabadora.data.Origin
import com.zirakusa.grabadora.data.Reaction
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.ShortTakes
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.StopDoor
import com.zirakusa.grabadora.data.Waveform
import com.zirakusa.grabadora.data.WidgetLogic
import com.zirakusa.grabadora.ui.screens.interruptionText
import java.time.LocalDateTime

/**
 * Records: AAC in .m4a (or AMR in .amr) with the quality of Ajustes, into [Library]. A foreground service of type
 * microphone with its notification, so it keeps recording with the screen off. Only the person starts it: the red button,
 * the widget, the panel of the «Empezar a grabar» shortcut or another app's «record sound» request (always with the person
 * tapping). Never the AI. The notification only opens the panel: with buttons in it, any app allowed to read notifications
 * could press «Guardar» or «Reanudar». Where each recording was started and stopped is kept with it ([Origin]).
 *
 * Interruptions ([Interruptions], pure): a call or another app taking the microphone saves and stops; a short sound
 * taking the audio pauses and its end resumes; shutdown, a user switch and running out of space save and stop. The
 * person is told each time (a notice in the list and a notification), and it is kept in [InterruptionLog].
 */
class RecorderService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val library by lazy { Library(this) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var recorder: MediaRecorder? = null
    private var output: Library.Output? = null
    private var focus: AudioFocusRequest? = null
    private var origin: Origin? = null
    private var ticks = 0
    private val tick = object : Runnable {
        override fun run() {
            val r = recorder ?: return
            Session.sample(Waveform.level(runCatching { r.maxAmplitude }.getOrDefault(0)), now())
            ticks++
            if (ticks % 10 == 0 && inCall(ringing = false)) return interrupt(Interruption.CALL)
            if (ticks % 100 == 0 && Interruptions.runningOut(library.freeBytes())) return interrupt(Interruption.LOW_STORAGE)
            handler.postDelayed(this, Waveform.STEP_MS)
        }
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> interrupt(Interruption.FOCUS_LOST)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> interrupt(Interruption.FOCUS_PAUSED)
            AudioManager.AUDIOFOCUS_GAIN -> interrupt(Interruption.FOCUS_BACK)
        }
    }
    private val micWatch = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            val r = recorder ?: return
            if (Session.status != RecStatus.RECORDING) return
            val silenced = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) runCatching { r.activeRecordingConfiguration?.isClientSilenced }.getOrNull() else null
            if (Interruptions.micTaken(silenced, configs?.size ?: 0)) interrupt(Interruption.MIC_TAKEN)
        }
    }
    private val system = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { interrupt(Interruption.SHUTDOWN) }
    }
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent)
            ACTION_PAUSE -> pause(false)
            ACTION_RESUME -> resume()
            ACTION_MARK -> Session.mark(now())
            ACTION_STOP -> stop(null, StopDoor.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_DOOR) } ?: StopDoor.APP)
            ACTION_TAP -> if (recorder == null) stopIfIdle() else if (WidgetLogic.tapSaves(Session.run.elapsed(now()))) stop(null, StopDoor.WIDGET)
            ACTION_DISCARD -> discard()
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun stopIfIdle() { if (recorder == null) stopSelf() }

    private fun now() = SystemClock.elapsedRealtime()

    private fun inCall(ringing: Boolean): Boolean {
        val mode = runCatching { audio?.mode }.getOrNull() ?: return false
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || (ringing && mode == AudioManager.MODE_RINGTONE)
    }

    private fun start(intent: Intent) {
        if (recorder != null) return
        val maxBytes = intent.getLongExtra(EXTRA_MAX_BYTES, -1)
        val request = intent.getStringExtra(EXTRA_REQUEST)
        // This service isn't exported: only Grabadora writes these.
        val door = StartDoor.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_DOOR) } ?: return stopSelf()
        try { foreground() } catch (_: RuntimeException) { stopSelf(); return }   // no microphone permission, or not allowed now
        Interruptions.blocked(inCall(ringing = true), library.freeBytes())?.let { return refuse(it) }
        val settings = Settings(SharedValues(this))
        val format = settings.format
        val out = runCatching { library.create(Names.default(LocalDateTime.now()), format) }.getOrNull()
            ?: return fail()
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (format == Format.AMR) {
                r.setOutputFormat(MediaRecorder.OutputFormat.AMR_WB)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_WB)
                r.setAudioEncodingBitRate(Format.AMR_BITS)
                r.setAudioSamplingRate(Format.AMR_RATE)
            } else {
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(settings.quality.bitRate)
                r.setAudioSamplingRate(settings.sampleRate)
            }
            r.setAudioChannels(1)
            if (maxBytes > 0) r.setMaxFileSize(maxBytes)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) handler.post { interrupt(Interruption.SIZE_LIMIT) }
            }
            r.setOnErrorListener { _, _, _ -> handler.post { stop(null, StopDoor.SYSTEM) } }
            val descriptor = out.descriptor
            if (descriptor != null) r.setOutputFile(descriptor.fileDescriptor) else r.setOutputFile(out.file)
            r.prepare()
            r.start()
        } catch (_: Exception) { r.release(); library.abandon(out); return fail() }
        recorder = r; output = out; ticks = 0
        origin = Origin(door, System.currentTimeMillis(), app = intent.getStringExtra(EXTRA_APP).orEmpty(), label = intent.getStringExtra(EXTRA_LABEL).orEmpty())
        Session.begin(out.name, now(), request != null, request)
        watch(true)
        refresh()
        handler.post(tick)
    }

    private fun pause(byFocus: Boolean) {
        val r = recorder ?: return
        runCatching { r.pause() }.onSuccess { Session.pause(now(), byFocus); refresh() }
    }

    private fun resume() {
        val r = recorder ?: return
        Interruptions.blocked(inCall(ringing = false), library.freeBytes(), resuming = true)?.let { Session.refused = it; alert(blockedText(it)); return }
        runCatching { r.resume() }.onSuccess { Session.resume(now()); refresh() }
    }

    /** Something cut in: the rule in [Interruptions] says what to do; the person is told. */
    private fun interrupt(event: Interruption) {
        if (recorder == null) return
        when (Interruptions.react(event, Session.status == RecStatus.RECORDING, Session.status == RecStatus.PAUSED, Session.pausedByFocus)) {
            Reaction.SAVE_AND_STOP -> stop(event, StopDoor.INTERRUPTION)
            Reaction.PAUSE -> { pause(true); log(event, false); Session.interruption = event }
            Reaction.RESUME -> {
                resume()
                if (Session.status == RecStatus.RECORDING) { log(event, false); Session.interruption = event; alert(getString(interruptionText(event))) }
            }
            Reaction.NOTHING -> {}
        }
    }

    private fun log(event: Interruption, saved: Boolean) = InterruptionLog(SharedValues(this)).add(InterruptionEntry(event, System.currentTimeMillis(), saved))

    /** «✓», «Guardar» or an interruption: saves what was recorded (under a second nothing is kept). */
    private fun stop(reason: Interruption?, door: StopDoor) {
        val r = recorder ?: return finish()
        handler.removeCallbacks(tick)
        watch(false)
        val elapsed = Session.run.elapsed(now())
        val ok = runCatching { r.stop() }.isSuccess
        r.release(); recorder = null
        val out = output; output = null
        if (out != null && ok && !Interruptions.keep(elapsed)) {
            library.abandon(out)
            Session.finish(Ended.TOO_SHORT, null)
            log(reason ?: Interruption.TOO_SHORT, false)
            reason?.let { Session.interruption = it }
            alert(getString(interruptionText(reason ?: Interruption.TOO_SHORT)))
            return finish()
        }
        val from = origin?.copy(stop = door, stoppedAt = System.currentTimeMillis(), why = reason)
        val id = if (out != null && ok) runCatching { library.finish(out, elapsed, Session.markers, Session.levels.toFloatArray(), from) }.getOrNull() else null
        val saved = out != null && id != null
        if (!saved && out != null) library.abandon(out)
        // Before the list reloads: it finds the question already waiting.
        if (id != null && from != null && ShortTakes.asks(from.start, door, elapsed)) { ShortTakes(SharedValues(this)).add(id); askShort(elapsed) }
        if (saved) Session.finish(Ended.SAVED, (out.uri ?: out.file?.let(::fileUri))?.toString()) else Session.end(false)
        if (reason != null) { log(reason, saved); Session.interruption = reason; alert(getString(interruptionText(reason))) }
        finish()
    }

    private fun fileUri(file: java.io.File): Uri = FileProvider.getUriForFile(this, "$packageName.files", file)

    /** ✕ › «Descartar» (the person confirmed): nothing is kept. */
    private fun discard() {
        val r = recorder ?: return finish()
        handler.removeCallbacks(tick)
        watch(false)
        runCatching { r.stop() }
        r.release(); recorder = null
        output?.let(library::abandon); output = null
        Session.finish(Ended.DISCARDED, null)
        finish()
    }

    private fun refuse(why: Blocked) {
        Session.finish(Ended.DISCARDED, null)
        Session.refused = why
        alert(blockedText(why))
        finish()
    }

    private fun fail() { Session.end(false); finish() }

    private fun finish() {
        handler.removeCallbacks(tick)
        watch(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        RecordWidget.refresh(this)
        stopSelf()
    }

    override fun onDestroy() { if (recorder != null) stop(null, StopDoor.SYSTEM); super.onDestroy() }

    /** Starts or stops listening to calls, the audio focus, the microphone and the system while recording. */
    private fun watch(on: Boolean) {
        if (on == watching) return
        watching = on
        val am = audio ?: return
        if (on) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setWillPauseWhenDucked(false).setOnAudioFocusChangeListener(focusListener, handler).build()
            focus = request
            runCatching { am.requestAudioFocus(request) }
            runCatching { am.registerAudioRecordingCallback(micWatch, handler) }
            val filter = IntentFilter(Intent.ACTION_SHUTDOWN).apply { addAction(Intent.ACTION_USER_BACKGROUND) }
            ContextCompat.registerReceiver(this, system, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            focus?.let { runCatching { am.abandonAudioFocusRequest(it) } }; focus = null
            runCatching { am.unregisterAudioRecordingCallback(micWatch) }
            runCatching { unregisterReceiver(system) }
        }
    }

    private fun foreground() = ServiceCompat.startForeground(this, NOTIFICATION, notification(),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)

    private fun refresh() {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION, notification())
        RecordWidget.refresh(this)
    }

    private fun blockedText(why: Blocked) = getString(if (why == Blocked.IN_CALL) R.string.blocked_call else R.string.blocked_storage)

    /** A notification the person sees when something cut in or refused a recording. */
    private fun alert(text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(ALERTS, getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(ALERT, NotificationCompat.Builder(this, ALERTS).setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(R.string.app_name)).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(open()).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build())
    }

    /** A few seconds with the widget that maybe nobody meant: the notification opens Grabadora, which asks. It has no button that acts. */
    private fun askShort(elapsed: Long) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(ALERTS, getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT))
        val text = getString(R.string.short_notice, (elapsed / 1000).toInt())
        nm.notify(SHORT, NotificationCompat.Builder(this, ALERTS).setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(R.string.short_title)).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(this, SHORT, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
    }

    /** Opens the recording panel (over the lock screen too: only the panel, never the list). */
    private fun open() = PendingIntent.getActivity(this, 0, Intent(this, RecordPanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        val paused = Session.status == RecStatus.PAUSED
        val state = when {
            paused && Session.pausedByFocus -> getString(R.string.state_paused_focus)
            paused -> getString(R.string.state_paused)
            else -> getString(R.string.state_recording)
        }
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(Session.name.ifEmpty { getString(R.string.app_name) })
            .setContentText(getString(R.string.recording_open, state))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(!paused).setUsesChronometer(!paused).setWhen(System.currentTimeMillis() - Session.run.elapsed(now())).build()
    }

    companion object {
        const val ACTION_START = "com.zirakusa.grabadora.action.START"
        const val ACTION_PAUSE = "com.zirakusa.grabadora.action.PAUSE"
        const val ACTION_RESUME = "com.zirakusa.grabadora.action.RESUME"
        const val ACTION_MARK = "com.zirakusa.grabadora.action.MARK"
        const val ACTION_STOP = "com.zirakusa.grabadora.action.STOP"
        /** The widget's tap while recording: saves, except in the first second. */
        const val ACTION_TAP = "com.zirakusa.grabadora.action.TAP"
        /** ✕ › «Descartar»: stops without keeping anything. */
        const val ACTION_DISCARD = "com.zirakusa.grabadora.action.DISCARD"
        const val EXTRA_MAX_BYTES = "max_bytes"
        /** Where the tap was: a [StartDoor] or a [StopDoor]. */
        const val EXTRA_DOOR = "door"
        /** «Grabar para otra app»: the request, and the app that made it. */
        const val EXTRA_REQUEST = "request"
        const val EXTRA_APP = "app"
        const val EXTRA_LABEL = "label"
        const val CHANNEL = "recording"
        const val ALERTS = "alerts"
        private const val NOTIFICATION = 11
        private const val ALERT = 12
        const val SHORT = 13

        /** From a screen the person is looking at (Android asks that for a microphone service). */
        fun send(context: Context, action: String, door: StopDoor = StopDoor.APP) {
            context.startService(Intent(context, RecorderService::class.java).setAction(action).putExtra(EXTRA_DOOR, door.key))
        }

        fun start(context: Context, door: StartDoor) = start(context, door) {}
        private fun start(context: Context, door: StartDoor, more: Intent.() -> Unit) =
            ContextCompat.startForegroundService(context, Intent(context, RecorderService::class.java).setAction(ACTION_START).putExtra(EXTRA_DOOR, door.key).apply(more))

        fun startForApp(context: Context, maxBytes: Long?, request: String, app: String, label: String) = start(context, StartDoor.OTHER_APP) {
            putExtra(EXTRA_MAX_BYTES, maxBytes ?: -1L); putExtra(EXTRA_REQUEST, request); putExtra(EXTRA_APP, app); putExtra(EXTRA_LABEL, label)
        }
    }
}
