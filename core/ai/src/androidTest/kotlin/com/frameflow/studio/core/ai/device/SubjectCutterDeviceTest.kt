package com.frameflow.studio.core.ai.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cutout.MlKitSubjectCutter
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.ai.mlkit.PlayModules
import com.frameflow.studio.core.ai.nano.MlKitNanoModel
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Subject segmentation on the phone, through Google Play services. Where the emulator cannot give
 * the model, or the model fails inside its own graph on a 16 KB-page emulator, the test logs why and
 * is skipped.
 */
@RunWith(AndroidJUnit4::class)
class SubjectCutterDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "subject-device-test")
    private val locator = MediaLocator(
        MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
    )

    @After
    fun clear() {
        root.deleteRecursively()
    }

    /** A dark red disc of radius 150 px in the middle of a light grey 640 × 480 picture. */
    private fun discPicture(): MediaAsset {
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bitmap).apply {
            drawColor(Color.rgb(210, 210, 210))
            drawCircle(320f, 240f, 150f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(140, 0, 0) })
        }
        val file = File(root.apply { mkdirs() }, "disc.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return MediaAsset(id = "disc", uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = "disc.png", mimeType = "image/png", width = 640, height = 480)
    }

    @Test
    fun findsTheSubjectOfAGeneratedPicture() = runBlocking {
        val installer = PlayModules(context, MlKitNanoModel())
        var status = installer.status(AiEngine.SUBJECTS)
        if (status.state == EngineState.DOWNLOADABLE || status.state == EngineState.DOWNLOADING) {
            status = withTimeoutOrNull(120_000) { installer.install(AiEngine.SUBJECTS) {} } ?: status
        }
        if (status.state != EngineState.READY) {
            Log.w("FfDiag", "subject module ${status.state} ${status.reason}")
            assumeTrue("The subject model is not on this phone", false)
        }
        var next = 0
        val cutter = MlKitSubjectCutter(UprightPictures(context), locator, installer, IdGenerator { "dev${++next}" }, Clock.System, Dispatchers.IO)

        val result = cutter.findSubject("p1", discPicture()) {}

        Log.w("FfDiag", "subject result $result")
        if (result == CutoutResult.Failed(AiFailure.ENGINE_FAILED) && pageSize() == SIXTEEN_KB) {
            // Play services' subject module fails inside its own graph on the 16 KB-page Android 16
            // emulator (MediaPipe is handed a tensor of no dimensions); Android 14 still checks the mask.
            Log.w("FfDiag", "subject skipped: the engine failed on ${pageSize()}-byte pages")
            assumeTrue("The subject engine fails on this 16 KB-page emulator", false)
        }
        assertTrue("$result", result is CutoutResult.Mask || result == CutoutResult.NoSubject)
        if (result is CutoutResult.Mask) {
            val mask = BitmapFactory.decodeFile(File(locator.projectMediaDir("p1"), OwnedMedia.projectFileName(result.maskUri)!!).path)
            assertEquals(640 to 480, mask.width to mask.height)
            val centre = Color.red(mask.getPixel(320, 240))
            val corner = Color.red(mask.getPixel(5, 5))
            Log.w("FfDiag", "subject mask centre $centre corner $corner")
            assertTrue("centre $centre", centre > 128)
            assertTrue("corner $corner", corner < 128)
        }
    }

    private fun pageSize(): Long = Os.sysconf(OsConstants._SC_PAGESIZE)

    private companion object {
        const val SIXTEEN_KB = 16_384L
    }
}
