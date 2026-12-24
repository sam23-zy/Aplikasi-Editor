package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.media.analysis.MediaAnalyzer
import com.frameflow.studio.core.media.audio.MusicBeats
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.IOException
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The picked media as looked through: what could be read, with what analysis measured, and how many could not be read. */
internal class LookedMedia(val items: List<PlanItem>, val unreadable: Int)

/** Music made ready for an edit. */
internal sealed interface MadeMusic {
    data object None : MadeMusic

    data class Ready(val music: PlanMusic) : MadeMusic

    /** It could not be made or read; [firstTime] is false when that was already found and said. */
    data class Failed(val firstTime: Boolean) : MadeMusic
}

/**
 * What Auto Edit and templates make their edits from: the person's media, probed and analysed,
 * and music made ready. Music made, and music that failed, is remembered for the life of this
 * object, so going back to a choice is immediate and a failure is said once.
 */
internal class EditMaterials @Inject constructor(
    private val probe: MediaProbe,
    private val analyzer: MediaAnalyzer,
    private val library: MusicLibrary,
    private val beats: MusicBeats,
    private val ids: IdGenerator,
    private val clock: Clock,
) {
    private val made = HashMap<Pair<MusicChoice, Int>, PlanMusic>()
    private val failed = HashSet<MusicChoice>()

    /**
     * Probes [uris] a few at a time and analyses what can be read, keeping their order; [dates]
     * are the gallery's dates, 0 for none. [onProgress] counts the unreadable ones as done.
     */
    suspend fun look(uris: List<String>, dates: List<Long>, onProgress: (done: Int, total: Int) -> Unit): LookedMedia {
        val total = uris.size
        val now = clock.nowMillis()
        val readable = coroutineScope {
            val lanes = Semaphore(PROBES_AT_A_TIME)
            uris.mapIndexed { index, uri -> async { lanes.withPermit { probed(uri, dates.getOrNull(index) ?: 0, now) } } }.awaitAll()
        }.filterNotNull()
        val unreadable = total - readable.size
        onProgress(unreadable, total)
        val analyses = if (readable.isEmpty()) emptyMap() else analyzer.analyzeAll(readable) { done, _ -> onProgress(unreadable + done, total) }
        return LookedMedia(readable.map { PlanItem(it, analyses[it.id]) }, unreadable)
    }

    /** One photo or video, looked through; null when it cannot be read, or nothing could be measured in a video. */
    suspend fun lookOne(uri: String, dateMillis: Long): PlanItem? {
        val asset = probed(uri, dateMillis, clock.nowMillis()) ?: return null
        val analysis = analyzer.analyzeAll(listOf(asset)) { _, _ -> }[asset.id]
        return PlanItem(asset, analysis).takeIf { asset.kind == MediaKind.IMAGE || analysis != null }
    }

    /**
     * [choice] made ready, a library track from bar [startBar]. [onStatus] follows the steps: a
     * track rendered on the phone, a song's beat found, then ready or failed.
     */
    suspend fun music(choice: MusicChoice, startBar: Int = 0, onStatus: (MusicStatus) -> Unit): MadeMusic {
        if (choice == MusicChoice.None) return MadeMusic.None.also { onStatus(MusicStatus.NONE) }
        val key = choice to if (choice is MusicChoice.Library) startBar.coerceAtLeast(0) else 0
        made[key]?.let { return MadeMusic.Ready(it).also { onStatus(MusicStatus.READY) } }
        if (choice in failed) return MadeMusic.Failed(firstTime = false).also { onStatus(MusicStatus.FAILED) }
        val music = try {
            when (choice) {
                is MusicChoice.Library -> libraryMusic(choice, key.second, onStatus)
                is MusicChoice.Phone -> phoneMusic(choice, onStatus)
                MusicChoice.None -> null
            }
        } catch (_: IOException) {
            null
        }
        if (music == null) {
            failed += choice
            onStatus(MusicStatus.FAILED)
            return MadeMusic.Failed(firstTime = true)
        }
        made[key] = music
        onStatus(MusicStatus.READY)
        return MadeMusic.Ready(music)
    }

    /** Whether [choice] could not be made or read. */
    fun hasFailed(choice: MusicChoice): Boolean = choice in failed

    /** A probed photo or video with an id of its own and the gallery's date, if it gave one; null for anything else. */
    private suspend fun probed(uri: String, dateMillis: Long, now: Long): MediaAsset? {
        val asset = probe.probe(uri, hint = null).getOrNull()?.takeIf { it.isVisual } ?: return null
        return asset.copy(id = ids.newId(), dateTakenMillis = dateMillis.takeIf { it > 0 } ?: asset.dateTakenMillis, importedAtMillis = now)
    }

    /** A library track, rendered on the phone first when it is not yet: its beats are known exactly. */
    private suspend fun libraryMusic(choice: MusicChoice.Library, startBar: Int, onStatus: (MusicStatus) -> Unit): PlanMusic? {
        val track = MusicTrack.byId(choice.trackId) ?: return null
        if (!library.isReady(track)) onStatus(MusicStatus.PREPARING)
        library.ensure(track)
        val grid = track.beatGrid()
        val startUs = (startBar.toLong() * BEATS_PER_BAR * MICROS_PER_MINUTE / track.bpm).roundToLong()
        return PlanMusic(library.asset(track, ids.newId(), clock.nowMillis()), grid, startUs = startUs)
    }

    /** A song from the phone, starting on its first beat once its beats are found. */
    private suspend fun phoneMusic(choice: MusicChoice.Phone, onStatus: (MusicStatus) -> Unit): PlanMusic? {
        onStatus(MusicStatus.FINDING_BEAT)
        val probed = probe.probe(choice.uri, hint = null).getOrNull()?.takeIf { it.kind == MediaKind.AUDIO } ?: return null
        val asset = probed.copy(id = ids.newId(), displayName = choice.name.ifBlank { probed.displayName }, importedAtMillis = clock.nowMillis())
        val grid = beats.grid(asset) ?: return null
        return PlanMusic(asset, grid, startUs = grid.beatsUs.firstOrNull() ?: 0)
    }

    private companion object {
        const val PROBES_AT_A_TIME = 4
        const val BEATS_PER_BAR = 4
        const val MICROS_PER_MINUTE = 60_000_000.0
    }
}
