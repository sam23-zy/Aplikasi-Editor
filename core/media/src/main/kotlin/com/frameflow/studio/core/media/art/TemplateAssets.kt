package com.frameflow.studio.core.media.art

import com.frameflow.studio.core.autoedit.template.TemplateMedia
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.Template
import java.io.IOException
import java.util.Locale
import javax.inject.Inject

/**
 * Makes ready the app's own pictures and sounds a template names, its cards, overlays and sounds,
 * as files on the phone, and gives them as [TemplateMedia]. One that cannot be made (no room, a
 * folder that cannot be written) is not given, so the template is built without it.
 */
class TemplateAssets @Inject constructor(
    private val art: ArtLibrary,
    private val sounds: SoundLibrary,
    private val clock: Clock,
) {
    suspend fun prepare(template: Template): TemplateMedia {
        val now = clock.nowMillis()
        val pictures = HashMap<String, MediaAsset>()
        for (uri in (template.slots.mapNotNull { it.art } + template.overlays.map { it.uri }).distinct()) {
            val asset = art.asset(uri, nameOf(uri), now) ?: continue
            try {
                art.ensure(uri)
            } catch (_: IOException) {
                continue
            }
            pictures[uri] = asset
        }
        val audio = HashMap<String, MediaAsset>()
        for (id in template.sounds.map { it.soundId }.distinct()) {
            val sound = Sound.entries.firstOrNull { it.id == id } ?: continue
            try {
                sounds.ensure(sound)
            } catch (_: IOException) {
                continue
            }
            audio[id] = sounds.asset(sound, words(sound.id), now)
        }
        return Prepared(pictures, audio)
    }

    private class Prepared(private val pictures: Map<String, MediaAsset>, private val audio: Map<String, MediaAsset>) : TemplateMedia {
        override fun art(uri: String): MediaAsset? = pictures[uri]

        override fun sound(id: String): MediaAsset? = audio[id]
    }

    private companion object {
        /** A picture's name from its URI: "Party hat", "Star", "Ember". */
        fun nameOf(uri: String): String = words(
            OwnedMedia.stickerId(uri)
                ?: OwnedMedia.shapeSpec(uri)?.kind?.name
                ?: OwnedMedia.background(uri)?.id
                ?: OwnedMedia.frame(uri)?.id
                ?: uri.substringAfter(':'),
        )

        /** "party_hat" or "film-strip" as "Party hat" or "Film strip". */
        fun words(id: String): String =
            id.replace('_', ' ').replace('-', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
    }
}
