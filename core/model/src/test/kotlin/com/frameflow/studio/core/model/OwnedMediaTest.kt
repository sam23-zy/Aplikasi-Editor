package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OwnedMediaTest {
    @Test
    fun projectNamesRefuseTraversal() {
        assertEquals("ff-project:rec-1.m4a", OwnedMedia.projectUri("rec-1.m4a"))
        assertEquals("rec-1.m4a", OwnedMedia.projectFileName("ff-project:rec-1.m4a"))
        listOf("../x", "a/b", "", "a".repeat(101), "..", ".", "a..b", "a b", "a\\b").forEach { name ->
            assertNull(OwnedMedia.projectFileName("ff-project:$name"), name)
        }
        assertEquals("a".repeat(100), OwnedMedia.projectFileName("ff-project:" + "a".repeat(100)))
        assertNull(OwnedMedia.projectFileName("content://media/rec-1.m4a"))
        assertNull(OwnedMedia.projectFileName("ff-sound:whoosh"))
        assertFailsWith<IllegalArgumentException> { OwnedMedia.projectUri("../x") }
    }

    @Test
    fun soundIdsAreLowercaseWords() {
        assertEquals("ff-sound:camera_shutter", OwnedMedia.soundUri("camera_shutter"))
        assertEquals("whoosh", OwnedMedia.soundId("ff-sound:whoosh"))
        listOf("Whoosh", "a-b", "", "a".repeat(33), "../x", "pop1").forEach { id ->
            assertNull(OwnedMedia.soundId("ff-sound:$id"), id)
        }
        assertNull(OwnedMedia.soundId("ff-project:whoosh"))
        assertFailsWith<IllegalArgumentException> { OwnedMedia.soundUri("Whoosh") }
    }
}
