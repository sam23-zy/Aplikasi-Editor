package com.frameflow.studio.core.testing

import android.graphics.Typeface
import com.frameflow.studio.core.data.fonts.FontImport
import com.frameflow.studio.core.data.fonts.FontLibrary
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.media.text.BuiltinFont
import com.frameflow.studio.core.media.text.SystemFonts
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A font library in memory. Imports give [nextImport], adding its font when it is
 * [FontImport.Imported]; a listed font is drawn in Sans, and an unlisted one is missing. The
 * app's own display fonts are drawn in Sans too, and one this version lacks is missing.
 */
class FakeFontLibrary(fonts: List<UserFont> = emptyList()) : FontLibrary {
    private val _fonts = MutableStateFlow(fonts)
    override val fonts: StateFlow<List<UserFont>> = _fonts.asStateFlow()

    var nextImport: FontImport = FontImport.NotAFont

    /** The uris imports were asked for, in order. */
    val imported = mutableListOf<String>()

    override suspend fun import(uri: String, displayName: String?): FontImport {
        imported += uri
        val result = nextImport
        if (result is FontImport.Imported) _fonts.value = listOf(result.font) + _fonts.value
        return result
    }

    override suspend fun delete(id: String) {
        _fonts.value = _fonts.value.filterNot { it.id == id }
    }

    override fun typeface(fontId: String): Typeface? {
        if (fontId.startsWith("builtin:")) return BuiltinFont.byFontId(fontId)?.let { SystemFonts.sans }
        if (!fontId.startsWith("font:")) return SystemFonts.typeface(fontId)
        return if (_fonts.value.any { "font:${it.id}" == fontId }) SystemFonts.sans else null
    }

    /** The font ids of each call to [warm], in order. */
    val warmed: MutableList<List<String>> = Collections.synchronizedList(mutableListOf())

    /** When set, warming waits for it, as reading a font file would. */
    @Volatile
    var warmGate: CompletableDeferred<Unit>? = null

    override suspend fun warm(fontIds: Collection<String>) {
        warmed += fontIds.toList()
        warmGate?.await()
    }
}
