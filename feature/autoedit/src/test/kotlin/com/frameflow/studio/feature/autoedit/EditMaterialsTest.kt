package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.testing.FakeMediaAnalyzer
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeMusicBeats
import com.frameflow.studio.core.testing.FakeMusicLibrary
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.junit.Test

class EditMaterialsTest {
    private val probe = FakeMediaProbe()
    private val analyzer = FakeMediaAnalyzer()
    private val library = FakeMusicLibrary()
    private val beats = FakeMusicBeats()
    private var nextId = 0
    private val materials = EditMaterials(probe, analyzer, library, beats, IdGenerator { "n${++nextId}" }, Clock { 7_000 })

    private fun video(n: Int) = "content://media/external/video/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.VIDEO, "VID_$n.mp4", "video/mp4", 8_000_000, 1920, 1080, hasAudio = true)
    }

    private fun photo(n: Int) = "content://media/external/images/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.IMAGE, "IMG_$n.jpg", "image/jpeg", 0, 4000, 3000, dateTakenMillis = 11)
    }

    private fun song(n: Int) = "content://media/external/audio/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.AUDIO, "Song $n.mp3", "audio/mpeg", 90_000_000, hasAudio = true)
    }

    @Test
    fun lookKeepsThePickedOrderAndCountsTheUnreadable() = runTest {
        val broken = "content://media/external/video/media/404".also { probe.failing += it }
        val uris = listOf(video(1), broken, photo(2), song(3), video(4))
        val progress = mutableListOf<Pair<Int, Int>>()

        val looked = materials.look(uris, dates = listOf(0, 0, 99, 0, 55)) { done, total -> progress += done to total }

        assertEquals(listOf("VID_1.mp4", "IMG_2.jpg", "VID_4.mp4"), looked.items.map { it.asset.displayName })
        assertEquals(2, looked.unreadable)
        // Each gets an id of its own and the date the gallery gave, or its own without one.
        assertEquals(3, looked.items.map { it.asset.id }.toSet().size)
        assertEquals(listOf(null, 99L, 55L), looked.items.map { it.asset.dateTakenMillis })
        assertEquals(listOf(7_000L), looked.items.map { it.asset.importedAtMillis }.distinct())
        assertEquals(looked.items.map { it.asset.id }, analyzer.analyzed)
        assertEquals(2 to 5, progress.first())
        assertEquals(5 to 5, progress.last())
    }

    @Test
    fun lookOneGivesNullForAnUnreadableFile() = runTest {
        val broken = "content://media/external/video/media/404".also { probe.failing += it }
        // A video nothing could be measured in cannot fill a slot. It is looked at first, so it is given id n1.
        analyzer.analyses["n1"] = null
        assertNull(materials.lookOne(video(5), dateMillis = 0))

        val item = assertNotNull(materials.lookOne(photo(1), dateMillis = 42))
        assertEquals("IMG_1.jpg", item.asset.displayName)
        assertEquals(42L, item.asset.dateTakenMillis)
        assertNotNull(item.analysis)
        assertNull(materials.lookOne(broken, dateMillis = 0))
        assertNull(materials.lookOne(song(2), dateMillis = 0))
        assertNotNull(materials.lookOne(video(6), dateMillis = 0)?.analysis)
    }

    @Test
    fun libraryMusicIsMadeOnce() = runTest {
        val choice = MusicChoice.Library(MusicTrack.NEON_RUSH.id)
        val statuses = mutableListOf<MusicStatus>()

        val first = assertIs<MadeMusic.Ready>(materials.music(choice) { statuses += it })
        val again = assertIs<MadeMusic.Ready>(materials.music(choice) { statuses += it })

        assertEquals(listOf(MusicTrack.NEON_RUSH), library.ensured)
        assertEquals(first.music, again.music)
        assertEquals(listOf(MusicStatus.PREPARING, MusicStatus.READY, MusicStatus.READY), statuses)
        assertEquals(MusicTrack.NEON_RUSH.beatGrid(), first.music.grid)
        assertEquals(0L, first.music.startUs)
        assertEquals(MadeMusic.None, materials.music(MusicChoice.None) { statuses += it })
        assertEquals(MusicStatus.NONE, statuses.last())
    }

    @Test
    fun phoneMusicStartsOnItsFirstBeat() = runTest {
        val uri = song(1)
        beats.grid = com.frameflow.studio.core.autoedit.beat.BeatGrid(120.0, listOf(300_000L, 800_000L, 1_300_000L), emptyList(), 0.9f)
        val statuses = mutableListOf<MusicStatus>()

        val made = assertIs<MadeMusic.Ready>(materials.music(MusicChoice.Phone(uri, "Our song")) { statuses += it })

        assertEquals(300_000L, made.music.startUs)
        assertEquals("Our song", made.music.asset.displayName)
        assertEquals(listOf(MusicStatus.FINDING_BEAT, MusicStatus.READY), statuses)
    }

    @Test
    fun aFailureIsReportedFirstTimeOnly() = runTest {
        library.failure = IOException("disk full")
        val choice = MusicChoice.Library(MusicTrack.OPEN_ROAD.id)
        val statuses = mutableListOf<MusicStatus>()

        assertEquals(MadeMusic.Failed(firstTime = true), materials.music(choice) { statuses += it })
        assertEquals(MadeMusic.Failed(firstTime = false), materials.music(choice) { statuses += it })

        assertEquals(1, library.ensured.size)
        assertEquals(MusicStatus.FAILED, statuses.last())
        assertEquals(true, materials.hasFailed(choice))
        // A song the phone cannot read fails the same way.
        val unreadable = "content://media/external/audio/media/404".also { probe.failing += it }
        assertEquals(MadeMusic.Failed(firstTime = true), materials.music(MusicChoice.Phone(unreadable, "Gone")) { })
        assertEquals(MadeMusic.Failed(firstTime = true), materials.music(MusicChoice.Library("no-such-track")) { })
    }

    @Test
    fun libraryMusicStartsAtItsBar() = runTest {
        // Party Lights is 120 BPM: a bar is 2 s.
        val choice = MusicChoice.Library(MusicTrack.PARTY_LIGHTS.id)

        val fromTwo = assertIs<MadeMusic.Ready>(materials.music(choice, startBar = 2) { })
        val fromStart = assertIs<MadeMusic.Ready>(materials.music(choice) { })

        assertEquals(4_000_000L, fromTwo.music.startUs)
        assertEquals(0L, fromStart.music.startUs)
        assertEquals(listOf(MusicTrack.PARTY_LIGHTS, MusicTrack.PARTY_LIGHTS), library.ensured)
    }
}
