package com.frameflow.studio.core.media.export

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaScannerConnection

@RunWith(AndroidJUnit4::class)
class GallerySaverKindTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val saver = GallerySaver(context).apply { scanTimeoutMillis = 50 }
    private val music get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "FRAMEFLOW")

    @After
    fun reset() {
        ShadowMediaScannerConnection.reset()
        music.deleteRecursively()
    }

    @Test
    fun audioGoesToTheMusicCollection() {
        assertEquals(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), saver.collectionOf(SavedKind.AUDIO))
        assertEquals("Music/FRAMEFLOW", saver.folderName(SavedKind.AUDIO))
        assertEquals(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), saver.collectionOf(SavedKind.VIDEO))
        assertEquals(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), saver.collectionOf(SavedKind.PHOTO))
    }

    @Test
    @Config(sdk = [28])
    fun olderAndroidCopiesAudioIntoMusicFRAMEFLOW() = runBlocking {
        val source = File(context.cacheDir, "voice.wav").apply { writeBytes(ByteArray(500) { it.toByte() }) }

        val saved = saver.save(source, "Voiceover.wav", "audio/x-wav", SavedKind.AUDIO)

        assertContentEquals(source.readBytes(), File(music, "Voiceover.wav").readBytes())
        val insert = shadowOf(context.contentResolver).insertStatements.single()
        assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, insert.uri)
        assertTrue(saved.toString().startsWith(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString()))
    }

    @Test
    @Config(sdk = [28])
    fun olderAndroidUsesTheOldCollections() {
        assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, saver.collectionOf(SavedKind.AUDIO))
        assertEquals(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, saver.collectionOf(SavedKind.VIDEO))
    }
}
