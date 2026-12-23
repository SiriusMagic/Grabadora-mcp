package com.zirakusa.grabadora.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.grabadora.data.KeyValues
import com.zirakusa.grabadora.data.Format
import com.zirakusa.grabadora.data.Quality
import com.zirakusa.grabadora.data.SearchHistory
import com.zirakusa.grabadora.data.Source
import com.zirakusa.grabadora.data.Tabs
import com.zirakusa.grabadora.data.Recording
import com.zirakusa.grabadora.data.Search
import com.zirakusa.grabadora.data.Selection
import com.zirakusa.grabadora.data.Settings
import com.zirakusa.grabadora.data.ShortTakes
import com.zirakusa.grabadora.data.StartDoor
import com.zirakusa.grabadora.data.TranscriptInfo
import com.zirakusa.grabadora.data.TranscriptStore
import com.zirakusa.grabadora.ui.theme.Accent
import com.zirakusa.grabadora.ui.theme.ThemeMode
import java.time.ZoneId

/** Pages over the list. */
enum class Page { LIST, PLAYER, SETTINGS }

/** The dialogs of selection mode. */
enum class Dialog { RENAME, DELETE, DETAILS }

/** What went wrong, said on the list above the red button until the next try («Estados y errores»: never only a toast). */
enum class Notice { RECORD_FAILED, MIC_DENIED, PLAY_IN_CALL }

/**
 * The only owner of what the screens show: the recordings, the search, selection mode and its dialogs, the recording
 * being played and the settings. The live recording is [com.zirakusa.grabadora.Session]. The screens only read and call.
 */
class RecState(values: KeyValues, val zone: ZoneId = ZoneId.systemDefault()) {
    private val settings = Settings(values)
    private val transcripts = TranscriptStore(values)
    private val searches = SearchHistory(values)
    /** Bumped when Arka writes (progress, text), so the player reads the store again. */
    var transcriptsVersion by mutableIntStateOf(0)
    /** «¿Borrar la grabación?» before «Borrar y enviar a Notas». */
    var askDeleteToNotes by mutableStateOf(false)

    fun transcript(id: Long): TranscriptInfo = transcriptsVersion.let { transcripts.get(id) }

    /** What the AI asked, to read and decide here. */
    val asks = AskDesk(values)
    private val shorts = ShortTakes(values)
    /** A few seconds recorded with the widget, waiting for «Conservar» or «Descartar». */
    var shortTake by mutableStateOf<Recording?>(null); private set
    fun endShort(id: Long) { shorts.done(id); shortTake = pendingShort() }
    private fun pendingShort() = shorts.all().firstNotNullOfOrNull { id -> recordings.firstOrNull { it.id == id } }

    /** Ajustes opens on «Conexión IPC con Gateway Hub» (from the notification Arka's request leaves). */
    var openHub by mutableStateOf(false)
    /** Which red button was tapped last (it is kept with the recording: [com.zirakusa.grabadora.data.Origin]). */
    var door = StartDoor.APP

    var page by mutableStateOf(Page.LIST)
    var recordings by mutableStateOf(emptyList<Recording>()); private set
    /** The phone's list has been read once (until then the list shows its silhouette, not «Sin grabaciones»). */
    var loaded by mutableStateOf(false); private set
    /** The list could not be read and nothing is shown yet: the screen says so, with Reintentar. */
    var loadFailed by mutableStateOf(false); private set
    var notice by mutableStateOf<Notice?>(null)
    /** The open recording can't be played (deleted meanwhile, damaged): the player says so, with Volver and Reintentar. */
    var playFailed by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    /** «Búsquedas recientes» (up to 10, only on the phone). */
    var history by mutableStateOf(searches.all()); private set
    /** The source tab shown («Grabaciones», «Otras grabadoras»); the bar is hidden when there is only one. */
    var tab by mutableStateOf(Source.OWN)
    val tabs get() = Tabs.of(recordings)
    /** The tab's recordings; a search looks in every tab. */
    val shown get() = if (query.isNotBlank()) Search.filter(recordings, query)
        else Tabs.pick(recordings, tab.takeIf { it in tabs } ?: Source.OWN)
    /** The row showing its mini-player (one at a time); a second tap on it opens the full player. */
    var expanded by mutableStateOf<Long?>(null)
    /** The row swiped open (Renombrar / Eliminar), and the one its dialog acts on. */
    var swiped by mutableStateOf<Long?>(null)
    var target by mutableStateOf<Recording?>(null)
    /** What the dialogs act on: the swiped row, or the selection. */
    val acting get() = target?.let { listOf(it) } ?: picked
    var selection by mutableStateOf(Selection.NONE)
    var dialog by mutableStateOf<Dialog?>(null)
    /** «Grabadora necesita el micrófono…», shown before Android's own question. */
    var askMic by mutableStateOf(false)
    /** «Empezar a grabar» from outside: the panel is open, ready; only the person's tap on the big button records. */
    var ready by mutableStateOf(false)
    /** «Grabaciones anteriores»: the person let Grabadora see the recordings made before reinstalling. */
    var olderAllowed by mutableStateOf(false)

