package com.frameflow.studio.core.testing

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import com.frameflow.studio.core.media.preview.PreviewPlayer
import com.frameflow.studio.core.media.preview.PreviewState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Records what a screen asks of its preview. [state] can be set to act as the player
 * reporting progress. There is no Media3 [player] behind it: it stays null.
 */
@OptIn(UnstableApi::class)
class FakePreviewPlayer : PreviewPlayer {
    /** Every composition handed over, in order; null means the preview was cleared. */
    val compositions = mutableListOf<Composition?>()

    /** The start position given with each of [compositions]. */
    val startPositions = mutableListOf<Long>()
    val seeks = mutableListOf<Long>()
    var released = false
        private set

    override val state = MutableStateFlow(PreviewState())

    override val player = MutableStateFlow<Player?>(null)

    /** Whether the preview was last asked to be silent. */
    var muted = false
        private set

    /** Whether a composition handed over is ready at once; when false, [state] stays not ready until a test makes it so. */
    var readyOnLoad = true

    private val hasComposition: Boolean get() = compositions.lastOrNull() != null

    override fun setComposition(composition: Composition?, startUs: Long) {
        compositions += composition
        startPositions += startUs
        state.value = if (composition == null) PreviewState() else PreviewState(positionUs = startUs, ready = readyOnLoad)
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
    }

    override fun play() {
        if (hasComposition) state.update { it.copy(isPlaying = true) }
    }

    override fun pause() {
        state.update { it.copy(isPlaying = false) }
    }

    override fun seekTo(positionUs: Long) {
        if (!hasComposition) return
        seeks += positionUs
        state.update { it.copy(positionUs = positionUs) }
    }

    override fun release() {
        released = true
    }
}
