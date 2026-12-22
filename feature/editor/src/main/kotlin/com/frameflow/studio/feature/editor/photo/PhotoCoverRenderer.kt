package com.frameflow.studio.feature.editor.photo

import com.frameflow.studio.core.media.photo.PhotoExporter
import com.frameflow.studio.core.media.photo.PhotoSpec
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** A photo project's cover: its photo as edited, as a small JPEG; null when it cannot be made. */
fun interface PhotoCoverRenderer {
    suspend fun jpeg(spec: PhotoSpec): ByteArray?
}

class ExporterPhotoCoverRenderer @Inject constructor(private val exporter: PhotoExporter) : PhotoCoverRenderer {
    override suspend fun jpeg(spec: PhotoSpec): ByteArray? = exporter.jpeg(spec)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PhotoCoverModule {
    @Binds
    fun photoCoverRenderer(impl: ExporterPhotoCoverRenderer): PhotoCoverRenderer
}
