package com.frameflow.studio.di

import com.frameflow.studio.BuildConfig
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.AppVersionName
import com.frameflow.studio.core.data.storage.ThumbnailCache
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun thumbnailCache(impl: CoilThumbnailCache): ThumbnailCache

    @Binds
    abstract fun appLocales(impl: SystemAppLocales): AppLocales

    companion object {
        /** The version the cloud user agent names, and nothing else about the person or phone. */
        @Provides
        @AppVersionName
        fun versionName(): String = BuildConfig.VERSION_NAME
    }
}
