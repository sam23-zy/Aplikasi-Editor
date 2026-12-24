package com.frameflow.studio.core.media.text

import android.content.Context
import android.graphics.Typeface
import com.frameflow.studio.core.model.TextStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** The display fonts the app carries, each under the SIL Open Font License 1.1 (in `assets/fonts`, beside its file). */
enum class BuiltinFont(val id: String, val displayName: String) {
    BEBAS("bebas", "Bebas Neue"),
    ANTON("anton", "Anton"),
    ARCHIVO_BLACK("archivo-black", "Archivo Black"),
    ABRIL("abril", "Abril Fatface"),
    PACIFICO("pacifico", "Pacifico"),
    GREAT_VIBES("great-vibes", "Great Vibes"),
    BANGERS("bangers", "Bangers"),
    PRESS_START("press-start", "Press Start 2P"),
    AUDIOWIDE("audiowide", "Audiowide"),
    MONOTON("monoton", "Monoton"),
    ;

    /** The font id a title names it by: `builtin:<id>`. */
    val fontId: String get() = TextStyle.builtin(id)

    companion object {
        /** The font [fontId] names; null for one this version does not carry, or any other kind of id. */
        fun byFontId(fontId: String): BuiltinFont? = entries.firstOrNull { it.fontId == fontId }
    }
}

/** The [BuiltinFont]s' typefaces, read from the app's assets when first asked for and kept. */
@Singleton
class BuiltinFonts @Inject constructor(@param:ApplicationContext private val context: Context) : FontSource {
    private val typefaces = ConcurrentHashMap<BuiltinFont, Typeface>()

    override fun typeface(fontId: String): Typeface? {
        val font = BuiltinFont.byFontId(fontId) ?: return null
        typefaces[font]?.let { return it }
        val read = try {
            Typeface.Builder(context.assets, "fonts/${font.id}.ttf").build()
        } catch (_: RuntimeException) {
            null
        } ?: return null
        return typefaces.putIfAbsent(font, read) ?: read
    }

    /** Reading happens in [typeface]; a library warming its fonts asks it there. */
    override suspend fun warm(fontIds: Collection<String>) = Unit
}
