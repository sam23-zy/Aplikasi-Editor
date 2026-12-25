package com.frameflow.studio.core.model

import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test

class AiEditsTest {
    private val base = emptyDocument().appendAssets(listOf(video("v1", 10_000_000), image("i1")), 3_000_000, SequentialIds("c")::newId, 1_000)
    private val videoClip = base.timeline.mainTrack!!.clips[0]
    private val photoClip = base.timeline.mainTrack!!.clips[1]

    private fun keyframe(atUs: Long, centerX: Float, opacity: Float = 1f) =
        Keyframe(atUs, LayerPlacement(centerX = centerX, scale = 3f, opacity = opacity), Easing.LINEAR)

    private fun clip(document: ProjectDocument, id: String) = document.timeline.mainTrack!!.clips.single { it.id == id }

    @Test
    fun framingsReplacePlacementAndKeyframesInOneEdit() {
        val moving = ClipFraming(videoClip.id, LayerPlacement(0.3f, 0.5f, 3f), listOf(keyframe(0, 0.3f), keyframe(5_000_000, 0.7f)), followedFaces = true)
        val still = ClipFraming(photoClip.id, LayerPlacement(0.6f, 0.4f, 2f), emptyList(), followedFaces = true)

        val framed = base.applyFramings(listOf(moving, still), nowMillis = 5_000)

        assertEquals(moving.placement, clip(framed, videoClip.id).placement)
        assertEquals(moving.keyframes, clip(framed, videoClip.id).keyframes)
        assertEquals(still.placement, clip(framed, photoClip.id).placement)
        assertEquals(5_000L, framed.updatedAtMillis)
        assertEquals(base.timeline.mainTrack!!.clips.map { it.copy(placement = LayerPlacement(), keyframes = emptyList()) },
            framed.timeline.mainTrack!!.clips.map { it.copy(placement = LayerPlacement(), keyframes = emptyList()) })
    }

    @Test
    fun unknownClipsAreSkipped() {
        val unknown = ClipFraming("nope", LayerPlacement(scale = 2f), emptyList(), followedFaces = false)
        val invalid = ClipFraming(videoClip.id, LayerPlacement(scale = 50f), emptyList(), followedFaces = true)

        assertSame(base, base.applyFramings(listOf(unknown, invalid), nowMillis = 5_000))
        assertSame(base, base.applyFramings(emptyList(), nowMillis = 5_000))
    }

    @Test
    fun mainClipsKeepFullOpacity() {
        val faded = ClipFraming(videoClip.id, LayerPlacement(scale = 2f, opacity = 0.4f), listOf(keyframe(0, 0.4f, opacity = 0.2f), keyframe(1_000_000, 0.6f)), true)

        val framed = clip(base.applyFramings(listOf(faded), nowMillis = 5_000), videoClip.id)

        assertEquals(1f, framed.placement.opacity)
        assertTrue(framed.keyframes.all { it.placement.opacity == 1f })
    }

    @Test
    fun keyframesOutsideTheClipAreDropped() {
        val video = ClipFraming(videoClip.id, LayerPlacement(scale = 2f), listOf(keyframe(-1, 0.2f), keyframe(2_000_000, 0.4f), keyframe(12_000_000, 0.6f)), true)
        val photo = ClipFraming(photoClip.id, LayerPlacement(scale = 2f), listOf(keyframe(1_000_000, 0.4f), keyframe(4_000_000, 0.6f)), true)

        val framed = base.applyFramings(listOf(video, photo), nowMillis = 5_000)

        assertEquals(listOf(2_000_000L), clip(framed, videoClip.id).keyframes.map { it.atUs })
        assertEquals(listOf(1_000_000L), clip(framed, photoClip.id).keyframes.map { it.atUs })
    }
}
