package com.frameflow.studio.feature.export

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.frameflow.studio.core.media.export.ExportSpace
import com.frameflow.studio.core.media.export.GallerySaver
import com.frameflow.studio.core.media.export.SavedKind
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.export.VideoExporter
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ProjectDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/**
 * What an export asks of the media engines and of storage. One seam, so the manager's rules can be
 * tested without a GPU, an encoder or the gallery.
 */
interface ExportEngine {
    /** The folder exports render into. Whatever an earlier export left there is deleted. */
    fun workDir(): File

    /** Whether the storage holding [dir] has room to render about [bytes] and copy them into the gallery. */
    fun hasRoomFor(dir: File, bytes: Long): Boolean

    /** Renders [document] into [output], emitting the percent done; see [VideoExporter.export]. */
    fun renderVideo(document: ProjectDocument, offlineAssetIds: Set<String>, settings: VideoExportSettings, output: File): Flow<Int>

    /** The sizes the photo can be saved at, largest first; throws `PhotoExportException` when it cannot be read. */
    suspend fun photoSizes(spec: PhotoSpec): List<PhotoSizeOption>

    /** Draws the photo into [output]; throws `PhotoExportException`. */
    suspend fun renderPhoto(spec: PhotoSpec, size: PixelSize, format: PhotoFormat, quality: Int, output: File)

    /** Copies [file] into the gallery and returns the saved item's uri; throws `ExportFailure`. */
    suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String

    /** The gallery folder [kind] goes into, as the gallery names it. */
    fun folderName(kind: SavedKind): String
}

/** Starts [ExportService], which keeps the app running, with a notification, while an export renders. */
fun interface ExportServiceStarter {
    fun start()
}

internal class MediaExportEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val videos: VideoExporter,
    private val photos: PhotoExporter,
    private val gallery: GallerySaver,
) : ExportEngine {
    override fun workDir(): File = ExportSpace.exportDir(context)

    override fun hasRoomFor(dir: File, bytes: Long): Boolean = ExportSpace.hasRoomFor(context, dir, bytes)

    override fun renderVideo(document: ProjectDocument, offlineAssetIds: Set<String>, settings: VideoExportSettings, output: File): Flow<Int> =
        videos.export(document, offlineAssetIds, settings, output)

    override suspend fun photoSizes(spec: PhotoSpec): List<PhotoSizeOption> = photos.sizes(spec)

    override suspend fun renderPhoto(spec: PhotoSpec, size: PixelSize, format: PhotoFormat, quality: Int, output: File) =
        photos.export(spec, size, format, quality, output)

    override suspend fun save(file: File, displayName: String, mimeType: String, kind: SavedKind): String =
        gallery.save(file, displayName, mimeType, kind).toString()

    override fun folderName(kind: SavedKind): String = gallery.folderName(kind)
}

internal class AndroidExportServiceStarter @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ExportServiceStarter {
    override fun start() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, ExportService::class.java))
        } catch (e: IllegalStateException) {
            // Android 12 and later refuse it while the app is not on screen. The export still runs,
            // for as long as the system keeps the app, only without the notification.
        }
    }
}
