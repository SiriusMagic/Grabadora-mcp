package com.zirakusa.grabadora

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.zirakusa.grabadora.data.PlayEvent
import com.zirakusa.grabadora.data.PlayReaction
import com.zirakusa.grabadora.data.PlayRules
import com.zirakusa.grabadora.data.Recording

/**
 * The one player of the app, for the mini-player in the list, the full player and the background: it keeps playing
 * with the screen off ([PlaybackService], a media notification) and answers the headset (a [MediaSession]: play/pause,
 * next and previous recording). It pauses when the headphones are unplugged and when another sound takes the audio,
 * and never plays during a call. The rules are [PlayRules] (pure).
 */
object PlayerHub {
    var current by mutableStateOf<Recording?>(null); private set
    var playing by mutableStateOf(false); private set
    /** Goes up each time playing was refused because of a call, so the screen can say so. */
    var refusedInCall by mutableIntStateOf(0); private set
    var speed = 1f; private set
    private var queue: List<Recording> = emptyList()
    /** The application's context (it lives as long as the process); weak so nothing ever holds a screen. */
    private var appRef: java.lang.ref.WeakReference<Context>? = null
    private var app: Context?
        get() = appRef?.get()
        set(value) { appRef = value?.let { java.lang.ref.WeakReference(it) } }
    private var playback: Playback? = null
    private var session: MediaSession? = null
    private var focus: AudioFocusRequest? = null
    private var pausedByFocus = false
    private var noisyOn = false
    private val main = Handler(Looper.getMainLooper())

    val position: Long get() = playback?.position ?: 0L

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { event(PlayEvent.NOISY) }
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> event(PlayEvent.FOCUS_LOST)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> event(PlayEvent.FOCUS_PAUSED)
            AudioManager.AUDIOFOCUS_GAIN -> event(PlayEvent.FOCUS_BACK)
        }
    }

    private fun audio() = app?.getSystemService(AudioManager::class.java)

    private fun inCall(): Boolean = when (runCatching { audio()?.mode }.getOrNull()) {
        AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_RINGTONE -> true
        else -> false
    }

    /** Loads [r] (the list it belongs to, newest first, is for the headset's next/previous). False if it can't be played. */
    fun open(context: Context, r: Recording, list: List<Recording> = queue): Boolean {
        app = context.applicationContext
        queue = list
        if (current?.id == r.id && playback != null) { current = r; return true }
        val p = playback ?: Playback { ended() }.also { playback = it }
        val ok = p.open(context.applicationContext, r.uri.toUri())
        current = r
        playing = false
        update()
        return ok
    }

    /** Plays the loaded recording at [speed]. False when refused (a call, or Android gave no audio). */
    fun play(speed: Float = this.speed): Boolean {
        val context = app ?: return false
        if (current == null) return false
        this.speed = speed
        if (!PlayRules.canPlay(inCall())) { refusedInCall++; return false }
        if (!requestFocus()) { refusedInCall++; return false }
        playback?.play(speed)
        playing = true; pausedByFocus = false
        if (!noisyOn) {
            ContextCompat.registerReceiver(context, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyOn = true
        }
        runCatching { ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java)) }
        update()
        return true
    }

    fun pause(byFocus: Boolean = false) {
        playback?.pause(); playing = false; pausedByFocus = byFocus
        update()
    }

    fun toggle() { if (playing) pause() else play() }
    fun seek(ms: Long) { playback?.seek(ms); update() }
    fun changeSpeed(value: Float) { speed = value; playback?.speed(value) }

    /** Stops and forgets the recording (closing it, deleting it, «Detener» in the notification). */
    fun stop() {
        playback?.release(); playback = null
        playing = false; current = null; pausedByFocus = false
        val context = app
        if (context != null) {
            if (noisyOn) { runCatching { context.unregisterReceiver(noisy) }; noisyOn = false }
            focus?.let { f -> runCatching { audio()?.abandonAudioFocusRequest(f) } }; focus = null
            context.stopService(Intent(context, PlaybackService::class.java))
        }
        session?.isActive = false
    }

    /** Headset «next» / «previous». */
    fun skip(forward: Boolean) {
        val c = current ?: return
        val context = app ?: return
        if (!forward && PlayRules.restartFirst(position)) { seek(0); return }
        val ids = queue.map { it.id }
        val to = (if (forward) PlayRules.next(ids, c.id) else PlayRules.previous(ids, c.id))?.let { id -> queue.first { it.id == id } } ?: return
        val was = playing
        playback?.release(); playback = null
        if (open(context, to) && was) play()
    }

    private fun ended() { playing = false; playback?.seek(0); update() }

    private fun event(e: PlayEvent) = main.post {
        when (PlayRules.react(e, playing, pausedByFocus)) {
            PlayReaction.PAUSE -> pause(byFocus = e == PlayEvent.FOCUS_PAUSED)
            PlayReaction.RESUME -> play()
            PlayReaction.NOTHING -> {}
        }
    }

    private fun requestFocus(): Boolean {
        val am = audio() ?: return true
        val request = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener(focusListener, main).build().also { focus = it }
        return runCatching { am.requestAudioFocus(request) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_GRANTED) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    /** The media session the headset and the notification talk to. */
    fun session(context: Context): MediaSession = session ?: MediaSession(context.applicationContext, "Grabadora").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() { play() }
            override fun onPause() { pause() }
            override fun onStop() { stop() }
            override fun onSkipToNext() { skip(true) }
            override fun onSkipToPrevious() { skip(false) }
            override fun onSeekTo(pos: Long) { seek(pos) }
        }, main)
    }.also { session = it }

    private fun update() {
        val context = app ?: return
        val s = session(context)
        val r = current
        s.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, if (playing) speed else 0f).build())
        if (r != null) s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, r.name)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, r.durationMs).build())
        s.isActive = r != null
        PlaybackService.refresh(context)
    }
}
