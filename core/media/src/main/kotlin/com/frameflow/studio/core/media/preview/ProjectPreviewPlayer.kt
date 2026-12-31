package com.frameflow.studio.core.media.preview

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MultipleInputVideoGraph
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.withoutVideoPrewarming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * What the preview is doing. [failed] is true when the media could not be played; [layered] when
 * the composition stacks several picture layers (a transition), which some phones cannot play.
 */
data class PreviewState(
    val isPlaying: Boolean = false,
    val positionUs: Long = 0,
    val durationUs: Long = 0,
    val ready: Boolean = false,
    val failed: Boolean = false,
    val layered: Boolean = false,
)

/** Plays a project's composition. Use from the main thread. */
@OptIn(UnstableApi::class)
interface PreviewPlayer {
    val state: StateFlow<PreviewState>

    /**
     * The player to show on a surface, null until there is something to play. It is replaced by a
     * new one when a composition needs another video graph, as one with layers always does, so a
     * surface follows this flow.
     */
    val player: StateFlow<Player?>

    /**
     * Plays [composition] from [startUs], playing on if the preview was playing; null clears the
     * preview (nothing left to play).
     */
    fun setComposition(composition: Composition?, startUs: Long = 0)

    /** Silences the preview, or gives it its sound back; a new player keeps the choice. */
    fun setMuted(muted: Boolean)

    fun play()

    fun pause()

    fun seekTo(positionUs: Long)

    fun release()
}

/** Makes a [PreviewPlayer] for one editor screen; the screen releases it. */
fun interface PreviewPlayerFactory {
    fun create(): PreviewPlayer
}

