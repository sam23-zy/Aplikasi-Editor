package com.frameflow.studio.core.data.di

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.files.MediaDirectories
import java.io.File
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDirectoriesTest {
    private val app: Context = ApplicationProvider.getApplicationContext()

    /** Asking the system for its folders makes them on the disk, and this runs on the main thread at start-up. */
    private val noDiskContext = object : ContextWrapper(app) {
        override fun getCacheDir(): File = error("getCacheDir looks on the disk")

        override fun getFilesDir(): File = error("getFilesDir looks on the disk")
    }

    @Test
    fun theThumbnailAndTempFoldersAreNamedWithoutLookingOnTheDisk() {
        val projects = File(app.filesDir, "projects")
        val media = MediaDirectories(projects, projects, projects, projects, projects, projects, projects, projects, projects)

        val directories = DataProvidersModule.directories(noDiskContext, media)

        assertEquals(File(app.cacheDir, "thumbnails"), directories.thumbnailCache)
        assertEquals(File(app.cacheDir, "tmp"), directories.temp)
        assertEquals(projects, directories.projects)
    }
}
