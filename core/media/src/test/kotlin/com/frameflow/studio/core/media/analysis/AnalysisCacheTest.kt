package com.frameflow.studio.core.media.analysis

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.analysis.FrameMetrics
import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AnalysisCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dir by lazy { File(folder.root, "analysis") }
    private val cache by lazy {
        val root = folder.root
        AnalysisCache(MediaDirectories(File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), dir, File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders")))
    }

    private val metrics = FrameMetrics(
        meanLuma = 0.42f,
        contrast = 0.2f,
        sharpness = 0.031f,
        colourfulness = 0.18f,
        clipped = 0.01f,
        lumaHistogram = List(16) { if (it == 6) 1f else 0f },
        hueHistogram = List(12) { 1f / 12 },
    )
    private val analysis = MediaAnalysis(
        durationUs = 2_000_000,
        frameRate = 29.97f,
        samples = listOf(AnalysisSample(0, metrics, 0.012f), AnalysisSample(1_000_000, metrics.copy(meanLuma = 0.7f), 0.2f)),
        boundariesUs = listOf(560_000),
        loudnessDb = listOf(-9.1f, -12.5f, -100f),
    )

    @Test
    fun analysisRoundTrips() {
        cache.put("k1", analysis)

        assertEquals(analysis, cache.get("k1"))
        assertNull(cache.get("k2"))
        assertTrue(File(dir, "k1.json").readText().contains("\"version\":${MediaAnalysis.VERSION}"))
    }

    @Test
    fun otherVersionReadsAsMissing() {
        cache.put("old", analysis.copy(version = MediaAnalysis.VERSION - 1))
        cache.put("new", analysis.copy(version = MediaAnalysis.VERSION + 1))

        assertNull(cache.get("old"))
        assertNull(cache.get("new"))
    }

    @Test
    fun truncatedFileReadsAsMissing() {
        cache.put("k1", analysis)
        val file = File(dir, "k1.json")
        file.writeBytes(file.readBytes().copyOf((file.length() / 2).toInt()))
        // A write the process died in the middle of, left behind.
        File(dir, "k2.json.part").writeText("{\"version\":")

        assertNull(cache.get("k1"))
        assertNull(cache.get("k2"))
        cache.put("k1", analysis)
        assertEquals(analysis, cache.get("k1"))
    }

    @Test
    fun clearEmptiesTheCache() {
        cache.put("a", analysis)
        cache.put("b", analysis)
        File(dir, "beats").apply { mkdirs() }.resolve("song.json").writeText("{}")
        assertTrue(cache.sizeBytes() > 2 * 100)

        cache.clear()

        assertEquals(0L, cache.sizeBytes())
        assertNull(cache.get("a"))
        cache.put("a", analysis)
        assertEquals(analysis, cache.get("a"))
    }

    @Test
    fun keyChangesWithSizeOrDate() {
        val asset = MediaAsset(
            id = "a1",
            uri = "content://media/external/video/media/12",
            kind = MediaKind.VIDEO,
            displayName = "clip.mp4",
            mimeType = "video/mp4",
            durationUs = 12_000_000,
            sizeBytes = 4_000_000,
            dateTakenMillis = 1_766_000_000_000,
        )
        val key = cache.keyOf(asset)

        assertTrue(key, key.matches(Regex("[0-9a-f]{64}")))
        assertEquals(key, cache.keyOf(asset.copy(id = "a2", displayName = "renamed.mp4")))
        assertNotEquals(key, cache.keyOf(asset.copy(sizeBytes = 4_000_001)))
        assertNotEquals(key, cache.keyOf(asset.copy(dateTakenMillis = 1_766_000_000_001)))
        assertNotEquals(key, cache.keyOf(asset.copy(dateTakenMillis = null)))
        assertNotEquals(key, cache.keyOf(asset.copy(durationUs = 12_000_001)))
        assertNotEquals(key, cache.keyOf(asset.copy(uri = "content://media/external/video/media/13")))
    }
}
