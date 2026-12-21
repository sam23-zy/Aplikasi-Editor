package com.frameflow.studio.di

import android.content.Context
import coil3.SingletonImageLoader
import com.frameflow.studio.core.data.storage.ThumbnailCache
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The thumbnail cache is Coil's: memory for the current session, disk across restarts. */
class CoilThumbnailCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ThumbnailCache {
    override fun sizeBytes(): Long = SingletonImageLoader.get(context).diskCache?.size ?: 0L

    override fun clear() {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}
