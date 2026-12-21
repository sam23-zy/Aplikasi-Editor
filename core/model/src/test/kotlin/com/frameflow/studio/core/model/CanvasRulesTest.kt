package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class CanvasRulesTest {
    @Test
    fun auto_usesPortraitForARotatedPhoneVideo() {
        val phoneVideo = video("v", 1_000_000, width = 1920, height = 1080, rotation = 90)

        assertEquals(AspectRatio.Portrait9x16, CanvasRules.resolveAspect(AspectChoice.AUTO, listOf(phoneVideo)))
    }

    @Test
    fun auto_usesLandscapeForAWideVideo() {
        assertEquals(
            AspectRatio.Landscape16x9,
            CanvasRules.resolveAspect(AspectChoice.AUTO, listOf(video("v", 1_000_000, 1920, 1080))),
        )
    }

    @Test
    fun auto_usesSquareForASquarePhoto() {
        assertEquals(AspectRatio.Square, CanvasRules.resolveAspect(AspectChoice.AUTO, listOf(image("i", 1080, 1080))))
    }

    @Test
    fun auto_withoutMediaFallsBackToPortrait() {
        assertEquals(AspectRatio.Portrait9x16, CanvasRules.resolveAspect(AspectChoice.AUTO, emptyList()))
    }

    @Test
    fun explicitChoiceWins() {
        assertEquals(
            AspectRatio.Landscape16x9,
            CanvasRules.resolveAspect(AspectChoice.R16_9, listOf(image("i", 1080, 1920))),
        )
    }

    @Test
    fun outputSize_usesTheShortSideOfThePresetAndEvenNumbers() {
        val canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30)
        assertEquals(1080, canvas.outputWidth)
        assertEquals(1920, canvas.outputHeight)

        val wide = Canvas(AspectRatio(21, 9), ResolutionPreset.P720, frameRate = 30)
        assertEquals(1680, wide.outputWidth)
        assertEquals(720, wide.outputHeight)
    }

    @Test
    fun photoAspect_isThePhotosOwnReducedRatio() {
        assertEquals(AspectRatio(3, 4), CanvasRules.photoAspect(image("i1", width = 3000, height = 4000)))
        assertEquals(AspectRatio(4, 3), CanvasRules.photoAspect(image("i2", width = 4032, height = 3024)))
    }

    @Test
    fun photoAspect_appliesRotation_andFallsBackForUnknownSize() {
        val rotated = image("i1", width = 4000, height = 3000).copy(rotationDegrees = 90)
        assertEquals(AspectRatio(3, 4), CanvasRules.photoAspect(rotated))
        assertEquals(AspectRatio.Portrait9x16, CanvasRules.photoAspect(image("i2", width = 0, height = 0)))
    }
}
