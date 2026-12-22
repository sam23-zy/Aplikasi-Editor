package com.frameflow.studio.core.media.probe

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidMediaAccessTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val access = AndroidMediaAccess(ApplicationProvider.getApplicationContext(), Dispatchers.Unconfined)

    @Test
    fun existingFileIsReadable() = runTest {
        val file = folder.newFile("clip.mp4").apply { writeBytes(ByteArray(8)) }

        assertTrue(access.isReadable(Uri.fromFile(file).toString()))
    }

    @Test
    fun deletedFileIsNotReadable() = runTest {
        assertFalse(access.isReadable(Uri.fromFile(File(folder.root, "gone.mp4")).toString()))
    }

    @Test
    fun folderIsNotReadable() = runTest {
        assertFalse(access.isReadable(Uri.fromFile(folder.newFolder("media")).toString()))
    }

    @Test
    fun contentThatNoAppProvidesIsNotReadable() = runTest {
        assertFalse(access.isReadable("content://com.example.gone/video/1"))
    }
}
