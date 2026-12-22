package com.frameflow.studio.core.media.di

import android.content.Context
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.capabilities.AndroidVideoEncoderCapabilities
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.VideoEncoderCapabilities
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.color.MediaLookPictures
import com.frameflow.studio.core.media.photo.PhotoPreviewFactory
import com.frameflow.studio.core.media.photo.PhotoPreviewRendererFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.media.probe.AndroidMediaAccess
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.AndroidMediaStoreSource
import com.frameflow.studio.core.media.store.MediaStoreSource
import com.frameflow.studio.core.media.thumbnail.AndroidProjectThumbnailGenerator
import com.frameflow.studio.core.media.thumbnail.ProjectThumbnailGenerator
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaBindingsModule {
    @Binds
    abstract fun mediaStoreSource(impl: AndroidMediaStoreSource): MediaStoreSource

    @Binds
    abstract fun mediaProbe(impl: AndroidMediaProbe): MediaProbe

    @Binds
    abstract fun mediaAccess(impl: AndroidMediaAccess): MediaAccess

    @Binds
    abstract fun projectThumbnailGenerator(impl: AndroidProjectThumbnailGenerator): ProjectThumbnailGenerator

    @Binds
    abstract fun encoderCatalog(impl: AndroidEncoderCatalog): EncoderCatalog

    @Binds
    abstract fun videoEncoderCapabilities(impl: AndroidVideoEncoderCapabilities): VideoEncoderCapabilities

    @Binds
    abstract fun photoPreviewFactory(impl: PhotoPreviewRendererFactory): PhotoPreviewFactory

    @Binds
    abstract fun lookPictures(impl: MediaLookPictures): LookPictureSource
}

@Module
@InstallIn(SingletonComponent::class)
object MediaProvidersModule {
    @Provides
    fun previewPlayerFactory(@ApplicationContext context: Context): PreviewPlayerFactory =
        PreviewPlayerFactory { ProjectPreviewPlayer(context) }
}
