package com.frameflow.studio.core.media.art

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.autoedit.template.TemplateRequest
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.SoundFiles
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateOverlay
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TemplateAssetsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dirs by lazy {
        val root = folder.root
        MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )
    }
    private val assets by lazy { TemplateAssets(ArtLibrary(dirs, Dispatchers.Unconfined), SoundLibrary(dirs, Dispatchers.Unconfined), Clock { 42 }) }

    /** Bold Intro, which opens on a gradient card, with a sticker over its clip; it has a boom and a whoosh. */
    private val template: Template = TemplateLibrary.byId("bold-intro")!!.let {
        it.copy(overlays = listOf(TemplateOverlay(OwnedMedia.stickerUri("crown"), startBeat = 4f, beats = 2f)))
    }
    private val card = template.slots.first().art!!

    @Test
    fun prepareMakesEveryPictureAndSound() = runTest {
        val media = assets.prepare(template)

        for (uri in listOf(card, OwnedMedia.stickerUri("crown"))) {
            val asset = assertNotNull(media.art(uri), uri)
            assertEquals(uri, asset.uri)
            assertEquals(MediaKind.IMAGE, asset.kind)
            assertEquals(42, asset.importedAtMillis)
            assertTrue(ArtFiles.file(dirs.art, uri).length() > 0, "$uri is drawn")
        }
        for (id in listOf("boom", "whoosh")) {
            val asset = assertNotNull(media.sound(id), id)
            assertEquals(OwnedMedia.soundUri(id), asset.uri)
            assertEquals(MediaKind.AUDIO, asset.kind)
            assertTrue(SoundFiles.file(dirs.sounds, id).length() > 0, "$id is written")
        }
        // Only what the template names is given.
        assertNull(media.art(OwnedMedia.stickerUri("heart")))
        assertNull(media.sound("ding"))
    }

    @Test
    fun artThatCannotBeMadeIsLeftOut() = runTest {
        dirs.art.parentFile!!.mkdirs()
        dirs.art.writeText("a file where the folder should be")

        val media = assets.prepare(template)

        assertNull(media.art(card))
        assertNull(media.art(OwnedMedia.stickerUri("crown")))
        assertNotNull(media.sound("boom"), "the sounds are still made")
        val photo = PlanItem(MediaAsset("p1", "content://media/external/images/media/1", MediaKind.IMAGE, "IMG_1.jpg", "image/jpeg", 0, 4000, 3000), analysis = null)
        var ids = 0
        val plan = TemplateBuilder.build(
            TemplateRequest(
                template = template,
                items = listOf(photo),
                music = null,
                media = media,
                resolution = ResolutionPreset.P1080,
                frameRate = 30,
                nowMillis = 42,
                newId = { "id${++ids}" },
            ),
        )
        // The card the phone could not make is filled with the photo, and the sticker is left out.
        assertEquals(template.slots.size, plan.clipCount)
        assertTrue(plan.fills.all { it.item == photo })
        val uris = plan.document.timeline.tracks.flatMap { it.clips }.mapNotNull { clip -> plan.document.assets.firstOrNull { it.id == clip.assetId }?.uri }
        assertTrue(uris.none { OwnedMedia.isArt(it) }, "$uris")
    }
}
