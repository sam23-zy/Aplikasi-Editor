package androidx.media3.transformer

import android.annotation.SuppressLint
import androidx.annotation.OptIn
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi

/**
 * Turns off video pre-warming, which [CompositionPlayer.Builder] keeps to its own package for now
 * (b/369817794), so this file sits in that package.
 *
 * Pre-warming gives each sequence a second video decoder and hands the next clip to it only once
 * the first has ended. A sequence under another in a stack of layers ends only when the whole
 * picture has caught up with its last frame, and the picture cannot get there without that
 * sequence's next frame: with pre-warming, such a sequence stops at its first change of clip.
 * Without it, one decoder plays on from clip to clip.
 */
// The setter is marked for tests only because it is not yet public API (b/369817794), not because
// production code must not turn pre-warming off.
@SuppressLint("VisibleForTests")
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal fun CompositionPlayer.Builder.withoutVideoPrewarming(): CompositionPlayer.Builder =
    setVideoPrewarmingEnabled(false)
