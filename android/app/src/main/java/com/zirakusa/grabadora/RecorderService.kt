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
import com.zirakusa.grabadora.data.Reaction
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.Waveform
import com.zirakusa.grabadora.data.WidgetLogic
import com.zirakusa.grabadora.ui.screens.interruptionText
import java.time.LocalDateTime

/**
 * Records: AAC in .m4a (or AMR in .amr) with the quality of Ajustes, into [Library]. A foreground service of type
 * microphone with its notification (Pausar/Reanudar, Guardar), so it keeps recording with the screen off. Only the
 * person starts it: the red button, the widget, the «Empezar a grabar» shortcut or another app's «record sound» request
 * (always with the person tapping). Never the AI.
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
            ACTION_START -> start(intent.getStringExtra(EXTRA_NAME), intent.getLongExtra(EXTRA_MAX_BYTES, -1), intent.getBooleanExtra(EXTRA_FOR_APP, false))
            ACTION_PAUSE -> pause(false)
            ACTION_RESUME -> resume()
            ACTION_MARK -> Session.mark(now())
            ACTION_STOP -> stop(null)
            ACTION_TAP -> if (recorder == null) stopIfIdle() else if (WidgetLogic.tapSaves(Session.run.elapsed(now()))) stop(null)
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

    private fun start(requested: String?, maxBytes: Long, forApp: Boolean) {
        if (recorder != null) return
        try { foreground() } catch (_: RuntimeException) { stopSelf(); return }   // no microphone permission, or not allowed now
        Interruptions.blocked(inCall(ringing = true), library.freeBytes())?.let { return refuse(it) }
        val settings = Settings(SharedValues(this))
        val format = settings.format
        val out = runCatching { library.create(Names.clean(requested.orEmpty()) ?: Names.default(LocalDateTime.now()), format) }.getOrNull()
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
            r.setOnErrorListener { _, _, _ -> handler.post { stop(null) } }
            val descriptor = out.descriptor
            if (descriptor != null) r.setOutputFile(descriptor.fileDescriptor) else r.setOutputFile(out.file)
            r.prepare()
            r.start()
        } catch (_: Exception) { r.release(); library.abandon(out); return fail() }
        recorder = r; output = out; ticks = 0
        Session.begin(out.name, now(), forApp)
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
            Reaction.SAVE_AND_STOP -> stop(event)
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
    private fun stop(reason: Interruption?) {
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
        val saved = out != null && ok && runCatching { library.finish(out, elapsed, Session.markers, Session.levels.toFloatArray()) }.isSuccess
        if (!saved && out != null) library.abandon(out)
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

    override fun onDestroy() { if (recorder != null) stop(null); super.onDestroy() }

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
            .setContentText(state)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(!paused).setUsesChronometer(!paused).setWhen(System.currentTimeMillis() - Session.run.elapsed(now()))
            .addAction(0, getString(if (paused) R.string.resume else R.string.pause), action(if (paused) ACTION_RESUME else ACTION_PAUSE))
            .addAction(0, getString(R.string.save), action(ACTION_STOP)).build()
    }

    private fun action(name: String) = PendingIntent.getService(this, name.hashCode(), Intent(this, RecorderService::class.java).setAction(name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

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
        const val EXTRA_NAME = "name"
        const val EXTRA_MAX_BYTES = "max_bytes"
        const val EXTRA_FOR_APP = "for_app"
        const val CHANNEL = "recording"
        const val ALERTS = "alerts"
        private const val NOTIFICATION = 11
        private const val ALERT = 12

        /** From a screen the person is looking at (Android asks that for a microphone service). */
        fun send(context: Context, action: String) = send(context, Intent(context, RecorderService::class.java).setAction(action))

        fun send(context: Context, intent: Intent) {
            if (intent.action == ACTION_START) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
        }

        fun startForApp(context: Context, maxBytes: Long?) = send(context, Intent(context, RecorderService::class.java).setAction(ACTION_START)
            .putExtra(EXTRA_FOR_APP, true).putExtra(EXTRA_MAX_BYTES, maxBytes ?: -1L))
    }
}
