package com.frameflow.studio.core.ai.cutout

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.TestInstaller
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.mlkit.SubjectModel
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubjectCutterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installer = TestInstaller()
    private val model = TestSubjectModel()
    private lateinit var locator: MediaLocator
    private lateinit var cutter: MlKitSubjectCutter
    private lateinit var picture: MediaAsset

    @Before
    fun setUp() {
        val root = folder.newFolder()
        locator = testLocator(root)
        var next = 0
        cutter = MlKitSubjectCutter(UprightPictures(context), locator, installer, { "m${++next}" }, Clock { 42 }, Dispatchers.Unconfined, model)
        val photo = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
            for (x in 26..38) for (y in 18..30) setPixel(x, y, Color.RED)
        }
        val file = File(root, "beach.png")
        file.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        picture = MediaAsset(id = "pic", uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = "beach.jpg", mimeType = "image/png", width = 64, height = 48)
    }

    private fun mediaFiles(): List<String> = locator.projectMediaDir("p1").list().orEmpty().sorted()

    private fun fileOf(uri: String) = File(locator.projectMediaDir("p1"), checkNotNull(OwnedMedia.projectFileName(uri)))

    @Test
    fun aSubjectWritesAGreyMaskInTheProject() = runTest {
        val result = cutter.findSubject("p1", picture) {}

        val mask = assertIs<CutoutResult.Mask>(result)
        assertTrue(OwnedMedia.isCutoutFile(mask.maskUri), mask.maskUri)
        val png = BitmapFactory.decodeFile(fileOf(mask.maskUri).path)
        assertEquals(64 to 48, png.width to png.height)
        assertEquals(255, Color.red(png.getPixel(32, 24)))
        assertEquals(0, Color.red(png.getPixel(1, 1)))
        assertEquals(listOf(fileOf(mask.maskUri).name), mediaFiles())
    }

    @Test
    fun noSubjectWritesNothing() = runTest {
        model.confidence = { _, _ -> 0.1f }

        assertEquals(CutoutResult.NoSubject, cutter.findSubject("p1", picture) {})
        assertEquals(CutoutResult.NoSubject, cutter.cutOut("p1", picture) {})
        assertTrue(mediaFiles().isEmpty())
    }

    @Test
    fun aCutOutPictureKeepsTheSizeAndHasAlpha() = runTest {
        val result = cutter.cutOut("p1", picture) {}

        val asset = assertIs<CutoutResult.Picture>(result).asset
        assertEquals(listOf<Any?>(MediaKind.IMAGE, "image/png", "beach.jpg", 64, 48, 0, 42L), listOf(asset.kind, asset.mimeType, asset.displayName, asset.width, asset.height, asset.rotationDegrees, asset.importedAtMillis))
        assertTrue(OwnedMedia.isCutoutFile(asset.uri), asset.uri)
        val file = fileOf(asset.uri)
        assertEquals(file.length(), asset.sizeBytes)
        val png = BitmapFactory.decodeFile(file.path)
        assertTrue(png.hasAlpha())
        assertEquals(64 to 48, png.width to png.height)
        assertEquals(Color.RED, png.getPixel(32, 24))
        assertEquals(0, Color.alpha(png.getPixel(1, 1)))
    }

    @Test
    fun aMissingModuleIsDownloadedFirst() = runTest {
        installer.status = EngineStatus(EngineState.DOWNLOADABLE)
        val progress = mutableListOf<AiProgress>()

        val result = cutter.findSubject("p1", picture) { progress += it }

        assertIs<CutoutResult.Mask>(result)
        assertEquals(listOf(AiEngine.SUBJECTS), installer.installs)
        assertIs<AiProgress.Downloading>(progress.first())
        assertTrue(AiProgress.Downloading(0.5f) in progress)
        assertTrue(progress.any { it is AiProgress.Working })
    }

    @Test
    fun aFailedDownloadFails() = runTest {
        installer.status = EngineStatus(EngineState.DOWNLOADABLE)
        installer.installResult = EngineStatus(EngineState.DOWNLOADABLE)

        assertEquals(CutoutResult.Failed(AiFailure.DOWNLOAD_FAILED), cutter.findSubject("p1", picture) {})
        assertEquals(0, model.calls)
    }

    @Test
    fun unavailablePlayServicesFails() = runTest {
        installer.status = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)

        assertEquals(CutoutResult.Failed(AiFailure.ENGINE_UNAVAILABLE), cutter.findSubject("p1", picture) {})
        assertTrue(installer.installs.isEmpty())
        assertEquals(0, model.calls)
    }

    @Test
    fun anUnreadablePictureFails() = runTest {
        val missing = picture.copy(uri = Uri.fromFile(File(folder.root, "gone.png")).toString())

        assertEquals(CutoutResult.Failed(AiFailure.UNREADABLE), cutter.cutOut("p1", missing) {})
        assertEquals(0, model.calls)
    }

    @Test
    fun aModelThatFailsIsLoggedWithItsCause() = runTest {
        model.failure = IllegalStateException("model stopped")

        assertEquals(CutoutResult.Failed(AiFailure.ENGINE_FAILED), cutter.findSubject("p1", picture) {})

        val logged = ShadowLog.getLogsForTag(MlKitSubjectCutter.TAG).single()
        assertEquals(Log.WARN, logged.type)
        assertEquals("model stopped", logged.throwable?.message)
    }

    @Test
    fun aMaskOfAnotherSizeIsLoggedWithBothSizes() = runTest {
        model.size = { bitmap -> bitmap.width * bitmap.height / 4 }

        assertEquals(CutoutResult.Failed(AiFailure.ENGINE_FAILED), cutter.findSubject("p1", picture) {})

        val logged = ShadowLog.getLogsForTag(MlKitSubjectCutter.TAG).single()
        assertTrue(logged.msg.contains("768") && logged.msg.contains("3072"), logged.msg)
    }

    @Test
    fun aCancelledFindWritesNoMask() = runTest {
        model.gate = CompletableDeferred()

        val job = launch { cutter.findSubject("p1", picture) {} }
        model.entered.await()
        job.cancelAndJoin()

        assertTrue(mediaFiles().isEmpty(), mediaFiles().toString())
    }

    @Test
    fun findingAgainNeverOverwrites() = runTest {
        val first = assertIs<CutoutResult.Mask>(cutter.findSubject("p1", picture) {})
        val second = assertIs<CutoutResult.Mask>(cutter.findSubject("p1", picture) {})

        assertNotEquals(first.maskUri, second.maskUri)
        assertTrue(fileOf(first.maskUri).exists() && fileOf(second.maskUri).exists())
    }
}

/** A subject that is a disc in the middle of the picture, unless [confidence] says otherwise; waits on [gate] when set. */
internal class TestSubjectModel : SubjectModel {
    var confidence: (x: Int, y: Int) -> Float = { x, y -> if (hypot(x - 32.0, y - 24.0) <= 12) 1f else 0f }
    var gate: CompletableDeferred<Unit>? = null
    val entered = CompletableDeferred<Unit>()
    var calls = 0
    var failure: Exception? = null
    var size: (Bitmap) -> Int = { it.width * it.height }

    override suspend fun confidences(bitmap: Bitmap): FloatArray {
        calls++
        entered.complete(Unit)
        gate?.await()
        failure?.let { throw it }
        return FloatArray(size(bitmap)) { confidence(it % bitmap.width, it / bitmap.width) }
    }
}
