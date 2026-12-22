package com.frameflow.studio.feature.export.di

import com.frameflow.studio.feature.export.AndroidExportServiceStarter
import com.frameflow.studio.feature.export.ExportController
import com.frameflow.studio.feature.export.ExportEngine
import com.frameflow.studio.feature.export.ExportManager
import com.frameflow.studio.feature.export.ExportServiceStarter
import com.frameflow.studio.feature.export.MediaExportEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The app's one [ExportController]. Kept apart from the engines so a test can put its own in. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ExportControllerModule {
    @Binds
    abstract fun controller(impl: ExportManager): ExportController
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ExportEngineModule {
    @Binds
    abstract fun engine(impl: MediaExportEngine): ExportEngine

    @Binds
    abstract fun serviceStarter(impl: AndroidExportServiceStarter): ExportServiceStarter
}
