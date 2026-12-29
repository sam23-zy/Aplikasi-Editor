package com.frameflow.studio

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.frameflow.studio.core.data.di.AppDirectories
import com.frameflow.studio.core.media.thumbnail.FrameReaders
import com.frameflow.studio.core.media.thumbnail.ThumbnailFetcher
import com.frameflow.studio.core.media.thumbnail.VideoFrameFetcher
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okio.Path.Companion.toOkioPath

@HiltAndroidApp
class FrameflowApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var startupTasks: StartupTasks

    @Inject
    lateinit var directories: AppDirectories

    @Inject
    lateinit var frameReaders: FrameReaders

    override fun onCreate() {
        DebugChecks.install()
        super.onCreate()
        startupTasks.run()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(ThumbnailFetcher.Factory(context))
                add(ThumbnailFetcher.Key())
                add(VideoFrameFetcher.Factory(frameReaders))
                add(VideoFrameFetcher.Key())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, MEMORY_CACHE_FRACTION).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(directories.thumbnailCache.toOkioPath())
                    .maxSizeBytes(DISK_CACHE_BYTES)
                    .build()
            }
            .build()

    private companion object {
        const val MEMORY_CACHE_FRACTION = 0.15
        const val DISK_CACHE_BYTES = 64L * 1024 * 1024
    }
}
