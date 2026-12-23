package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PhotoAdditionsTest {
    private val now = 9_000L

    /** A photo project with one image layer "L1". */
    private val base = emptyDocument(ProjectType.PHOTO).copy(
        assets = listOf(image("base"), image("logo")),
        photo = PhotoEdit(layers = listOf(ImageLayer("L1", "logo"))),
    )

    @Test
    fun photoTexts_keepAtMostTwenty() {
        val twenty = (1..PhotoText.MAX_TEXTS).fold(base) { doc, i -> doc.addPhotoText(PhotoText("T$i", "Hi $i"), now) }
        assertEquals((1..20).map { "T$it" }, twenty.photo.texts.map { it.id }, "each goes on top")
        assertEquals(now, twenty.updatedAtMillis)

        assertSame(twenty, twenty.addPhotoText(PhotoText("T21", "One more"), now))
    }

    @Test
    fun photoText_refusesBlankWordsAndUsedIds() {
        assertSame(base, base.addPhotoText(PhotoText("T1", "   "), now))
        assertSame(base, base.addPhotoText(PhotoText("L1", "Hi"), now), "a layer has that id")
        val one = base.addPhotoText(PhotoText("T1", "Hi"), now)
        assertSame(one, one.addPhotoText(PhotoText("T1", "Again"), now))
        val video = base.copy(type = ProjectType.VIDEO)
        assertSame(video, video.addPhotoText(PhotoText("T1", "Hi"), now))
    }

    @Test
    fun photoText_cutsLongWords() {
        val added = base.addPhotoText(PhotoText("T1", "a".repeat(600)), now)

        assertEquals(TextClip.MAX_TEXT, added.photo.texts.single().text.length)
    }

    @Test
    fun photoText_updateClampsThePlacement() {
        val one = base.addPhotoText(PhotoText("T1", "Hi"), now)

        val moved = one.updatePhotoText(PhotoText("T1", "Hello", TextStyle(size = 0.1f), LayerPlacement(centerX = 9f, scale = 0.01f)), now)

        val text = moved.photo.texts.single()
        assertEquals("Hello", text.text)
        assertEquals(TextStyle(size = 0.1f), text.style)
        assertEquals(LayerPlacement(centerX = LayerPlacement.MAX_CENTER, scale = LayerPlacement.MIN_SCALE), text.placement)
        assertSame(one, one.updatePhotoText(PhotoText("T1", ""), now), "blank words are refused")
        assertSame(one, one.updatePhotoText(PhotoText("T9", "Hi"), now), "no such text")
        assertSame(one, one.updatePhotoText(PhotoText("T1", "Hi", TextStyle(size = 0.9f)), now), "an invalid style is refused")
    }

    @Test
    fun photoText_movesAndRemoves() {
        val three = listOf("T1", "T2", "T3").fold(base) { doc, id -> doc.addPhotoText(PhotoText(id, id), now) }

        val moved = three.movePhotoText("T3", 0, now)
        assertEquals(listOf("T3", "T1", "T2"), moved.photo.texts.map { it.id })
        assertSame(moved, moved.movePhotoText("T3", -4, now), "already at the bottom")

        val removed = moved.removePhotoText("T1", now)
        assertEquals(listOf("T3", "T2"), removed.photo.texts.map { it.id })
        assertSame(removed, removed.removePhotoText("T1", now))
    }

    @Test
    fun border_isClampedToTwentyPercent() {
        val border = base.setPhotoBorder(PhotoBorder(0.5f, 0xFF00FF00.toInt()), now)

        assertEquals(PhotoBorder(PhotoBorder.MAX_WIDTH, 0xFF00FF00.toInt()), border.photo.border)
        assertEquals(PhotoBorder(0f), base.setPhotoBorder(PhotoBorder(-1f), now).photo.border)
        assertSame(base, base.setPhotoBorder(PhotoBorder(Float.NaN), now))
    }

    @Test
    fun border_nullRemovesIt() {
        val border = base.setPhotoBorder(PhotoBorder(), now)

        assertNull(border.setPhotoBorder(null, now).photo.border)
        assertSame(base, base.setPhotoBorder(null, now))
    }

    @Test
    fun photoEffects_refuseTimeOnlyKinds() {
        val two = listOf(EffectChoice(EffectKind.FILM), EffectChoice(EffectKind.LIGHT_LEAK, 0.2f))

        assertEquals(two, base.setPhotoEffects(two, now).photo.effects)
        assertSame(base, base.setPhotoEffects(listOf(EffectChoice(EffectKind.SHAKE)), now))
        assertSame(base, base.setPhotoEffects(List(4) { EffectChoice(EffectKind.entries.filter { k -> k.forPhotos }[it]) }, now))
    }

    @Test
    fun perspective_isClamped() {
        assertEquals(Perspective(1f, -1f), base.setPhotoPerspective(Perspective(3f, -2f), now).photo.perspective)
        assertEquals(Perspective(0.25f, 0f), base.setPhotoPerspective(Perspective(0.25f, Float.NaN), now).photo.perspective)
        assertSame(base, base.setPhotoPerspective(Perspective(), now))
    }
}
