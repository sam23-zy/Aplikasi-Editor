package com.frameflow.studio.feature.aistudio.voice

import android.content.Context
import com.frameflow.studio.core.media.export.GallerySaver
import com.frameflow.studio.core.media.export.SavedKind
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Where a voiceover is written first, and the Music folder it is then saved into. */
interface MusicFolder {
    /** A new file in the app's cache to write a voiceover into; its folder is there. */
    fun newCacheFile(): File

    /** Saves [file] into Music/FRAMEFLOW as [displayName]; says whether it could. */
    suspend fun save(file: File, displayName: String): Boolean
}

/** Writes into the app's cache, and saves into Music/FRAMEFLOW through the gallery. */
internal class GalleryMusicFolder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val gallery: GallerySaver,
) : MusicFolder {
    override fun newCacheFile(): File {
        val folder = File(context.cacheDir, CACHE_FOLDER).apply { mkdirs() }
        return File(folder, "voiceover-${UUID.randomUUID()}.wav")
    }

    override suspend fun save(file: File, displayName: String): Boolean = try {
        gallery.save(file, displayName, WAV, SavedKind.AUDIO)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // No room, no permission on Android 8 and 9, or a gallery that would not take it.
        false
    }

    private companion object {
        const val CACHE_FOLDER = "voiceover"
        const val WAV = "audio/wav"
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class VoiceoverModule {
    @Binds
    abstract fun musicFolder(folder: GalleryMusicFolder): MusicFolder
}