/**
 * [PreviewPlayer] on Media3's [CompositionPlayer]. Create it on the main thread.
 *
 * A composition player keeps the video graph it was built with, and cannot take a sequence away
 * from it, so a new one is made whenever the sequences change shape (their track types, in
 * order): one input's graph for a single picture layer, Media3's multiple-input graph for layers.
 * A player for layers is made for each composition, too: without video pre-warming (see
 * [builder]), Media3 1.11.1 lets the picture graph go with the first sequence's video renderer
 * whenever the player lets its sequences go, and never makes it again, so a second composition
 * would play on a graph that is gone.
 *
 * Each player leaves a few lines in the log (tag FfPreview): when it is made and goes, the size of
 * the surface it is given, when it is first ready and first draws, and why it fails; never one for
 * each edit of a single picture layer. Enough to tell a stage that stays black apart without a
 * debugger.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
class ProjectPreviewPlayer(context: Context) : PreviewPlayer {

    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PreviewState())
    private val _player = MutableStateFlow<CompositionPlayer?>(null)
    private var shape: List<Set<Int>>? = null
    private var ticker: Job? = null
    private var hasComposition = false
    private var layered = false
    private var muted = false
    private var readyLogged = false
    private var frameLogged = false

    override val state: StateFlow<PreviewState> = _state.asStateFlow()

    override val player: StateFlow<Player?> = _player.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            note(player, events)
            publish()
            if (player.isPlaying) startTicker() else stopTicker()
        }

        override fun onPlayerError(error: PlaybackException) {
            publish()
        }
    }

    override fun setComposition(composition: Composition?, startUs: Long) {
        val current = _player.value
        if (composition == null) {
            hasComposition = false
            current?.pause()
            current?.stop()
            stopTicker()
            _state.value = PreviewState()
            return
        }
        val newShape = composition.sequences.map { it.trackTypes }
        layered = composition.sequences.count { C.TRACK_TYPE_VIDEO in it.trackTypes } > 1
        val playing = current?.playWhenReady == true
        // Layers take a new player for each composition (see the class).
        val target = if (current != null && newShape == shape && !layered) current else replace(current, layered)
        shape = newShape
        hasComposition = true
        target.setComposition(composition, startUs / 1_000)
        // A new player plays on, as a kept one does.
        target.playWhenReady = playing
        target.prepare()
        publish()
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        _player.value?.volume = volume()
    }

    override fun play() {
        val current = _player.value ?: return
        if (!hasComposition) return
        if (current.playbackState == Player.STATE_ENDED) current.seekTo(0)
        current.play()
    }

    override fun pause() {
        _player.value?.pause()
    }

    override fun seekTo(positionUs: Long) {
        val current = _player.value ?: return
        if (!hasComposition) return
        current.seekTo(positionUs.coerceAtLeast(0) / 1_000)
        publish()
    }

    override fun release() {
        stopTicker()
        scope.cancel()
        _player.value?.let { Log.i(TAG, "${name(it)} released with its screen") }
        _player.value?.let(::dispose)
        _player.value = null
    }

    /** A new player for compositions of one shape, published before [old] goes. */
    private fun replace(old: CompositionPlayer?, layered: Boolean): CompositionPlayer {
        stopTicker()
        val created = builder(context, layered).build()
        created.addListener(listener)
        created.volume = volume()
        Log.i(TAG, "${name(created)} made for ${if (layered) "several picture layers" else "one picture layer"}${old?.let { "; ${name(it)} released" }.orEmpty()}")
        readyLogged = false
        frameLogged = false
        _player.value = created
        old?.let(::dispose)
        return created
    }

    /**
     * Lets [player] go, its sequences stopped first. Media3 1.11.1 releases a player's sequences one
     * by one, and without video pre-warming (layers) the first one's video renderer takes the shared
     * picture graph with it while a later sequence's decoder is still writing into the graph's
     * surface: that decoder fails, and its buffers can be freed while they are being filled, which
     * ends the app (CI run 104). Stopping releases every decoder first, while the graph is there.
     */
    private fun dispose(player: CompositionPlayer) {
        player.removeListener(listener)
        player.stop()
        player.release()
    }

    private fun volume(): Float = if (muted) 0f else 1f

    /** The log's lines for the current player's [events]: its surface, first ready, first frame, failure. */
    private fun note(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_SURFACE_SIZE_CHANGED)) {
            Log.i(TAG, "${name(player)}: surface ${player.surfaceSize.width}x${player.surfaceSize.height}")
        }
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_READY && !readyLogged) {
            readyLogged = true
            Log.i(TAG, "${name(player)}: ready")
        }
        if (events.contains(Player.EVENT_RENDERED_FIRST_FRAME) && !frameLogged) {
            frameLogged = true
            Log.i(TAG, "${name(player)}: first frame drawn")
        }
        if (events.contains(Player.EVENT_PLAYER_ERROR)) {
            player.playerError?.let { Log.w(TAG, "${name(player)} failed: ${it.errorCodeName}", it) }
        }
    }

    private fun name(player: Player): String = "preview player ${Integer.toHexString(System.identityHashCode(player))}"

    private fun publish() {
        val current = _player.value ?: return
        if (!hasComposition) return
        val duration = current.duration
        _state.value = PreviewState(
            isPlaying = current.isPlaying,
            positionUs = current.currentPosition * 1_000,
            durationUs = if (duration == C.TIME_UNSET) 0 else duration * 1_000,
            ready = current.playbackState == Player.STATE_READY || current.playbackState == Player.STATE_ENDED,
            failed = current.playerError != null,
            layered = layered,
        )
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                publish()
                delay(TICK_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    internal companion object {
        private const val TICK_MS = 33L
        private const val TAG = "FfPreview"

        /**
         * A player for one shape of composition: Media3's defaults for one picture layer; for
         * layers, the multiple-input graph and no video pre-warming, without which a layer stops
         * at its first change of clip (and with which a player plays one composition only).
         */
        fun builder(context: Context, layered: Boolean): CompositionPlayer.Builder =
            CompositionPlayer.Builder(context).apply {
                if (layered) {
                    setVideoGraphFactory(MultipleInputVideoGraph.Factory())
                    withoutVideoPrewarming()
                }
            }
    }
}
