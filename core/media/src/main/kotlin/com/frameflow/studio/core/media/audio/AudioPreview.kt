package com.frameflow.studio.core.media.audio

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lets the user hear one sound at a time before choosing it. Used on the main thread. */
interface AudioPreview {
    /** The sound playing now, or null; null again once it ends, fails or is stopped. */
    val playing: StateFlow<String?>

    /** Stops any other sound and plays [uri] once, from its start. */
    fun play(uri: String)

    fun stop()

    /** Frees the player; the preview plays nothing after this. */
    fun release()
}

fun interface AudioPreviewFactory {
    fun create(): AudioPreview
}

class ExoAudioPreviewFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AudioPreviewFactory {
    override fun create(): AudioPreview = ExoAudioPreview(context)
}

/** Plays through ExoPlayer, taking audio focus, and stops when headphones are unplugged. */
class ExoAudioPreview(context: Context) : AudioPreview {
    private val _playing = MutableStateFlow<String?>(null)
    override val playing: StateFlow<String?> = _playing.asStateFlow()
    private var released = false

    private val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) _playing.value = null
                }

                override fun onPlayerError(error: PlaybackException) {
                    _playing.value = null
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    // Paused for us: another app took the sound, or headphones were unplugged.
                    if (!playWhenReady) stop()
                }
            })
        }

    override fun play(uri: String) {
        if (released) return
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
        _playing.value = uri
    }

    override fun stop() {
        if (released) return
        _playing.value = null
        player.stop()
    }

    override fun release() {
        if (released) return
        _playing.value = null
        released = true
        player.release()
    }
}
