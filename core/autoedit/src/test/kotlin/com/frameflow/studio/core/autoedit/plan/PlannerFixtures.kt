package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.analysis.FrameMetrics
import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ResolutionPreset
import java.util.concurrent.atomic.AtomicInteger

private val assetIds = AtomicInteger()

internal fun nextId(prefix: String) = "$prefix${assetIds.incrementAndGet()}"

internal val Int.s: Long get() = this * 1_000_000L
internal val Double.s: Long get() = Math.round(this * 1_000_000)

internal fun metrics(
    luma: Float = 0.5f,
    contrast: Float = 0.2f,
    sharpness: Float = 0.5f,
    colour: Float = 0.3f,
    clipped: Float = 0f,
) = FrameMetrics(luma, contrast, sharpness, colour, clipped, List(16) { 1f / 16 }, List(12) { 0f })

internal fun sample(
    atUs: Long,
    sharpness: Float = 0.5f,
    luma: Float = 0.5f,
    contrast: Float = 0.2f,
    colour: Float = 0.3f,
    clipped: Float = 0f,
    motion: Float = 0.3f,
) = AnalysisSample(atUs, metrics(luma, contrast, sharpness, colour, clipped), motion)

/** A sample every 0.5 s over [durationUs], each as [each] makes it. */
internal fun samplesOver(durationUs: Long, each: (atUs: Long) -> AnalysisSample = { sample(it) }): List<AnalysisSample> =
    (0 until durationUs step 500_000L).map(each)

internal fun video(
    id: String = nextId("v"),
    durationUs: Long = 20.s,
    fps: Float = 30f,
    samples: List<AnalysisSample> = samplesOver(durationUs),
    boundariesUs: List<Long> = emptyList(),
    width: Int = 1920,
    height: Int = 1080,
    rotation: Int = 0,
    date: Long? = null,
    loudnessDb: List<Float> = emptyList(),
) = PlanItem(
    asset = MediaAsset(
        id = id,
        uri = "content://media/video/$id",
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        mimeType = "video/mp4",
        durationUs = durationUs,
        width = width,
        height = height,
        rotationDegrees = rotation,
        frameRate = fps,
        hasAudio = true,
        dateTakenMillis = date,
    ),
    analysis = MediaAnalysis(durationUs = durationUs, frameRate = fps, samples = samples, boundariesUs = boundariesUs, loudnessDb = loudnessDb),
)

internal fun photo(
    id: String = nextId("p"),
    width: Int = 4000,
    height: Int = 3000,
    date: Long? = null,
    sharpness: Float = 0.5f,
    luma: Float = 0.5f,
    contrast: Float = 0.2f,
    colour: Float = 0.3f,
) = PlanItem(
    asset = MediaAsset(
        id = id,
        uri = "content://media/image/$id",
        kind = MediaKind.IMAGE,
        displayName = "$id.jpg",
        mimeType = "image/jpeg",
        width = width,
        height = height,
        dateTakenMillis = date,
    ),
    analysis = MediaAnalysis(
        durationUs = 0,
        samples = listOf(sample(0, sharpness = sharpness, luma = luma, contrast = contrast, colour = colour, motion = 0f)),
    ),
)

/**
 * Music with an exact grid of [bars] bars at [bpm] (or a weak one), its first beat [startUs] into
 * the file, where the edit starts, as phone music does.
 */
internal fun music(bpm: Double, bars: Int, startUs: Long = 0, weak: Boolean = false): PlanMusic {
    val exact = BeatGrid.exact(bpm, bars * 4).let { grid ->
        grid.copy(beatsUs = grid.beatsUs.map { it + startUs }, downbeatsUs = grid.downbeatsUs.map { it + startUs })
    }
    val grid = if (weak) exact.copy(confidence = 0.1f) else exact
    val durationUs = Math.round(bars * 4 * 60_000_000.0 / bpm) + startUs
    return PlanMusic(
        asset = MediaAsset(
            id = nextId("m"),
            uri = "ff-music:test-$bpm",
            kind = MediaKind.AUDIO,
            displayName = "Test $bpm",
            mimeType = "audio/mp4",
            durationUs = durationUs,
            hasAudio = true,
        ),
        grid = grid,
        startUs = startUs,
    )
}

/** A request whose new ids come from its own counter, so two equal requests plan equal documents. */
internal fun request(
    items: List<PlanItem>,
    options: AutoEditOptions = AutoEditOptions(),
    music: PlanMusic? = null,
    resolution: ResolutionPreset = ResolutionPreset.P1080,
    frameRate: Int = 30,
    defaultAspect: AspectChoice = AspectChoice.AUTO,
    fallbackName: String = "Cinematic · 24 Dec",
): AutoEditRequest {
    val ids = AtomicInteger()
    return AutoEditRequest(
        items = items,
        options = options,
        music = music,
        resolution = resolution,
        frameRate = frameRate,
        defaultAspect = defaultAspect,
        fallbackName = fallbackName,
        nowMillis = 1_766_000_000_000,
        newId = { "id${ids.incrementAndGet()}" },
    )
}

internal fun AutoEditPlan.mainClips(): List<Clip> = document.timeline.mainTrack?.clips.orEmpty()

internal fun AutoEditPlan.clipsOf(item: PlanItem): List<Clip> = mainClips().filter { it.assetId == item.asset.id }
