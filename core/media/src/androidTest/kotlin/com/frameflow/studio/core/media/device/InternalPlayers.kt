package com.frameflow.studio.core.media.device

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.transformer.CompositionPlayer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What the composition player's own players (one per sequence) are doing, read by reflection, for
 * a failure message. Call on the player's thread.
 */
@OptIn(UnstableApi::class)
object InternalPlayers {
    /**
     * Call on the main thread. Reads each internal player there and its renderers on the playback
     * thread, where they live: `<type><state>[E ended][R ready][S read to end]@<reading ms>`.
     */
    fun describe(player: Player?): String {
        if (player !is CompositionPlayer) return "no composition player"
        return try {
            val holders = CompositionPlayer::class.java.getDeclaredField("playerHolders").apply { isAccessible = true }.get(player) as List<*>
            holders.mapIndexed { index, holder ->
                val exo = checkNotNull(holder).javaClass.getDeclaredField("player").apply { isAccessible = true }.get(holder) as ExoPlayer
                val types = (0 until exo.rendererCount).map { exo.getRendererType(it) }
                val renderers = (0 until exo.rendererCount).map { exo.getRenderer(it) }
                val described = onLooper(exo.playbackLooper) {
                    renderers.mapIndexed { r, renderer ->
                        val type = when (types[r]) {
                            C.TRACK_TYPE_VIDEO -> "V"
                            C.TRACK_TYPE_AUDIO -> "A"
                            C.TRACK_TYPE_IMAGE -> "I"
                            else -> "o"
                        }
                        runCatching {
                            if (renderer.state == Renderer.STATE_DISABLED) {
                                "${type}0"
                            } else {
                                val reading = renderer.readingPositionUs
                                type + renderer.state + (if (renderer.isEnded) "E" else "") + (if (renderer.isReady) "R" else "") +
                                    (if (renderer.hasReadStreamToEnd()) "S" else "") +
                                    "@" + (if (reading == C.TIME_END_OF_SOURCE) "end" else (reading / 1_000).toString())
                            }
                        }.getOrElse { "$type!${it.javaClass.simpleName}" }
                    }.joinToString(",")
                } ?: "renderers unread"
                "p$index[st${exo.playbackState} pwr${exo.playWhenReady} pos${exo.currentPosition} dur${exo.duration} $described]"
            }.joinToString(" ")
        } catch (e: ReflectiveOperationException) {
            "cannot read the players: $e"
        }
    }

    private fun <T> onLooper(looper: Looper, block: () -> T): T? {
        if (Looper.myLooper() == looper) return block()
        val done = CountDownLatch(1)
        var result: Result<T>? = null
        Handler(looper).post {
            result = runCatching(block)
            done.countDown()
        }
        if (!done.await(2, TimeUnit.SECONDS)) return null
        return result?.getOrNull()
    }
}
