package com.frameflow.studio.core.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UprightPicturesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val pictures = UprightPictures(ApplicationProvider.getApplicationContext<Context>())

    @Test
    fun theTurnIsReadFromThePhotosOwnTags() {
        assertEquals(90, pictures.rotationOf(uri(jpeg("turned.jpg", ExifInterface.ORIENTATION_ROTATE_90))))
        assertEquals(0, pictures.rotationOf(uri(jpeg("upright.jpg", ExifInterface.ORIENTATION_NORMAL))))
    }

    @Test
    fun aPhotoThatCannotBeReadIsTakenAsUpright() {
        assertEquals(0, pictures.rotationOf(uri(File(folder.root, "missing.jpg"))))
    }

    private fun uri(file: File) = Uri.fromFile(file).toString()

    private fun jpeg(name: String, orientation: Int): File {
        val file = folder.newFile(name)
        file.outputStream().use { Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file
    }
}
