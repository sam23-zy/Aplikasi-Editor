package com.frameflow.studio.core.ai.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.ai.framing.MlKitFaceFinder
import com.frameflow.studio.core.ai.mlkit.PlayModules
import com.frameflow.studio.core.ai.nano.MlKitNanoModel
import com.frameflow.studio.core.media.analysis.FrameSampler
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Face detection on the phone, through Google Play services, on a drawn face. A drawing may not be
 * taken for a face, so finding none is allowed; what is found must be a whole, valid shape inside
 * the picture. Where the emulator cannot give the model, the test logs why and is skipped.
 */
@RunWith(AndroidJUnit4::class)
class FaceFinderDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val root = File(context.cacheDir, "face-device-test")
    private val locator = MediaLocator(
        MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"), File(root, "music"), File(root, "art"), File(root, "templates"), File(root, "placeholders")),
    )

    @After
    fun clear() {
        root.deleteRecursively()
    }

    /** A 480 × 480 picture: a skin-toned face with dark eyes, brows and a mouth on grey. */
    private fun drawnFace(): MediaAsset {
        val bitmap = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        android.graphics.Canvas(bitmap).apply {
            drawColor(Color.rgb(128, 128, 128))
            drawOval(RectF(140f, 100f, 340f, 380f), paint.apply { color = Color.rgb(224, 172, 140) })
            paint.color = Color.rgb(40, 30, 30)
            drawOval(RectF(185f, 200f, 220f, 222f), paint)
            drawOval(RectF(260f, 200f, 295f, 222f), paint)
            drawRect(RectF(180f, 180f, 225f, 188f), paint)
            drawRect(RectF(255f, 180f, 300f, 188f), paint)
            drawOval(RectF(205f, 300f, 275f, 325f), paint.apply { color = Color.rgb(150, 50, 60) })
        }
        val file = File(root.apply { mkdirs() }, "face.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return MediaAsset(id = "face", uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = "face.png", mimeType = "image/png", width = 480, height = 480)
    }

    @Test
    fun searchesAGeneratedFace() = runBlocking {
        val installer = PlayModules(context, MlKitNanoModel())
        var status = installer.status(AiEngine.FACES)
        if (status.state == EngineState.DOWNLOADABLE || status.state == EngineState.DOWNLOADING) {
            status = withTimeoutOrNull(120_000) { installer.install(AiEngine.FACES) {} } ?: status
        }
        if (status.state != EngineState.READY) {
            Log.w("FfDiag", "face module ${status.state} ${status.reason}")
            assumeTrue("The face model is not on this phone", false)
        }
        val finder = MlKitFaceFinder(UprightPictures(context), locator, installer, FrameSampler(context), Dispatchers.IO)

        val result = finder.findFaces("p1", drawnFace()) {}

        Log.w("FfDiag", "faces result ${result.javaClass.simpleName} ${(result as? FacesResult.Found)?.faces?.size}")
        assertTrue("$result", result is FacesResult.Found || result == FacesResult.NoFace)
        if (result is FacesResult.Found) {
            result.faces.forEach { face ->
                assertTrue("$face", face.isValid)
                assertTrue("${face.oval}", face.oval.all { it.x in -0.05f..1.05f && it.y in -0.05f..1.05f })
            }
        }
    }
}
