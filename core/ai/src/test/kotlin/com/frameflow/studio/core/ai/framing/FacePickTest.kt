package com.frameflow.studio.core.ai.framing

import com.frameflow.studio.core.model.FacePoint
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class FacePickTest {
    private fun assertNear(expected: FacePoint, actual: FacePoint?) {
        checkNotNull(actual)
        assertEquals(expected.x, actual.x, 1e-5f)
        assertEquals(expected.y, actual.y, 1e-5f)
    }

    @Test
    fun theLargestFaceIsFollowed() {
        val faces = listOf(FaceBox(0.1f, 0.1f, 0.2f, 0.2f), FaceBox(0.5f, 0.2f, 0.9f, 0.6f))

        assertNear(FacePoint(0.7f, 0.4f), FacePick.followPoint(faces))
    }

    @Test
    fun facesAlmostAsLargeAreFollowedTogether() {
        val faces = listOf(FaceBox(0f, 0f, 0.5f, 0.5f), FaceBox(0.5f, 0.2f, 1f, 0.5f))

        assertNear(FacePoint(0.5f, 0.25f), FacePick.followPoint(faces))
    }

    @Test
    fun smallerFacesAreIgnored() {
        val faces = listOf(FaceBox(0f, 0f, 0.5f, 0.5f), FaceBox(0.5f, 0.205f, 1f, 0.5f))

        assertNear(FacePoint(0.25f, 0.25f), FacePick.followPoint(faces))
    }

    @Test
    fun noFacesNoPoint() {
        assertNull(FacePick.followPoint(emptyList()))
    }
}
