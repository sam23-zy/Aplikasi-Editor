package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ProjectDocumentJsonTest {
    @Test
    fun roundTrip() {
        val doc = emptyDocument().appendAssets(
            listOf(video("v1", 5_000_000, rotation = 90), image("i1")),
            photoDurationUs = 3_000_000,
            newId = SequentialIds()::newId,
            nowMillis = 2_000,
        ).withEditorState(EditorState(playheadUs = 1_234, selectedClipId = "id1"))

        assertEquals(doc, ProjectJson.decode(ProjectJson.encode(doc)))
    }

    @Test
    fun unknownFieldsFromNewerVersionsAreIgnored() {
        val text = ProjectJson.encode(emptyDocument())
            .replaceFirst("{", "{\"futureField\":{\"x\":1},")

        assertEquals(emptyDocument(), ProjectJson.decode(text))
    }
}
