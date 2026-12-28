package com.frameflow.studio.core.media.export

import org.junit.Assert.assertEquals
import org.junit.Test

/** Plain JVM, without Robolectric: code that only names a kind must not need Android's folders. */
class SavedKindTest {
    @Test
    fun theKindsCanBeNamedWithoutAndroid() {
        assertEquals(listOf("VIDEO", "PHOTO", "AUDIO"), SavedKind.entries.map { it.name })
        assertEquals(SavedKind.PHOTO, SavedKind.valueOf("PHOTO"))
    }
}
