package com.frameflow.studio.feature.editor.audio

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.audio.RecordingEnd
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.files.SoundFiles
import com.frameflow.studio.core.media.probe.UnsupportedSoundFormatException
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.EditorEffect
import com.frameflow.studio.feature.editor.EditorMessage
import com.frameflow.studio.feature.editor.EditorTestRig
import com.frameflow.studio.feature.editor.EditorTool
import com.frameflow.studio.feature.editor.EditorViewModel
import com.frameflow.studio.feature.editor.LaneItemUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class EditorAudioTest : EditorTestRig() {

    @Test
    fun pickedMusicGoesAtThePlayheadForTheRestOfTheProject() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 4_000_000)))
        probe.assets[songUri(7)] = song(7, seconds = 60).copy(id = "probed")
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.AUDIO)

        viewModel.onAudioPicked(songUri(7), relinkAssetId = null)

        assertEquals(listOf(songUri(7)), probe.probed)
        val music = viewModel.soundItems().single()
        assertEquals(4_000_000L, music.startUs)
        assertEquals(6_000_000L, music.durationUs, "the rest of the 10 s project")
        assertEquals("probed", music.asset!!.id)
        assertFalse(music.offline)
        assertEquals(music.id, viewModel.uiState.value.selectedClipId)
        assertNull(viewModel.uiState.value.tool, "the Audio menu closes on the new music")

        viewModel.undo()
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun libraryMusicGoesOnASoundLane() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.AUDIO)

        viewModel.onAudioPicked(OwnedMedia.musicUri(MusicTrack.OPEN_ROAD.id), relinkAssetId = null)

        assertEquals(emptyList(), probe.probed, "a built-in track is known without reading it")
        assertTrue(MusicTrack.OPEN_ROAD in music.ensured, "its file is made")
        val item = viewModel.soundItems().single()
        assertEquals("ff-music:open-road", item.asset!!.uri)
        assertEquals("Open Road", item.asset!!.displayName)
        assertEquals(MediaKind.AUDIO, item.asset!!.kind)
        assertEquals(2_000_000L, item.startUs)
        assertFalse(item.offline)
        assertNull(viewModel.uiState.value.tool, "the Audio menu closes on the new music")
    }

    @Test
    fun libraryMusicThatCannotBeMadeIsRefused() = runTest {
        repository.put(threeClips())
        music.failure = IOException("The disk is full")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onAudioPicked(OwnedMedia.musicUri(MusicTrack.OPEN_ROAD.id), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AudioUnreadable), awaitItem())
        }
        assertEquals(listOf(MusicTrack.OPEN_ROAD), music.ensured, "refused because its file could not be made")
        assertEquals(emptyList(), probe.probed)
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun addingASoundWithNoDecoderSaysItsFormat() = runTest {
        repository.put(threeClips())
        probe.failures[songUri(7)] = UnsupportedSoundFormatException("DTS")
        val viewModel = viewModel()
        val before = repository.activeSession("p1")!!.document.value

        viewModel.effects.test {
            viewModel.onAudioPicked(songUri(7), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.SoundFormatUnsupported("DTS")), awaitItem())
        }
        assertEquals(before, repository.activeSession("p1")!!.document.value, "the project is as it was")
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun pickedAudioThatCannotBeReadIsRefused() = runTest {
        repository.put(threeClips())
        probe.failing += songUri(7)
        probe.assets[videoUri(8)] = video(8, seconds = 4)
        probe.assets[songUri(9)] = song(9, seconds = 1).copy(durationUs = MIN_CLIP_US - 1)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onAudioPicked(songUri(7), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AudioUnreadable), awaitItem(), "a file that cannot be opened")
            viewModel.onAudioPicked(videoUri(8), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AudioUnreadable), awaitItem(), "not a sound")
            viewModel.onAudioPicked(songUri(9), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.AudioUnreadable), awaitItem(), "too short to be a clip")
        }
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun fullAudioLanesSaySo() = runTest {
        // Six lanes of sound, each over the whole project.
        var document = threeClips()
        for (n in 1..6) {
            document = document.addAudio(song(10 + n, seconds = 10), atUs = 0, newId = "m$n", newTrackId = { "s$n" }, nowMillis = 2)
        }
        repository.put(document)
        probe.assets[songUri(7)] = song(7, seconds = 3).copy(id = "probed")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.onAudioPicked(songUri(7), relinkAssetId = null)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoRoom(TrackKind.AUDIO)), awaitItem())
            viewModel.addSound(Sound.POP)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoRoom(TrackKind.AUDIO)), awaitItem())
            viewModel.startRecording(reduceNoise = true)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoRoom(TrackKind.AUDIO)), awaitItem())
        }
        assertEquals(6, viewModel.uiState.value.lanes.count { it.kind == TrackKind.AUDIO })
        assertEquals(emptyList(), voice.starts, "no recording starts where it cannot go")
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun soundIsAddedAtThePlayhead() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 2_500_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.SOUNDS)

        viewModel.addSound(Sound.WHOOSH)

        val whoosh = viewModel.soundItems().single()
        assertEquals(2_500_000L, whoosh.startUs)
        assertEquals(Sound.WHOOSH.durationUs, whoosh.durationUs)
        assertEquals("Whoosh", whoosh.asset!!.displayName)
        assertEquals(OwnedMedia.soundUri("whoosh"), whoosh.asset!!.uri)
        assertEquals(whoosh.id, viewModel.uiState.value.selectedClipId)
        assertEquals(EditorTool.SOUNDS, viewModel.uiState.value.tool, "the panel stays open for more")
        // Made into a file as it was checked, so it plays.
        assertTrue(SoundFiles.file(directories.sounds, "whoosh").isFile)
        assertFalse(whoosh.offline)

        // The shortest sounds are clips too; at the same time, they go on another lane.
        viewModel.addSound(Sound.CLICK)
        assertEquals(2, viewModel.uiState.value.lanes.count { it.kind == TrackKind.AUDIO })
        viewModel.undo()
        viewModel.undo()
        assertEquals(emptyList(), viewModel.soundItems())
    }

    @Test
    fun libraryMusicIsRenderedAgainWhenItsFileIsMissing() = runTest {
        val track = MusicTrack.OPEN_ROAD
        val song = music.asset(track, "m1", nowMillis = 1)
        repository.put(threeClips().addAudio(song, atUs = 0, newId = "s1", newTrackId = { "a1" }, nowMillis = 1))

        val viewModel = viewModel()

        assertEquals(listOf(track), music.ensured)
        assertFalse(viewModel.soundItems().single().offline)
    }

    @Test
    fun libraryMusicThatCannotBeMadeIsOffline() = runTest {
        music.failure = IOException("The disk is full")
        val known = music.asset(MusicTrack.NEON_RUSH, "m1", nowMillis = 1)
        val unknown = known.copy(id = "m2", uri = OwnedMedia.musicUri("from-a-later-version"))
        repository.put(
            threeClips()
                .addAudio(known, atUs = 0, newId = "s1", newTrackId = { "a1" }, nowMillis = 1)
                .addAudio(unknown, atUs = 0, newId = "s2", newTrackId = { "a2" }, nowMillis = 1),
        )

        val viewModel = viewModel()

        assertEquals(listOf(true, true), viewModel.soundItems().map { it.offline })
        assertEquals(listOf(MusicTrack.NEON_RUSH), music.ensured, "a track this version does not know is not made")
    }

    @Test
    fun aSoundIsHeardBeforeItIsAdded() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.togglePlay()

        viewModel.previewSound(Sound.DING)

        val preview = audioPreviews.single()
        val file = SoundFiles.file(directories.sounds, "ding")
        assertEquals(listOf(Uri.fromFile(file).toString()), preview.played)
        assertTrue(file.isFile)
        assertEquals(Sound.DING, viewModel.uiState.value.playingSound)
        assertFalse(player.state.value.isPlaying, "the project pauses while a sound plays")

        // The same sound again stops it; it ends by itself too.
        viewModel.previewSound(Sound.DING)
        assertNull(viewModel.uiState.value.playingSound)
        viewModel.previewSound(Sound.POP)
        preview.finish()
        assertNull(viewModel.uiState.value.playingSound)
        assertEquals(emptyList(), viewModel.soundItems(), "hearing is not adding")

        viewModel.close()
        assertTrue(preview.released)
    }

    @Test
    fun recordingIsPlacedWhereItStarted() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RECORD)

        viewModel.startRecording(reduceNoise = true)

        val (file, reduceNoise) = voice.starts.single()
        assertTrue(reduceNoise)
        assertEquals(File(directories.projects, "p1/media"), file.parentFile)
        assertTrue(file.name.startsWith("rec-") && file.name.endsWith(".m4a"), file.name)
        assertTrue(player.muted, "the preview plays muted while recording")
        assertTrue(player.state.value.isPlaying)
        voice.session!!.advance(2_000_000, level = 0.7f)
        assertEquals(RecordingUi(elapsedUs = 2_000_000, level = 0.7f), viewModel.uiState.value.recording)

        viewModel.stopRecording()

        assertNull(viewModel.uiState.value.recording)
        assertFalse(player.muted)
        assertFalse(player.state.value.isPlaying)
        val voiceOver = viewModel.soundItems().single()
        assertEquals(1_000_000L, voiceOver.startUs)
        assertEquals(2_000_000L, voiceOver.durationUs)
        assertEquals("Voice 1", voiceOver.asset!!.displayName)
        assertEquals(OwnedMedia.projectUri(file.name), voiceOver.asset!!.uri)
        assertEquals(MediaKind.AUDIO, voiceOver.asset!!.kind)
        assertTrue(file.isFile)
        assertFalse(voiceOver.offline)
        assertEquals(voiceOver.id, viewModel.uiState.value.selectedClipId)
        assertEquals(EditorTool.RECORD, viewModel.uiState.value.tool)

        // The next recording is named after the ones before it, and may run past the end.
        viewModel.seekTo(9_000_000)
        viewModel.startRecording(reduceNoise = false)
        assertFalse(voice.starts.last().second)
        voice.session!!.advance(3_000_000)
        viewModel.stopRecording()
        val second = viewModel.soundItems().single { it.startUs == 9_000_000L }
        assertEquals("Voice 2", second.asset!!.displayName)
        assertEquals(3_000_000L, second.durationUs, "kept whole past the project's end")
    }

    @Test
    fun recordTappedWhileTheLastTakeIsSavedStartsOnceThatOneIsPlaced() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000)))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RECORD)
        viewModel.startRecording(reduceNoise = true)
        val first = voice.session!!
        first.advance(2_000_000)
        val saving = CompletableDeferred<Unit>()
        first.finishing = saving

        viewModel.stopRecording()
        viewModel.startRecording(reduceNoise = false)

        assertEquals(1, voice.starts.size, "waits for the last take")
        assertNull(viewModel.uiState.value.recording)
        saving.complete(Unit)
        assertEquals(2, voice.starts.size)
        assertFalse(voice.starts.last().second)
        assertEquals(RecordingUi(elapsedUs = 0, level = 0f), viewModel.uiState.value.recording)
        assertEquals(listOf(1_000_000L), viewModel.soundItems().map { it.startUs }, "the first take is on its lane")
    }

    @Test
    fun cancelledRecordingLeavesNoFile() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.startRecording(reduceNoise = true)
        val file = voice.starts.single().first
        voice.session!!.advance(1_000_000)

        viewModel.cancelRecording()

        assertFalse(file.exists())
        assertNull(viewModel.uiState.value.recording)
        assertFalse(player.muted)
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun aBusyMicrophoneSaysSo() = runTest {
        repository.put(threeClips())
        voice.failToStart = true
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.startRecording(reduceNoise = true)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.MicrophoneUnavailable), awaitItem())
        }
        assertNull(viewModel.uiState.value.recording)
        assertFalse(player.muted)
        assertFalse(player.state.value.isPlaying)
        assertEquals(emptyList(), File(directories.projects, "p1/media").listFiles().orEmpty().toList())
    }

    @Test
    fun recordingThatFailsMidwayKeepsWhatWasRecorded() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 3_000_000)))
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.startRecording(reduceNoise = true)
            voice.session!!.advance(1_500_000)
            voice.session!!.end(RecordingEnd.FAILED)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.RecordingFailed), awaitItem())
        }

        assertNull(viewModel.uiState.value.recording)
        assertFalse(player.muted)
        val kept = viewModel.soundItems().single()
        assertEquals(3_000_000L, kept.startUs)
        assertEquals(1_500_000L, kept.durationUs)
    }

    @Test
    fun recordingThatFailsBeforeAnythingIsRecordedSaysTheMicrophoneCannotBeUsed() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 3_000_000)))
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.startRecording(reduceNoise = true)
            voice.session!!.end(RecordingEnd.FAILED)
            // Not "what was recorded is kept": nothing was.
            assertEquals(EditorEffect.ShowMessage(EditorMessage.MicrophoneUnavailable), awaitItem())
        }

        assertNull(viewModel.uiState.value.recording)
        assertTrue(viewModel.soundItems().isEmpty())
        assertFalse(voice.starts.single().first.exists())
    }

    @Test
    fun recordingStopsAtTheLimitAndIsKept() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.startRecording(reduceNoise = false)
            voice.session!!.advance(4_000_000)
            voice.session!!.end(RecordingEnd.LIMIT_REACHED)
            assertEquals(EditorEffect.ShowMessage(EditorMessage.RecordingLimitReached), awaitItem())
        }
        assertEquals(4_000_000L, viewModel.soundItems().single().durationUs)
    }

    @Test
    fun leavingTheAppStopsAndKeeps() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.startRecording(reduceNoise = true)
        voice.session!!.advance(2_000_000)

        viewModel.onStop()

        assertNull(viewModel.uiState.value.recording)
        assertEquals(2_000_000L, viewModel.soundItems().single().durationUs)
        val saved = repository.stored("p1")!!.timeline.tracks.single { it.kind == TrackKind.AUDIO }
        assertEquals(2_000_000L, saved.clips.single().durationUs, "saved before the app may be stopped")
    }

    @Test
    fun closingTheEditorKeepsTheRecordingBeforeTheProjectCloses() = runTest {
        repository.put(threeClips())
        val viewModel = viewModel()
        viewModel.startRecording(reduceNoise = true)
        voice.session!!.advance(1_000_000)

        viewModel.close()

        val saved = repository.stored("p1")!!.timeline.tracks.single { it.kind == TrackKind.AUDIO }
        assertEquals(1_000_000L, saved.clips.single().durationUs)
        assertNull(sessions().recordedProjectId())
    }

    @Test
    fun whileRecordingOnlyStopAndCancelWork() = runTest {
        repository.put(threeClips(EditorState(playheadUs = 1_000_000, selectedClipId = "c1")))
        val viewModel = viewModel()
        viewModel.openTool(EditorTool.RECORD)
        viewModel.startRecording(reduceNoise = true)

        viewModel.removeClip("c2")
        viewModel.selectClip("c3")
        viewModel.openTool(EditorTool.SPEED)
        viewModel.togglePlay()
        viewModel.seekTo(5_000_000)
        viewModel.addSound(Sound.POP)
        viewModel.previewSound(Sound.POP)
        viewModel.extractAudio("c1")
        viewModel.undo()

        val state = viewModel.uiState.value
        assertEquals(listOf("c1", "c2", "c3"), viewModel.clipIds())
        assertEquals("c1", state.selectedClipId)
        assertEquals(EditorTool.RECORD, state.tool)
        assertTrue(player.state.value.isPlaying)
        assertEquals(1_000_000L, state.playheadUs)
        assertEquals(emptyList(), audioPreviews)
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(state.canUndo)
        assertTrue(state.recording != null)
    }

    @Test
    fun aRecordingLongerThanTheRoomLeftIsShortenedNotLost() = runTest {
        // Six lanes: the first is free from 2 s to 5 s, the others are full.
        var document = threeClips(EditorState(playheadUs = 2_000_000))
            .addAudio(song(11, seconds = 2), atUs = 0, newId = "m1", newTrackId = { "s1" }, nowMillis = 2)
            .addAudio(song(12, seconds = 5), atUs = 5_000_000, newId = "m2", newTrackId = { "s1" }, nowMillis = 2)
        for (n in 2..6) {
            document = document.addAudio(song(10 + 10 * n, seconds = 10), atUs = 0, newId = "f$n", newTrackId = { "s$n" }, nowMillis = 2)
        }
        repository.put(document)
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.startRecording(reduceNoise = true)
            voice.session!!.advance(4_000_000)
            viewModel.stopRecording()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.RecordingShortened), awaitItem())
        }

        val voiceOver = viewModel.soundItems().single { it.startUs == 2_000_000L }
        assertEquals("s1", voiceOver.trackId)
        assertEquals(3_000_000L, voiceOver.durationUs)
        assertEquals(4_000_000L, voiceOver.asset!!.durationUs, "the rest is there to trim back")
    }

    @Test
    fun extractAudioIsOneUndoStep() = runTest {
        repository.put(threeClips(EditorState(selectedClipId = "c2")))
        val viewModel = viewModel()

        viewModel.extractAudio("c2")

        val sound = viewModel.soundItems().single()
        assertEquals(5_000_000L, sound.startUs)
        assertEquals(3_000_000L, sound.durationUs)
        assertEquals("a2", sound.asset!!.id)
        assertEquals(0f, viewModel.clip("c2").clip.volume)
        assertEquals(sound.id, viewModel.uiState.value.selectedClipId)

        viewModel.undo()

        assertEquals(1f, viewModel.clip("c2").clip.volume)
        assertEquals(emptyList(), viewModel.soundItems())
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun offlineRecordingCanBeRelinked() = runTest {
        // A project from another phone: the recording's file did not come with it.
        val recording = MediaAsset(
            id = "r1",
            uri = OwnedMedia.projectUri("rec-x.m4a"),
            kind = MediaKind.AUDIO,
            displayName = "Voice 1",
            mimeType = "audio/mp4",
            durationUs = 4_000_000,
            hasAudio = true,
        )
        repository.put(threeClips().addAudio(recording, atUs = 1_000_000, newId = "v1", newTrackId = { "s1" }, nowMillis = 2))
        access.unreadable += locator.uriOf(recording.uri, "p1")
        probe.assets[songUri(9)] = song(9, seconds = 3).copy(id = "probed")
        val viewModel = viewModel()
        assertTrue(viewModel.soundItems().single().offline)

        viewModel.onAudioPicked(songUri(9), relinkAssetId = "r1")

        val relinked = viewModel.soundItems().single()
        assertFalse(relinked.offline)
        assertEquals("r1", relinked.asset!!.id)
        assertEquals(songUri(9), relinked.asset!!.uri)
        assertEquals(3_000_000L, relinked.durationUs, "shortened to the new file")
        viewModel.undo()
        assertTrue(viewModel.soundItems().single().offline)
    }

    @Test
    fun fadesAreSetFromTheVolumePanel() = runTest {
        repository.put(
            threeClips()
                .addAudio(song(7, seconds = 8), atUs = 0, newId = "m1", newTrackId = { "s1" }, nowMillis = 2)
                .withEditorState(EditorState(selectedClipId = "m1")),
        )
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.VOLUME)
        assertEquals(EditorTool.VOLUME, viewModel.uiState.value.tool, "sound on a lane has a Volume panel")
        viewModel.setFades("m1", fadeInUs = 1_000_000, fadeOutUs = 2_000_000)

        val music = viewModel.soundItems().single().clip!!
        assertEquals(1_000_000L, music.fadeInUs)
        assertEquals(2_000_000L, music.fadeOutUs)

        // Together they fit the 8 s clip; a video's own sound fades too.
        viewModel.setFades("m1", fadeInUs = 9_000_000, fadeOutUs = 9_000_000)
        assertEquals(4_000_000L to 4_000_000L, viewModel.soundItems().single().clip!!.let { it.fadeInUs to it.fadeOutUs })
        viewModel.setFades("c1", fadeInUs = 500_000, fadeOutUs = 0)
        assertEquals(500_000L, viewModel.clip("c1").clip.fadeInUs)

        viewModel.undo()
        viewModel.undo()
        viewModel.undo()
        assertEquals(0L to 0L, viewModel.soundItems().single().clip!!.let { it.fadeInUs to it.fadeOutUs })
        assertFalse(viewModel.uiState.value.canUndo)
    }

    @Test
    fun soundOnALaneGetsSpeedAndVolumePanels() = runTest {
        repository.put(
            threeClips()
                .addAudio(song(7, seconds = 8), atUs = 0, newId = "m1", newTrackId = { "s1" }, nowMillis = 2)
                .withEditorState(EditorState(selectedClipId = "m1")),
        )
        val viewModel = viewModel()

        viewModel.openTool(EditorTool.SPEED)
        assertEquals(EditorTool.SPEED, viewModel.uiState.value.tool)
        viewModel.setSpeed("m1", 2f)
        assertEquals(4_000_000L, viewModel.soundItems().single().durationUs)
        viewModel.openTool(EditorTool.CROP)
        assertEquals(EditorTool.SPEED, viewModel.uiState.value.tool, "sound has no picture to crop")
    }

    private fun EditorViewModel.soundItems(): List<LaneItemUi> =
        uiState.value.lanes.filter { it.kind == TrackKind.AUDIO }.flatMap { it.items }
}
