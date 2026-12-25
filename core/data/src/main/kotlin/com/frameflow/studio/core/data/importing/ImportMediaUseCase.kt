package com.frameflow.studio.core.data.importing

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.media.thumbnail.ProjectThumbnailGenerator
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.addImageLayers
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.relinkAsset
import com.frameflow.studio.core.model.replaceClipMedia
import com.frameflow.studio.core.model.setCutoutBackgroundPhoto
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** A picked photo or video: its URI and what the gallery already knows about it, if anything. */
data class ImportItem(val uri: String, val hint: DeviceMedia? = null)

/** What an import did. [projectId] is null when no project was created because nothing could be read. */
data class ImportResult(val projectId: String?, val imported: Int, val skipped: Int)

/** What adding an overlay did. */
enum class OverlayAdd {
    ADDED,

    /** The pick could not be read, or is not a photo or video. */
    UNREADABLE,

    /** Every overlay lane is taken at that time. */
    NO_ROOM,
}

/** What replacing a clip's media did. */
enum class ReplaceResult {
    REPLACED,

    /** The pick could not be read or is not a photo or video, or the clip is no longer there. */
    UNREADABLE,

    /** The video is too short for the clip, even slowed down as far as a clip goes. */
    TOO_SHORT,
}

/**
 * Brings picked media into projects. Each item is probed; items that cannot be read are
 * skipped and counted, never silently dropped. Media is referenced, never copied.
 */
