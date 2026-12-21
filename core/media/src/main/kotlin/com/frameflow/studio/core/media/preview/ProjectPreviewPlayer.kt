package com.frameflow.studio.core.media.preview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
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

/** What the preview is doing. [failed] is true when the media could not be played. */
data class PreviewState(
    val isPlaying: Boolean = false,
    val positionUs: Long = 0,
    val durationUs: Long = 0,
    val ready: Boolean = false,
    val failed: Boolean = false,
)

/** Plays a project's composition. Use from the main thread. */
@OptIn(UnstableApi::class)
interface PreviewPlayer {
    val state: StateFlow<PreviewState>

    /** The player to show on a surface. */
    val player: Player

    /** Plays [composition] from [startUs]; null clears the preview (nothing left to play). */
    fun setComposition(composition: Composition?, startUs: Long = 0)

    fun play()

    fun pause()

    fun seekTo(positionUs: Long)

    fun release()
}

/** Makes a [PreviewPlayer] for one editor screen; the screen releases it. */
fun interface PreviewPlayerFactory {
    fun create(): PreviewPlayer
}

/** [PreviewPlayer] on Media3's [CompositionPlayer]. Create it on the main thread. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
class ProjectPreviewPlayer(context: Context) : PreviewPlayer {

    private val compositionPlayer = CompositionPlayer.Builder(context.applicationContext).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PreviewState())
    private var ticker: Job? = null
    private var hasComposition = false

    override val state: StateFlow<PreviewState> = _state.asStateFlow()

    override val player: Player get() = compositionPlayer

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            if (player.isPlaying) startTicker() else stopTicker()
        }

        override fun onPlayerError(error: PlaybackException) {
            publish()
        }
    }

    init {
        compositionPlayer.addListener(listener)
    }

    override fun setComposition(composition: Composition?, startUs: Long) {
        if (composition == null) {
            hasComposition = false
            compositionPlayer.pause()
            compositionPlayer.stop()
            stopTicker()
            _state.value = PreviewState()
            return
        }
        hasComposition = true
        compositionPlayer.setComposition(composition, startUs / 1_000)
        compositionPlayer.prepare()
        publish()
    }

    override fun play() {
        if (!hasComposition) return
        if (compositionPlayer.playbackState == Player.STATE_ENDED) compositionPlayer.seekTo(0)
        compositionPlayer.play()
    }

    override fun pause() {
        compositionPlayer.pause()
    }

    override fun seekTo(positionUs: Long) {
        if (!hasComposition) return
        compositionPlayer.seekTo(positionUs.coerceAtLeast(0) / 1_000)
        publish()
    }

    override fun release() {
        stopTicker()
        scope.cancel()
        compositionPlayer.removeListener(listener)
        compositionPlayer.release()
    }

    private fun publish() {
        if (!hasComposition) return
        val duration = compositionPlayer.duration
        _state.value = PreviewState(
            isPlaying = compositionPlayer.isPlaying,
            positionUs = compositionPlayer.currentPosition * 1_000,
            durationUs = if (duration == C.TIME_UNSET) 0 else duration * 1_000,
            ready = compositionPlayer.playbackState == Player.STATE_READY ||
                compositionPlayer.playbackState == Player.STATE_ENDED,
            failed = compositionPlayer.playerError != null,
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

    private companion object {
        const val TICK_MS = 33L
    }
}
