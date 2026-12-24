package com.frameflow.studio.core.media.art

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.text.BuiltinFont
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.TextStyle
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** The thirty templates name only fonts, pictures, sounds and looks this version of the app has. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TemplateLibraryAssetsTest {
    private val templates = TemplateLibrary.all

    @Test
    fun everyFontIsBundledOrThePhones() {
        val known = BuiltinFont.entries.map { it.fontId }.toSet() + TextStyle.SYSTEM_FONTS.map { "system:$it" }
        templates.forEach { template ->
            template.texts.forEach { assertTrue(it.style.fontId in known, "${template.id}: ${it.style.fontId}") }
        }
    }

    @Test
    fun everyPictureDraws() {
        val uris = templates.flatMap { template -> template.overlays.map { it.uri } + template.slots.mapNotNull { it.art } }.toSet()
        assertTrue(uris.isNotEmpty())
        uris.forEach { uri -> assertNotNull(ArtPainter.size(uri), uri) }
        // Drawing each once, at a preview's size, proves the painter knows it.
        uris.forEach { uri -> assertNotNull(ArtPainter.preview(uri, 96), uri).recycle() }
    }

    @Test
    fun everySoundIsOneOfTheApps() {
        val ids = Sound.entries.map { it.id }.toSet()
        templates.forEach { template -> template.sounds.forEach { assertTrue(it.soundId in ids, "${template.id}: ${it.soundId}") } }
    }

    @Test
    fun everyLookIsBuiltIn() {
        templates.forEach { template ->
            template.slots.mapNotNull { it.grade.filter }.forEach { filter ->
                assertTrue(filter.id.startsWith(FilterChoice.BUILTIN_PREFIX), "${template.id}: ${filter.id}")
                assertTrue(filter.id.removePrefix(FilterChoice.BUILTIN_PREFIX) in BuiltInLooks.names, "${template.id}: ${filter.id}")
            }
        }
    }
}
