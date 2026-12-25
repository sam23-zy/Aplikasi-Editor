package com.frameflow.studio.core.ai.framing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.TestInstaller
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.ai.engine.FramingResult
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.ai.engine.overall
import com.frameflow.studio.core.ai.faceContours
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.media.analysis.FrameReader
import com.frameflow.studio.core.media.analysis.IntFrame
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.ai.EngineState
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FaceFinderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val installer = TestInstaller()
    private val model = TestFaceModel()
    private val frames = TestFrames()
    private lateinit var finder: MlKitFaceFinder

    @Before
    fun setUp() {
        finder = MlKitFaceFinder(UprightPictures(context), testLocator(folder.newFolder()), installer, frames, Dispatchers.Unconfined) { model }
    }

    private fun photo(width: Int, height: Int, id: String = "pic"): MediaAsset {
        val file = folder.newFile("$id.png")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return MediaAsset(id = id, uri = Uri.fromFile(file).toString(), kind = MediaKind.IMAGE, displayName = "$id.png", mimeType = "image/png", width = width, height = height)
    }

    private fun video(id: String, durationUs: Long = 600_000_000) = MediaAsset(
        id = id, uri = "content://media/external/video/media/$id", kind = MediaKind.VIDEO, displayName = "$id.mp4",
        mimeType = "video/mp4", durationUs = durationUs, width = 1920, height = 1080, hasAudio = true,
    )

    private fun clip(id: String, assetId: String, startUs: Long, sourceStartUs: Long = 0, sourceEndUs: Long) =
        Clip(id = id, assetId = assetId, startUs = startUs, sourceStartUs = sourceStartUs, sourceEndUs = sourceEndUs)

    private fun document(assets: List<MediaAsset>, vararg clips: Clip) = ProjectDocument(
        id = "p1", name = "Talk", type = ProjectType.VIDEO, canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        assets = assets, timeline = Timeline(listOf(Track(id = "main", kind = TrackKind.MAIN, clips = clips.toList()))),
        createdAtMillis = 1_000, updatedAtMillis = 1_000,
    )

    @Test
    fun upToTenFacesLargestFirst() = runTest {
        // Twelve faces in a grid of 500 px cells, each 10 px wider than the one before.
        model.boxAnswer = { _, _, _ ->
            List(12) { i ->
                val size = 100f + 10 * i
                val cx = 250f + 500 * (i % 4)
                val cy = 250f + 500 * (i / 4)
                PixelBox(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
            }
        }

        val result = finder.findFaces("p1", photo(2000, 1500)) {}

        // Each face's contours fill its crop, so each oval is centred on its box.
        val faces = assertIs<FacesResult.Found>(result).faces
        assertEquals(10, faces.size)
        assertEquals(10, model.contourCrops.size)
        faces.zip((11 downTo 2).toList()).forEach { (face, i) ->
            assertEquals((250f + 500 * (i % 4)) / 2000, face.oval.map { it.x }.average().toFloat(), 1e-3f)
            assertEquals((250f + 500 * (i / 4)) / 1500, face.oval.map { it.y }.average().toFloat(), 1e-3f)
        }
        assertEquals(listOf(Triple(2000 to 1500, true, 0.05f)), model.boxCalls)
    }

    @Test
    fun facesUnderFivePercentWideAreIgnored() = runTest {
        model.boxAnswer = { _, _, _ -> listOf(PixelBox(100f, 100f, 149f, 149f), PixelBox(500f, 300f, 551f, 351f)) }

        val result = finder.findFaces("p1", photo(1000, 800)) {}

        assertEquals(1, assertIs<FacesResult.Found>(result).faces.size)
        assertEquals(1, model.contourCrops.size)
    }

    @Test
    fun contoursAreSearchedInACropWithAFortyPercentMargin() = runTest {
        // A 300 px face in the middle of the photo: 120 px more on each side.
        model.boxAnswer = { _, _, _ -> listOf(PixelBox(450f, 300f, 750f, 600f)) }

        val result = finder.findFaces("p1", photo(1200, 900)) {}

        assertEquals(listOf(540 to 540), model.contourCrops)
        val oval = assertIs<FacesResult.Found>(result).faces.single().oval
        // The first point of the face contour is at the right of the crop's middle.
        assertEquals((270 + 243 + 330) / 1200f, oval.first().x, 1e-3f)
        assertEquals((270 + 180) / 900f, oval.first().y, 1e-3f)
    }

    @Test
    fun smallFacesAreEnlargedForContours() = runTest {
        // A 100 px face: its 180 px crop, from (410, 310), is searched at 2.4 times, so the face is 240 px wide.
        model.boxAnswer = { _, _, _ -> listOf(PixelBox(450f, 350f, 550f, 450f)) }

        val result = finder.findFaces("p1", photo(1000, 800)) {}

        assertEquals(listOf(432 to 432), model.contourCrops)
        // The face contour starts at (410.4, 216) of the enlarged crop: (171, 90) of the crop.
        val first = assertIs<FacesResult.Found>(result).faces.single().oval.first()
        assertEquals((171 + 410) / 1000f, first.x, 2e-3f)
        assertEquals((90 + 310) / 800f, first.y, 2e-3f)
    }

    @Test
    fun noFaceFound() = runTest {
        model.boxAnswer = { _, _, _ -> emptyList() }
        assertEquals(FacesResult.NoFace, finder.findFaces("p1", photo(640, 480)) {})
        assertTrue(model.contourCrops.isEmpty())

        model.boxAnswer = { _, _, _ -> listOf(PixelBox(100f, 100f, 300f, 300f)) }
        model.contourAnswer = { null }
        assertEquals(FacesResult.NoFace, finder.findFaces("p1", photo(640, 480, "other")) {})
    }

    @Test
    fun unavailablePlayServicesFails() = runTest {
        installer.status = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.PLAY_SERVICES_MISSING)

        assertEquals(FacesResult.Failed(AiFailure.ENGINE_UNAVAILABLE), finder.findFaces("p1", photo(640, 480)) {})
        assertEquals(FramingResult.Failed(AiFailure.ENGINE_UNAVAILABLE), finder.followFaces("p1", document(listOf(video("v")), clip("c1", "v", 0, sourceEndUs = 2_000_000))) {})
        assertTrue(model.boxCalls.isEmpty())
    }

    @Test
    fun followFacesFramesEachVisualClip() = runTest {
        // Video frames (48 × 27) have a face on the right; the photo has none.
        model.boxAnswer = { bitmap, _, _ -> if (bitmap.width == 48) listOf(PixelBox(36f, 8f, 44f, 16f)) else emptyList() }
        val picture = photo(800, 600, "ph")
        val doc = document(listOf(video("v"), picture), clip("c1", "v", 0, sourceEndUs = 2_000_000), clip("c2", "ph", 2_000_000, sourceEndUs = 3_000_000))

        val framings = assertIs<FramingResult.Framed>(finder.followFaces("p1", doc) {}).framings

        assertEquals(listOf("c1", "c2"), framings.map { it.clipId })
        assertTrue(framings[0].followedFaces)
        assertTrue(framings[0].placement.centerX < 0.5f, "${framings[0].placement}")
        assertEquals(false, framings[1].followedFaces)
        assertEquals(0.5f, framings[1].placement.centerX)
        assertEquals((800f / 600) / (9f / 16), framings[1].placement.scale, 1e-3f)
        assertTrue(model.boxCalls.filter { it.first.first == 48 }.all { !it.second && it.third == 0.1f })
        assertEquals(Triple(800 to 600, true, 0.1f), model.boxCalls.last())
    }

    @Test
    fun shortClipsAreLeftAlone() = runTest {
        val doc = document(listOf(video("v")), clip("c1", "v", 0, sourceEndUs = 400_000))

        assertEquals(FramingResult.Framed(emptyList()), finder.followFaces("p1", doc) {})
        assertTrue(frames.opened.isEmpty())
    }

    @Test
    fun samplesAreTwoASecondAndAtMost240() = runTest {
        val doc = document(
            listOf(video("v")),
            clip("c1", "v", 0, sourceStartUs = 2_000_000, sourceEndUs = 12_000_000),
            clip("c2", "v", 10_000_000, sourceEndUs = 600_000_000),
        )

        finder.followFaces("p1", doc) {}

        assertEquals(List(20) { 2_250_000L + 500_000L * it }, frames.times[0])
        assertEquals(240, frames.times[1].size)
        assertEquals(1_250_000L, frames.times[1].first())
        assertTrue(frames.widths.all { it == 480 })
    }

    @Test
    fun progressNamesTheClip() = runTest {
        val doc = document(listOf(video("v")), clip("c1", "v", 0, sourceEndUs = 1_000_000), clip("c2", "v", 1_000_000, sourceEndUs = 1_000_000 + 1_000_000))
        val progress = mutableListOf<AiProgress>()

        finder.followFaces("p1", doc) { progress += it }

        val working = progress.filterIsInstance<AiProgress.Working>()
        assertTrue(working.any { it.part == 1 && it.of == 2 })
        assertTrue(working.any { it.part == 2 && it.of == 2 })
        assertEquals(1f, working.last().overall(), 1e-5f)
        assertEquals(1, model.closes)
    }
}