class ImportMediaUseCase @Inject constructor(
    private val probe: MediaProbe,
    private val thumbnails: ProjectThumbnailGenerator,
    private val repository: ProjectRepository,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
) {

    /** Creates a project from [items] in their order. No project is created if none can be read. */
    suspend fun createProject(
        type: ProjectType,
        items: List<ImportItem>,
        onProgress: (done: Int, total: Int) -> Unit = NO_PROGRESS,
    ): ImportResult {
        val readable = probeAll(items, onProgress)
        val assets = when (type) {
            ProjectType.VIDEO -> readable
            ProjectType.PHOTO -> readable.filter { it.kind == MediaKind.IMAGE }.take(1)
        }
        if (assets.isEmpty()) return ImportResult(projectId = null, imported = 0, skipped = items.size)
        val projectId = repository.createProject(type, assets, settings.settings.first())
        saveThumbnail(projectId, assets.first())
        return ImportResult(projectId, imported = assets.size, skipped = items.size - assets.size)
    }

    /**
     * Saves [document], made whole elsewhere (by Auto Edit), as a new project and returns its id.
     * Its picture is the first main clip's own first frame.
     */
    suspend fun saveGenerated(document: ProjectDocument): String {
        val projectId = repository.createProject(document)
        val first = document.timeline.mainTrack?.clips?.firstOrNull()
        first?.let { clip -> document.asset(clip.assetId)?.let { saveThumbnail(projectId, it, clip.sourceStartUs) } }
        return projectId
    }

    /** Appends [items] to the end of the project open in [session]. */
    suspend fun addToProject(
        session: ProjectSession,
        items: List<ImportItem>,
        onProgress: (done: Int, total: Int) -> Unit = NO_PROGRESS,
    ): ImportResult {
        val readable = probeAll(items, onProgress)
        if (readable.isNotEmpty()) {
            val photoDurationUs = settings.settings.first().photoDurationUs
            session.edit { document ->
                // Media already in the project keeps its asset, so relinking it later fixes every use.
                val assets = readable.map { asset -> document.assets.firstOrNull { it.uri == asset.uri } ?: asset }
                document.appendAssets(assets, photoDurationUs, ids::newId, clock.nowMillis())
            }
        }
        return ImportResult(session.projectId, imported = readable.size, skipped = items.size - readable.size)
    }

    /**
     * Puts each readable photo in [items] over the photo of the photo project open in [session], as
     * a layer, in the order given. Videos, photos that cannot be read and photos past
     * [ImageLayer.MAX_LAYERS] are skipped.
     */
    suspend fun addLayers(
        session: ProjectSession,
        items: List<ImportItem>,
        onProgress: (done: Int, total: Int) -> Unit = NO_PROGRESS,
    ): ImportResult {
        val images = probeAll(items, onProgress).filter { it.kind == MediaKind.IMAGE }
        var added = 0
        if (images.isNotEmpty()) {
            session.edit { document ->
                // A photo already in the project keeps its asset, as when adding clips.
                val known = document.assets.associateBy { it.uri }
                val assets = images.map { image -> known[image.uri] ?: image }
                document.addImageLayers(assets, ids::newId, clock.nowMillis()).also { edited ->
                    added = edited.photo.layers.size - document.photo.layers.size
                }
            }
        }
        return ImportResult(session.projectId, imported = added, skipped = items.size - added)
    }

    /**
     * Probes [item] and adds it as an overlay at [atUs] in the project open in [session]: centred at
     * half size, on the first overlay lane with room. Media already in the project keeps its asset.
     */
    suspend fun addOverlay(session: ProjectSession, item: ImportItem, atUs: Long): OverlayAdd {
        val asset = probe.probe(item.uri, item.hint).getOrNull()?.takeIf { it.isVisual } ?: return OverlayAdd.UNREADABLE
        var added = false
        session.edit { document ->
            document.addOverlay(asset, atUs, ids.newId(), ids::newId, clock.nowMillis()).also { edited -> added = edited !== document }
        }
        return if (added) OverlayAdd.ADDED else OverlayAdd.NO_ROOM
    }

    /**
     * Probes [item] and puts it in place of main clip [clipId]'s media in the project open in
     * [session], as one edit, so one undo takes it back. The clip keeps its place, length and look
     * ([replaceClipMedia]); nothing changes when it is refused.
     */
    suspend fun replaceClip(session: ProjectSession, clipId: String, item: ImportItem): ReplaceResult {
        val asset = probe.probe(item.uri, item.hint).getOrNull()?.takeIf { it.isVisual } ?: return ReplaceResult.UNREADABLE
        var result = ReplaceResult.UNREADABLE
        session.edit { document ->
            val replaced = document.replaceClipMedia(clipId, asset, clock.nowMillis())
            val clipThere = document.timeline.mainTrack?.clips?.any { it.id == clipId } == true
            result = when {
                replaced != null -> ReplaceResult.REPLACED
                // A photo always fits; only a video can be too short for the clip it replaces.
                clipThere && asset.kind == MediaKind.VIDEO -> ReplaceResult.TOO_SHORT
                else -> ReplaceResult.UNREADABLE
            }
            replaced ?: document
        }
        return result
    }

    /**
     * Probes [item] and shows it behind the cut-out subject of the photo project open in [session],
     * as one edit, so one undo takes it back. False when it cannot be read, is not a photo, or the
     * photo has no cut-out; the photo that is there already is no change, and true.
     */
    suspend fun setCutoutBackground(session: ProjectSession, item: ImportItem): Boolean {
        val asset = probe.probe(item.uri, item.hint).getOrNull()?.takeIf { it.kind == MediaKind.IMAGE } ?: return false
        var shown = false
        session.edit { document ->
            document.setCutoutBackgroundPhoto(asset, clock.nowMillis()).also { edited ->
                shown = edited.photo.cutout?.backgroundPhotoId?.let(edited::asset)?.uri == asset.uri
            }
        }
        return shown
    }

    /** Points [assetId] at the media in [item]; rejected when it cannot be read or is a different kind. */
    suspend fun relink(session: ProjectSession, assetId: String, item: ImportItem): ImportResult {
        val rejected = ImportResult(session.projectId, imported = 0, skipped = 1)
        val current = session.document.value.asset(assetId) ?: return rejected
        val replacement = probe.probe(item.uri, item.hint).getOrNull() ?: return rejected
        if (replacement.kind != current.kind) return rejected
        session.edit { document ->
            if (document.asset(assetId)?.kind == replacement.kind) {
                document.relinkAsset(assetId, replacement, clock.nowMillis())
            } else {
                document
            }
        }
        return ImportResult(session.projectId, imported = 1, skipped = 0)
    }

    /** Probes [items] a few at a time and returns the readable ones in the original order. */
    private suspend fun probeAll(items: List<ImportItem>, onProgress: (Int, Int) -> Unit): List<MediaAsset> =
        coroutineScope {
            val total = items.size
            onProgress(0, total)
            val permits = Semaphore(MAX_PARALLEL_PROBES)
            val progressLock = Mutex()
            var done = 0
            items.map { item ->
                async {
                    val result = permits.withPermit { probe.probe(item.uri, item.hint) }
                    progressLock.withLock { onProgress(++done, total) }
                    result.getOrNull()?.takeIf { it.isVisual }
                }
            }.awaitAll().filterNotNull()
        }

    private suspend fun saveThumbnail(projectId: String, cover: MediaAsset, atUs: Long = 0) {
        val jpeg = thumbnails.generate(cover, atUs) ?: return
        try {
            repository.setThumbnail(projectId, jpeg)
        } catch (_: IOException) {
            // The project is fine without a picture; lists show a placeholder.
        }
    }

    private companion object {
        const val MAX_PARALLEL_PROBES = 4
        val NO_PROGRESS: (Int, Int) -> Unit = { _, _ -> }
    }
}
