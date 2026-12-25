package com.frameflow.studio.feature.editor.photo

import android.graphics.Bitmap
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * A project's photo read upright, its stored turn applied and nothing else, as it is sent to be
 * erased: what the Erase tool is brushed on.
 */
fun interface UprightPhotoSource {
    /** [photo] of project [projectId] upright, at most [maxLongSide] on its long side; null when it cannot be read. */
    suspend fun upright(projectId: String, photo: MediaAsset, maxLongSide: Int): Bitmap?
}

class DecodedUprightPhotos @Inject constructor(
    private val pictures: UprightPictures,
    private val locator: MediaLocator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : UprightPhotoSource {
    override suspend fun upright(projectId: String, photo: MediaAsset, maxLongSide: Int): Bitmap? = withContext(io) {
        try {
            pictures.decode(locator.uriOf(photo, projectId), photo.rotationDegrees, maxLongSide)
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface UprightPhotoModule {
    @Binds
    fun uprightPhotoSource(impl: DecodedUprightPhotos): UprightPhotoSource
}
