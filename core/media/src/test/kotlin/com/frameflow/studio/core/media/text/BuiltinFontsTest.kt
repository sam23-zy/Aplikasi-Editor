package com.frameflow.studio.core.media.text

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.model.TextStyle
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BuiltinFontsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fonts = BuiltinFonts(context)

    @Test
    fun theTenFontsInOrder() {
        assertEquals(
            listOf("bebas", "anton", "archivo-black", "abril", "pacifico", "great-vibes", "bangers", "press-start", "audiowide", "monoton"),
            BuiltinFont.entries.map { it.id },
        )
        assertEquals(
            listOf("Bebas Neue", "Anton", "Archivo Black", "Abril Fatface", "Pacifico", "Great Vibes", "Bangers", "Press Start 2P", "Audiowide", "Monoton"),
            BuiltinFont.entries.map { it.displayName },
        )
        BuiltinFont.entries.forEach { assertEquals(TextStyle.builtin(it.id), it.fontId) }
    }

    @Test
    fun everyBuiltinFontLoads() {
        BuiltinFont.entries.forEach { assertNotNull(fonts.typeface(it.fontId), it.id) }
        assertSame(fonts.typeface("builtin:bebas"), fonts.typeface("builtin:bebas"), "a typeface is read once")
    }

    @Test
    fun anUnknownBuiltinFontIsNull() {
        assertNull(fonts.typeface("builtin:nothing"))
    }

    @Test
    fun otherIdsAreNotBuiltin() {
        assertNull(fonts.typeface("system:sans"))
        assertNull(fonts.typeface("font:abc"))
    }

    @Test
    fun fontFilesAreFonts() {
        val magics = listOf(byteArrayOf(0, 1, 0, 0), "true".toByteArray(), "OTTO".toByteArray())
        BuiltinFont.entries.forEach { font ->
            val head = context.assets.open("fonts/${font.id}.ttf").use { input -> ByteArray(4).also { input.read(it) } }
            assertTrue(magics.any { it.contentEquals(head) }, font.id)
        }
    }

    @Test
    fun everyFontCarriesItsLicence() {
        BuiltinFont.entries.forEach { font ->
            val licence = context.assets.open("fonts/${font.id}-OFL.txt").bufferedReader().use { it.readText() }
            assertTrue("SIL OPEN FONT LICENSE Version 1.1" in licence, font.id)
            assertTrue("Copyright" in licence, font.id)
        }
    }
}