/** Answers [boxAnswer] and [contourAnswer]; records each search's picture size and options, and each contour crop's size. */
internal class TestFaceModel : FaceModel {
    var boxAnswer: (Bitmap, Boolean, Float) -> List<PixelBox> = { _, _, _ -> emptyList() }
    var contourAnswer: (Bitmap) -> FaceContours? = { faceContours(0f, 0f, it.width.toFloat()) }
    val boxCalls = mutableListOf<Triple<Pair<Int, Int>, Boolean, Float>>()
    val contourCrops = mutableListOf<Pair<Int, Int>>()
    var closes = 0

    override suspend fun boxes(bitmap: Bitmap, accurate: Boolean, minFaceSize: Float): List<PixelBox> {
        boxCalls += Triple(bitmap.width to bitmap.height, accurate, minFaceSize)
        return boxAnswer(bitmap, accurate, minFaceSize)
    }

    override suspend fun contours(bitmap: Bitmap): FaceContours? {
        contourCrops += bitmap.width to bitmap.height
        return contourAnswer(bitmap)
    }

    override fun close() {
        closes++
    }
}

/** Gives grey 48 × 27 frames of any video, recording what was opened and asked. */
internal class TestFrames : FrameSource {
    val opened = mutableListOf<String>()
    val times = mutableListOf<MutableList<Long>>()
    val widths = mutableListOf<Int>()

    override fun open(uri: String): FrameReader {
        opened += uri
        val asked = mutableListOf<Long>().also { times += it }
        return object : FrameReader {
            override fun keyFrame(atUs: Long, widthPx: Int): IntFrame? = null

            override fun exactFrame(atUs: Long, widthPx: Int): IntFrame {
                asked += atUs
                widths += widthPx
                return IntFrame(IntArray(48 * 27) { Color.GRAY }, 48, 27)
            }

            override fun close() = Unit
        }
    }
}
