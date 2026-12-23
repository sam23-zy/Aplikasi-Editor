package com.frameflow.studio.core.media.text

import android.graphics.Typeface
import com.frameflow.studio.core.model.TextStyle
import java.util.concurrent.ConcurrentHashMap

/**
 * Where text finds its typefaces by the font ids of [TextStyle.fontId]: `system:<name>` for the
 * phone's own and `font:<id>` for imported ones. [typeface] may be called on any thread, GL
 * threads included.
 */
interface FontSource {
    /** The typeface [fontId] names, or null when this phone does not have it. */
    fun typeface(fontId: String): Typeface?

    /** Loads the typefaces of [fontIds] ahead of drawing, so drawing never waits for a file. */
    suspend fun warm(fontIds: Collection<String>)
}

/** The typeface [fontId] names, or Sans when this phone does not have it. */
fun FontSource.typefaceOrSans(fontId: String): Typeface = typeface(fontId) ?: SystemFonts.sans

/** The phone's own typefaces, by the names of [TextStyle.SYSTEM_FONTS]. */
object SystemFonts : FontSource {
    /** Each system name's font family. */
    val family = mapOf(
        "sans" to "sans-serif",
        "medium" to "sans-serif-medium",
        "black" to "sans-serif-black",
        "condensed" to "sans-serif-condensed",
        "light" to "sans-serif-light",
        "serif" to "serif",
        "mono" to "monospace",
        "casual" to "casual",
        "script" to "cursive",
    )

    private const val PREFIX = "system:"
    private val typefaces = ConcurrentHashMap<String, Typeface>()

    /** Sans, what text falls back to. */
    val sans: Typeface get() = checkNotNull(typeface(TextStyle.SANS))

    override fun typeface(fontId: String): Typeface? {
        if (!fontId.startsWith(PREFIX)) return null
        val name = fontId.removePrefix(PREFIX)
        val family = family[name] ?: return null
        return typefaces.getOrPut(name) { Typeface.create(family, Typeface.NORMAL) }
    }

    override suspend fun warm(fontIds: Collection<String>) = Unit
}