    var current by mutableStateOf<Recording?>(null); private set
    var wave by mutableStateOf<FloatArray?>(null)
    var position by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f); private set

    var format by mutableStateOf(settings.format); private set
    var quality by mutableStateOf(settings.quality); private set
    var sampleRate by mutableIntStateOf(settings.sampleRate); private set
    var themeMode by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == settings.theme } ?: ThemeMode.SYSTEM); private set
    var accent by mutableStateOf(Accent.entries.firstOrNull { it.name == settings.accent } ?: Accent.ROJO); private set

    /** The phone's recordings, newest first; selection and the player follow renames and deletions. */
    fun show(list: List<Recording>) {
        recordings = Search.sorted(list); loaded = true; loadFailed = false
        selection = selection.keep(recordings)
        shortTake = pendingShort()
        if (expanded != null && recordings.none { it.id == expanded }) expanded = null
        current = current?.let { c -> recordings.firstOrNull { it.id == c.id } ?: recordings.firstOrNull { it.uri == c.uri } ?: c }
    }

    /** Reading the list failed: with nothing shown yet the screen says so; otherwise the last list stays. */
    fun showFailed() { if (!loaded) loadFailed = true }

    fun open(r: Recording) {
        val same = current?.id == r.id || expanded == r.id
        current = r; wave = null; playFailed = false; page = Page.PLAYER; expanded = r.id
        if (!same) { position = 0; playing = false }
    }
    /** Back to the list; the recording keeps playing (in the background, with its notification) until paused. */
    /** New flags for [r], shown at once (the activity keeps them). */
    fun setMarkers(r: Recording, markers: List<Long>) {
        val next = r.copy(markers = markers)
        recordings = recordings.map { if (it.id == r.id) next else it }
        if (current?.id == r.id) current = next
    }
    fun closePlayer() { askDeleteToNotes = false; page = Page.LIST }

    /** A tap: in selection mode it picks or unpicks; otherwise the caller opens the recording (true). */
    fun tap(r: Recording): Boolean {
        if (!selection.on) return true
        selection = selection.toggle(r.id)
        return false
    }

    /** What a tap on a row does outside selection mode: show its mini-player, or (already shown) open the player. */
    enum class RowTap { PREVIEW, OPEN, NONE }
    fun rowTap(r: Recording): RowTap {
        swiped = null
        if (!tap(r)) return RowTap.NONE
        if (expanded == r.id) return RowTap.OPEN
        expanded = r.id; position = 0; playing = false
        return RowTap.PREVIEW
    }
    fun longPress(r: Recording) { swiped = null; selection = if (selection.on) selection.toggle(r.id) else selection.start(r.id) }
    fun selectAll() { selection = selection.toggleAll(shown) }
    fun endSelection() { selection = Selection.NONE; dialog = null; target = null }
    /** Renombrar or Eliminar from a swiped row. */
    fun act(r: Recording, d: Dialog) { target = r; swiped = null; dialog = d }
    val picked get() = selection.picked(recordings)

    fun closeSearch() { rememberSearch(); searching = false; query = "" }
    fun rememberSearch() { if (query.isNotBlank()) history = searches.add(query) }
    fun forgetSearches() { history = searches.clear() }

    fun changeSpeed(value: Float) { speed = value.coerceIn(SPEEDS.first(), SPEEDS.last()) }
    /** Skips by [delta] (−10 s / +10 s) without leaving the recording. */
    fun skipped(delta: Long): Long = (position + delta).coerceIn(0, current?.durationMs ?: 0)

    fun changeFormat(f: Format) { format = f; settings.format = f }
    fun changeQuality(q: Quality) { quality = q; settings.quality = q }
    fun changeSampleRate(rate: Int) { if (rate in Settings.RATES) { sampleRate = rate; settings.sampleRate = rate } }
    fun changeTheme(mode: ThemeMode) { themeMode = mode; settings.theme = mode.name }
    fun changeAccent(a: Accent) { accent = a; settings.accent = a.name }

    companion object { val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f) }
}
