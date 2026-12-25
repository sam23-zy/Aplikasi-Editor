package com.frameflow.studio.core.ai.framing

import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.areValidKeyframes
import com.frameflow.studio.core.model.placementAt
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class FramingPathTest {
    private val wide = 16f / 9f
    private val tall = 9f / 16f
    private val cover = wide / tall // 3.1605

    private fun follow(points: List<FacePoint?>, timesUs: List<Long> = List(points.size) { it * 1_000_000L }, picture: Float = wide, frame: Float = tall) =
        FramingPath.follow(FollowInput("c1", picture, frame, timesUs, points))

    /** The centre that puts a face at [x] of a wide picture in the middle of a tall frame, before any clamp. */
    private fun centreFor(x: Float) = 0.5f - (x - 0.5f) * cover

    @Test
    fun coverScaleFillsTheFrame() {
        assertEquals(3.1605f, follow(listOf(FacePoint(0.5f, 0.5f))).placement.scale, 1e-3f)
        assertEquals(1f, follow(listOf(FacePoint(0.5f, 0.5f)), picture = tall).placement.scale, 1e-5f)
    }

    @Test
    fun aFaceOnTheRightMovesThePictureLeft() {
        val placement = follow(listOf(FacePoint(0.8f, 0.5f))).placement

        assertTrue(placement.centerX < 0.5f)
        assertEquals(centreFor(0.8f), placement.centerX, 1e-4f)
        assertEquals(0.5f, placement.centerY, 1e-5f, "a wide picture fills a tall frame's height, so it cannot move up or down")
    }

    @Test
    fun theWindowNeverLeavesThePicture() {
        val fourThree = 4f / 3f
        val width = fourThree / tall

        val placement = follow(listOf(FacePoint(1f, 0.5f)), picture = fourThree).placement
        val widest = follow(listOf(FacePoint(1f, 0.5f))).placement

        assertEquals(1f - width / 2, placement.centerX, 1e-4f)
        assertEquals(LayerPlacement.MIN_CENTER, widest.centerX, 1e-5f, "and never leaves the range a placement allows")
        assertTrue(widest.isValid)
    }

    @Test
    fun facesSitFortyPercentDown() {
        val placement = follow(listOf(FacePoint(0.5f, 0.5f)), picture = tall, frame = wide).placement

        assertEquals(FramingPath.FACE_LINE, placement.centerY, 1e-4f)
        assertEquals(0.5f, placement.centerX, 1e-5f)
    }

    @Test
    fun framesWithoutFacesTakeTheirNeighbours() {
        val framing = follow(listOf(null, FacePoint(0.3f, 0.5f), null, FacePoint(0.7f, 0.5f), null))

        fun centreAt(us: Long) = framing.keyframes.placementAt(us, framing.placement).centerX
        assertEquals(centreFor(0.3f), centreAt(0), 0.02f, "the first frame holds the nearest face")
        assertEquals(0.5f, centreAt(2_000_000), 0.02f, "between two faces, halfway")
        assertEquals(centreFor(0.7f), centreAt(4_000_000), 0.02f, "the last frame holds the nearest face")
        assertTrue(framing.followedFaces)
    }

    @Test
    fun noFacesAnywhereIsCentred() {
        val framing = follow(listOf(null, null, null))

        assertEquals(LayerPlacement(scale = framing.placement.scale), framing.placement)
        assertEquals(cover, framing.placement.scale, 1e-3f)
        assertTrue(framing.keyframes.isEmpty())
        assertFalse(framing.followedFaces)
    }

    @Test
    fun aPhotoGetsOneStillPlacement() {
        val framing = follow(listOf(FacePoint(0.7f, 0.4f)), timesUs = listOf(0L))

        assertTrue(framing.keyframes.isEmpty())
        assertEquals(centreFor(0.7f), framing.placement.centerX, 1e-4f)
        assertTrue(framing.followedFaces)
    }

    @Test
    fun aStillFaceNeedsNoKeyframes() {
        val framing = follow(List(20) { FacePoint(0.6f, 0.5f) })

        assertTrue(framing.keyframes.isEmpty())
        assertEquals(centreFor(0.6f), framing.placement.centerX, 1e-4f)
    }

    @Test
    fun aJitteryPathIsSmoothedAndSimplified() {
        val random = Random(7)
        val times = List(240) { it * 100_000L }
        val points = times.map { us ->
            FacePoint(0.5f + 0.2f * sin(2 * PI * us / 12_000_000.0).toFloat() + (random.nextFloat() - 0.5f) * 0.1f, 0.5f)
        }

        val keyframes = follow(points, timesUs = times).keyframes

        assertTrue(keyframes.size in 2..FramingPath.MAX_KEYFRAMES, "${keyframes.size} keyframes")
        assertTrue(keyframes.all { it.easing == Easing.LINEAR })
        assertTrue(keyframes.areValidKeyframes)
        assertEquals(times.first(), keyframes.first().atUs)
        assertEquals(times.last(), keyframes.last().atUs)
    }

    @Test
    fun keyframeTimesAreContentTime() {
        val times = List(9) { 2_000_000L + it * 500_000L }
        val points = List(9) { FacePoint(0.3f + it * 0.05f, 0.5f) }

        val keyframes = follow(points, timesUs = times).keyframes

        assertTrue(keyframes.isNotEmpty())
        assertEquals(2_000_000L, keyframes.first().atUs)
        assertEquals(6_000_000L, keyframes.last().atUs)
        assertTrue(keyframes.all { it.atUs in 2_000_000L..6_000_000L })
    }
}
