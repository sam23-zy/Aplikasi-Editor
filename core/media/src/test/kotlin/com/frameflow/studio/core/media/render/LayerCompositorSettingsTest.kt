package com.frameflow.studio.core.media.render

import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.setTransition
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The compositor's view of a red 3 s clip then a blue 2 s clip joined by a 1 s transition at
 * 2–3 s: input 0 is the clock, input 1 the transition layer (blue's head), input 2 the main track,
 * one input for each layer as an export has them.
 */
@RunWith(AndroidJUnit4::class)
class LayerCompositorSettingsTest {
    private val red = video("red", 3_000_000)
    private val blue = video("blue", 2_000_000)

    @Test
    fun clockIsHidden() {
        val settings = settingsFor(TransitionKind.DISSOLVE)

        for (timeUs in listOf(0L, 2_500_000L, 3_900_000L)) {
            assertEquals(0f, settings.getOverlaySettings(0, timeUs).alphaScale, 0f)
        }
    }

    @Test
    fun gapFramesAreHidden() {
        val settings = settingsFor(TransitionKind.DISSOLVE)

        // Only blue's head, 2–3 s, is on the transition layer.
        assertEquals(0f, settings.getOverlaySettings(1, 1_000_000).alphaScale, 0f)
        assertEquals(0f, settings.getOverlaySettings(1, 3_000_000).alphaScale, 0f)
        assertEquals(0f, settings.getOverlaySettings(1, 3_900_000).alphaScale, 0f)
    }

    @Test
    fun dissolveAlphaFollowsTime() {
        val settings = settingsFor(TransitionKind.DISSOLVE)

        assertEquals(0f, settings.getOverlaySettings(1, 2_000_000).alphaScale, 1e-6f)
        // Eased: a quarter of the way through is 0.25² × (3 − 0.5).
        assertEquals(0.15625f, settings.getOverlaySettings(1, 2_250_000).alphaScale, 1e-5f)
        assertEquals(0.5f, settings.getOverlaySettings(1, 2_500_000).alphaScale, 1e-5f)
        // The clip going out stays whole beneath, and so does the rest of the main track.
        assertIdentity(settings.getOverlaySettings(2, 2_500_000))
        assertIdentity(settings.getOverlaySettings(2, 3_500_000))
    }

    @Test
    fun slideOffsetBecomesTheBackgroundAnchor() {
        // Half a frame to the right is one unit of NDC, which spans two across the frame.
        val left = settingsFor(TransitionKind.SLIDE_LEFT).getOverlaySettings(1, 2_500_000)
        assertEquals(1f, left.backgroundFrameAnchor.first, 1e-5f)
        assertEquals(0f, left.backgroundFrameAnchor.second, 1e-5f)

        // Down in the frame is down in NDC, whose y points up.
        val up = settingsFor(TransitionKind.SLIDE_UP).getOverlaySettings(1, 2_500_000)
        assertEquals(0f, up.backgroundFrameAnchor.first, 1e-5f)
        assertEquals(-1f, up.backgroundFrameAnchor.second, 1e-5f)

        // A push moves the clip going out the other way.
        val pushed = settingsFor(TransitionKind.PUSH_LEFT).getOverlaySettings(2, 2_500_000)
        assertEquals(-1f, pushed.backgroundFrameAnchor.first, 1e-5f)
    }

    @Test
    fun aMoveOfMoreThanHalfAFrameIsCarriedByTheOverlayAnchor() {
        // Media3 keeps each anchor within the frame, ±1. A quarter of the way through a slide left
        // the clip is 0.84375 of a frame to the right: 1.6875 in NDC, so the background anchor
        // stops at the right edge and the clip's own anchor moves the rest (Media3 subtracts it).
        val early = settingsFor(TransitionKind.SLIDE_LEFT).getOverlaySettings(1, 2_250_000)

        assertEquals(1f, early.backgroundFrameAnchor.first, 1e-5f)
        assertEquals(-0.6875f, early.overlayFrameAnchor.first, 1e-5f)
        assertEquals(0f, early.overlayFrameAnchor.second, 1e-5f)
        // At the start it sits a whole frame away, just outside it.
        val start = settingsFor(TransitionKind.SLIDE_LEFT).getOverlaySettings(1, 2_000_000)
        assertEquals(1f, start.backgroundFrameAnchor.first, 1e-5f)
        assertEquals(-1f, start.overlayFrameAnchor.first, 1e-5f)
    }

    @Test
    fun spinTurnsClockwiseWhileItGrows() {
        val spin = settingsFor(TransitionKind.SPIN).getOverlaySettings(1, 2_500_000)

        assertEquals(1f, spin.alphaScale, 1e-5f)
        assertEquals(0.5f, spin.scale.first, 1e-5f)
        assertEquals(0.5f, spin.scale.second, 1e-5f)
        // Media3 turns counter-clockwise: a clockwise half-turn still to go is -90° at the middle.
        assertEquals(-90f, spin.rotationDegrees, 1e-3f)
    }

    @Test
    fun outputIsTheFrameNotTheClock() {
        val settings = settingsFor(TransitionKind.DISSOLVE)

        assertEquals(Size(720, 1280), settings.getOutputSize(listOf(Size(16, 16), Size(720, 1280), Size(16, 16))))
    }

    @Test
    fun anInputOfOneKindShowsOnlyThatKindOfItsLayer() {
        // A photo for 1 s then red for 1 s on one layer, played as the preview plays them: its
        // video on input 1, its photo on input 2.
        val photo = MediaAsset(id = "photo", uri = "content://media/external/images/media/1", kind = MediaKind.IMAGE, displayName = "photo.jpg")
        val layer = VideoLayer(
            LayerRole.MAIN,
            listOf(piece(photo, startUs = 0, durationUs = 1_000_000), piece(red, startUs = 1_000_000, durationUs = 1_000_000)),
        )
        val settings = LayerCompositorSettings(
            listOf(LayerInput(layer, MediaKind.VIDEO), LayerInput(layer, MediaKind.IMAGE)),
            width = 720,
            height = 1280,
        )

        assertEquals(0f, settings.getOverlaySettings(1, 500_000).alphaScale, 0f)
        assertIdentity(settings.getOverlaySettings(2, 500_000))
        assertIdentity(settings.getOverlaySettings(1, 1_500_000))
        assertEquals(0f, settings.getOverlaySettings(2, 1_500_000).alphaScale, 0f)
    }

    @Test
    fun overlayOpacityFollowsItsKeyframes() {
        val photo = MediaAsset(id = "photo", uri = "content://media/external/images/media/1", kind = MediaKind.IMAGE, displayName = "photo.jpg")
        val fading = piece(photo, startUs = 1_000_000, durationUs = 2_000_000).let {
            it.copy(
                clip = it.clip.copy(
                    keyframes = listOf(
                        Keyframe(0, LayerPlacement(opacity = 1f), Easing.LINEAR),
                        Keyframe(2_000_000, LayerPlacement(opacity = 0f)),
                    ),
                ),
            )
        }
        val layer = VideoLayer(LayerRole.OVERLAY, listOf(GapPiece(0, 1_000_000), fading), trackId = "ov")
        val settings = LayerCompositorSettings(listOf(LayerInput(layer)), width = 720, height = 1280)

        assertEquals(1f, settings.getOverlaySettings(1, 1_000_000).alphaScale, 1e-6f)
        assertEquals(0.5f, settings.getOverlaySettings(1, 2_000_000).alphaScale, 1e-6f)
        assertEquals(0.25f, settings.getOverlaySettings(1, 2_500_000).alphaScale, 1e-6f)
        // Opacity is the only setting: the placement is drawn by the clip's own matrix.
        val half = settings.getOverlaySettings(1, 2_000_000)
        assertEquals(1f, half.scale.first, 0f)
        assertEquals(0f, half.rotationDegrees, 0f)
        assertEquals(0f, half.backgroundFrameAnchor.first, 0f)
    }

    @Test
    fun overlayGapIsHidden() {
        val photo = MediaAsset(id = "photo", uri = "content://media/external/images/media/1", kind = MediaKind.IMAGE, displayName = "photo.jpg")
        val layer = VideoLayer(LayerRole.OVERLAY, listOf(GapPiece(0, 1_000_000), piece(photo, startUs = 1_000_000, durationUs = 1_000_000), GapPiece(2_000_000, 1_000_000)), "ov")
        val settings = LayerCompositorSettings(listOf(LayerInput(layer)), width = 720, height = 1280)

        assertEquals(0f, settings.getOverlaySettings(1, 500_000).alphaScale, 0f)
        assertIdentity(settings.getOverlaySettings(1, 1_500_000))
        assertEquals(0f, settings.getOverlaySettings(1, 2_000_000).alphaScale, 0f)
    }

    @Test
    fun overlayAtHalfOpacityIsHalfSeen() {
        val photo = MediaAsset(id = "photo", uri = "content://media/external/images/media/1", kind = MediaKind.IMAGE, displayName = "photo.jpg")
        val faint = piece(photo, startUs = 0, durationUs = 1_000_000).let { it.copy(clip = it.clip.copy(placement = LayerPlacement(opacity = 0.5f))) }
        val settings = LayerCompositorSettings(listOf(LayerInput(VideoLayer(LayerRole.OVERLAY, listOf(faint), "ov"))), width = 720, height = 1280)

        assertEquals(0.5f, settings.getOverlaySettings(1, 500_000).alphaScale, 0f)
    }

    private fun piece(asset: MediaAsset, startUs: Long, durationUs: Long) = MediaPiece(
        startUs = startUs,
        durationUs = durationUs,
        clip = Clip(asset.id, asset.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = durationUs),
        asset = asset,
        sourceStartUs = 0,
        sourceEndUs = durationUs,
        motion = null,
        gain = emptyList(),
        audible = false,
    )

    private fun assertIdentity(overlay: OverlaySettings) {
        assertEquals(1f, overlay.alphaScale, 0f)
        assertEquals(1f, overlay.scale.first, 0f)
        assertEquals(1f, overlay.scale.second, 0f)
        assertEquals(0f, overlay.rotationDegrees, 0f)
        assertEquals(0f, overlay.backgroundFrameAnchor.first, 0f)
        assertEquals(0f, overlay.backgroundFrameAnchor.second, 0f)
        assertEquals(0f, overlay.overlayFrameAnchor.first, 0f)
        assertEquals(0f, overlay.overlayFrameAnchor.second, 0f)
    }

    private fun settingsFor(kind: TransitionKind): LayerCompositorSettings {
        val document = ProjectDocument(
            id = "p",
            name = "P",
            type = ProjectType.VIDEO,
            canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P720, frameRate = 30),
            assets = listOf(red, blue),
            timeline = Timeline(
                listOf(
                    Track(
                        id = "main",
                        kind = TrackKind.MAIN,
                        clips = listOf(
                            Clip("c1", red.id, startUs = 0, sourceStartUs = 0, sourceEndUs = red.durationUs),
                            Clip("c2", blue.id, startUs = 0, sourceStartUs = 0, sourceEndUs = blue.durationUs),
                        ),
                    ).packed(),
                ),
            ),
            createdAtMillis = 1,
            updatedAtMillis = 1,
        ).setTransition("c2", Transition(kind, 1_000_000), nowMillis = 2)
        assertEquals(4_000_000L, document.durationUs)
        val plan = RenderPlanner.plan(document, emptySet())
        assertEquals(listOf(LayerRole.TRANSITION, LayerRole.MAIN), plan.layers.map { it.role })
        return LayerCompositorSettings(plan.layers.map { LayerInput(it) }, width = 720, height = 1280)
    }

    private fun video(id: String, durationUs: Long) = MediaAsset(
        id = id,
        uri = "content://media/external/video/media/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        durationUs = durationUs,
        width = 720,
        height = 1280,
        hasAudio = true,
    )
}
