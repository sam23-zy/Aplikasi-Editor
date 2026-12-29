package com.frameflow.studio.core.data.di

import android.content.Context
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.data.files.ContentResolverDocumentStreams
import com.frameflow.studio.core.data.files.DocumentStreams
import com.frameflow.studio.core.data.fonts.DefaultFontLibrary
import com.frameflow.studio.core.data.fonts.FontLibrary
import com.frameflow.studio.core.data.fonts.FontsDir
import com.frameflow.studio.core.data.looks.DefaultLookLibrary
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.looks.LooksDir
import com.frameflow.studio.core.data.project.DefaultProjectRepository
import com.frameflow.studio.core.data.project.ProjectDocumentStore
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.settings.DefaultSettingsRepository
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.data.storage.ProjectsDir
import com.frameflow.studio.core.data.storage.TempDir
import com.frameflow.studio.core.data.templates.FileTemplateStore
import com.frameflow.studio.core.data.templates.TemplateStore
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.media.files.filesFolder
import com.frameflow.studio.core.media.text.FontSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** App-private folders. Original media is never stored here. */
data class AppDirectories(val projects: File, val thumbnailCache: File, val temp: File)

@Module
@InstallIn(SingletonComponent::class)
internal interface DataBindingsModule {
    @Binds
    fun projectRepository(impl: DefaultProjectRepository): ProjectRepository

    @Binds
    fun settingsRepository(impl: DefaultSettingsRepository): SettingsRepository

    @Binds
    fun documentStreams(impl: ContentResolverDocumentStreams): DocumentStreams

    @Binds
    fun lookLibrary(impl: DefaultLookLibrary): LookLibrary

    @Binds
    fun lutSource(impl: DefaultLookLibrary): LutSource

    @Binds
    fun fontLibrary(impl: DefaultFontLibrary): FontLibrary

    @Binds
    fun fontSource(impl: DefaultFontLibrary): FontSource

    @Binds
    fun templateStore(impl: FileTemplateStore): TemplateStore
}

@Module
@InstallIn(SingletonComponent::class)
internal object DataProvidersModule {
    @Provides
    @Singleton
    fun directories(@ApplicationContext context: Context, media: MediaDirectories) = AppDirectories(
        projects = media.projects,
        thumbnailCache = File(context.cacheFolder(), "thumbnails"),
        temp = File(context.cacheFolder(), "tmp"),
    )

    @Provides
    @Singleton
    fun documentStore(directories: AppDirectories) = ProjectDocumentStore(directories.projects)

    @Provides
    @ProjectsDir
    fun projectsDir(directories: AppDirectories): File = directories.projects

    @Provides
    @TempDir
    fun tempDir(directories: AppDirectories): File = directories.temp

    @Provides
    @LooksDir
    fun looksDir(@ApplicationContext context: Context): File = File(context.filesFolder(), "looks")

    @Provides
    @FontsDir
    fun fontsDir(media: MediaDirectories): File = media.fonts

    @Provides
    fun clock(): Clock = Clock.System

    @Provides
    fun ids(): IdGenerator = IdGenerator.Uuid

    @Provides
    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
