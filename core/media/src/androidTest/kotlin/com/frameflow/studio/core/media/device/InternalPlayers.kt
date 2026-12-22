package com.frameflow.studio.core.media.device

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.CompositionPlayer

/**
 * What the composition player's own players (one per sequence) are doing, read by reflection, for
 * a failure message. Call on the player's thread.
 */
@OptIn(UnstableApi::class)
object InternalPlayers {
    fun describe(player: Player?): String {
        if (player !is CompositionPlayer) return "no composition player"
        return try {
            val holders = CompositionPlayer::class.java.getDeclaredField("playerHolders").apply { isAccessible = true }.get(player) as List<*>
            holders.mapIndexed { index, holder ->
                val exo = checkNotNull(holder).javaClass.getDeclaredField("player").apply { isAccessible = true }.get(holder) as ExoPlayer
                val renderers = (0 until exo.rendererCount).joinToString(",") { r ->
                    val renderer = exo.getRenderer(r)
                    val type = when (exo.getRendererType(r)) {
                        C.TRACK_TYPE_VIDEO -> "V"
                        C.TRACK_TYPE_AUDIO -> "A"
                        C.TRACK_TYPE_IMAGE -> "I"
                        else -> "o"
                    }
                    type + renderer.state + (if (renderer.isEnded) "E" else "") + (if (renderer.isReady) "R" else "")
                }
                "p$index[st${exo.playbackState} pwr${exo.playWhenReady} pos${exo.currentPosition} dur${exo.duration} $renderers]"
            }.joinToString(" ")
        } catch (e: ReflectiveOperationException) {
            "cannot read the players: $e"
        }
    }
}
