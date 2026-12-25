package com.frameflow.studio.di

import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.data.storage.ThumbnailCache
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun thumbnailCache(impl: CoilThumbnailCache): ThumbnailCache

    @Binds
    abstract fun appLocales(impl: SystemAppLocales): AppLocales
}
