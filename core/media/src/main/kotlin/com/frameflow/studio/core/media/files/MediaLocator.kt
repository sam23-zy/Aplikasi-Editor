package com.frameflow.studio.core.media.files

import android.net.Uri
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.art.ArtFiles
import com.frameflow.studio.core.media.audio.MusicFiles
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import javax.inject.Inject

/** Finds the file behind media the app owns; see [OwnedMedia]. */
class MediaLocator @Inject constructor(private val dirs: MediaDirectories) {

    /**
     * The URI a player or decoder opens for [asset] of project [projectId]: a `file://` URI for a
     * project file, a built-in sound, a built-in track this version knows or a picture the app
     * draws, else the asset's own URI.
     */
    fun uriOf(asset: MediaAsset, projectId: String): String = uriOf(asset.uri, projectId)

    /** The URI to open for media stored in project [projectId] as [uri]; see the other [uriOf]. */
    fun uriOf(uri: String, projectId: String): String {
        OwnedMedia.projectFileName(uri)?.let { return Uri.fromFile(File(mediaDir(projectId), it)).toString() }
        OwnedMedia.soundId(uri)?.let { return Uri.fromFile(SoundFiles.file(dirs.sounds, it)).toString() }
        OwnedMedia.musicId(uri)?.let(MusicTrack::byId)?.let { return Uri.fromFile(MusicFiles.file(dirs.music, it)).toString() }
        if (OwnedMedia.isArt(uri)) return Uri.fromFile(ArtFiles.file(dirs.art, uri)).toString()
        return uri
    }

    /** The folder of project [projectId]'s own media, made when missing. */
    fun projectMediaDir(projectId: String): File = mediaDir(projectId).apply { mkdirs() }

    /** A new file for project [projectId], named `<prefix>-<id>.<extension>`; [OwnedMedia.projectUri] of its name points at it. */
    fun newProjectFile(projectId: String, prefix: String, extension: String, id: String): File {
        val name = "$prefix-$id.$extension"
        OwnedMedia.projectUri(name)
        return File(projectMediaDir(projectId), name)
    }

    private fun mediaDir(projectId: String): File {
        require(PROJECT_ID.matches(projectId)) { "Invalid project id" }
        return File(File(dirs.projects, projectId), MEDIA)
    }

    private companion object {
        const val MEDIA = "media"
        val PROJECT_ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
