package com.frameflow.studio.feature.editor

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.media3.transformer.Composition
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.photo.ResultPictures
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.appendAssets
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.core.testing.FakeAudioPreview
import com.frameflow.studio.core.testing.FakeClipStillSource
import com.frameflow.studio.core.testing.FakeCloudListener
import com.frameflow.studio.core.testing.FakeDocumentStreams
import com.frameflow.studio.core.testing.FakeAppLocales
import com.frameflow.studio.core.testing.FakeFaceFinder
import com.frameflow.studio.core.testing.FakeSpeechListener
import com.frameflow.studio.core.testing.FakeFontLibrary
import com.frameflow.studio.core.testing.FakeFrameStills
import com.frameflow.studio.core.testing.FakeLookLibrary
import com.frameflow.studio.core.testing.FakeLookPictures
import com.frameflow.studio.core.testing.FakeMediaAccess
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.FakePhotoCloud
import com.frameflow.studio.core.testing.FakePhotoPreview
import com.frameflow.studio.core.testing.FakePreviewPlayer
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSceneFinder
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeSubjectCutter
import com.frameflow.studio.core.testing.FakeTemplateStore
import com.frameflow.studio.core.testing.FakeVideoReverser
import com.frameflow.studio.core.testing.FakeVoiceMaker
import com.frameflow.studio.core.testing.FakeVoiceRecorder
import com.frameflow.studio.core.testing.FakeWaveformSource
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.TestSessionTracker
import com.frameflow.studio.core.testing.testCloudJobs
import com.frameflow.studio.feature.editor.captions.CaptionFiles
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.photo.UprightPhotoSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * The editor's view model on fakes, and the projects its tests open. Files the app makes live under
 * [tmp]; coroutines run eagerly on the test's scheduler.
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class EditorTestRig {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    protected val repository = FakeProjectRepository()
    protected val access = FakeMediaAccess()
    protected val settings = FakeSettingsRepository()
    protected val looks = FakeLookLibrary()
    protected val pictures = FakeLookPictures()
    protected val stills = FakeClipStillSource()
    protected val waveforms = FakeWaveformSource()
    protected val probe = FakeMediaProbe()
    protected val voice = FakeVoiceRecorder()
    protected val fonts = FakeFontLibrary()
    protected val frameStills = FakeFrameStills()
    protected val reverser = FakeVideoReverser()
    protected val scenes = FakeSceneFinder()
    protected val documents = FakeDocumentStreams()
    protected val templates = FakeTemplateStore()
    protected val cutter = FakeSubjectCutter()
    protected val faces = FakeFaceFinder()
    protected val speech = FakeSpeechListener()
    protected val cloudListener = FakeCloudListener()
    protected val voiceMaker = FakeVoiceMaker()
    protected val photoCloud = FakePhotoCloud()

    /** The photos the Erase stage read upright, as "project/asset/long side". */
    protected val uprightRequests = mutableListOf<String>()

    /** What reading a photo upright for the Erase stage gives; null, as for a photo that cannot be read, to start. */
    protected var uprightPicture: Bitmap? = null
    protected val locales = FakeAppLocales()
    protected val audioPreviews = mutableListOf<FakeAudioPreview>()
    protected var nextId = 0
    protected val players = mutableListOf<FakePreviewPlayer>()
    protected val player: FakePreviewPlayer get() = players.single()
    protected val photoPreviews = mutableListOf<FakePhotoPreview>()
    protected val covers = mutableListOf<PhotoSpec>()
    protected var coverJpeg: ByteArray? = byteArrayOf(1, 2, 3)
    private var sessionTracker: TestSessionTracker? = null
    private var cloudAccounts: TestCloudAccounts? = null
    private var jobs: CloudJobs? = null

    /** Where the app keeps its own media in these tests. */
    protected val directories: MediaDirectories by lazy {
        MediaDirectories(
            projects = File(tmp.root, "projects"),
            sounds = File(tmp.root, "sounds"),
            fonts = File(tmp.root, "fonts"),
            waveforms = File(tmp.root, "waveforms"),
            analysis = File(tmp.root, "analysis"),
            music = File(tmp.root, "music"),
            art = File(tmp.root, "assets"),
            templates = File(tmp.root, "templates"),
            placeholders = File(tmp.root, "placeholders"),
        )
    }
    protected val locator: MediaLocator by lazy { MediaLocator(directories) }
    protected val sounds: SoundLibrary by lazy { SoundLibrary(directories, main.dispatcher) }
    protected val art: ArtLibrary by lazy { ArtLibrary(directories, main.dispatcher) }
    protected val music = FakeMusicLibrary()

    /** Draws texts in the fonts of [fonts]; one for the preview and the stage, as in the app. */
    protected val texts: TextRenderer by lazy { TextRenderer(fonts) }

    /** Names as the English strings give them. */
    protected val names = object : ItemNames {
        override fun sound(sound: Sound): String = sound.id.replaceFirstChar { it.uppercase() }

        override fun recording(number: Int): String = "Voice $number"

        override fun newText(): String = "Text"

        override fun newCaption(): String = "Caption"

        override fun sticker(sticker: StickerArt): String = sticker.id.replace('-', ' ').replaceFirstChar { it.uppercase() }

        override fun shape(kind: ShapeKind): String = kind.name.lowercase().replaceFirstChar { it.uppercase() }

        override fun frame(frame: FrameArt): String = frame.id.replaceFirstChar { it.uppercase() }

        override fun backdrop(backdrop: Backdrop): String = backdrop.id.replaceFirstChar { it.uppercase() }
    }

    protected fun TestScope.eagerScope() =
        CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job(backgroundScope.coroutineContext.job))

    /** What the app records as open, as the next launch would read it. */
    protected fun TestScope.sessions(): TestSessionTracker =
        sessionTracker ?: TestSessionTracker(tmp.root, eagerScope()).also { sessionTracker = it }

    /** The person's keys and consent, real over files under [tmp]; no key is saved to start. */
    protected fun TestScope.cloud(): TestCloudAccounts =
        cloudAccounts ?: TestCloudAccounts(eagerScope(), File(tmp.root, "cloud").apply { mkdirs() }).also { cloudAccounts = it }

    /** The app-wide cloud jobs, real, running eagerly; they outlive any one editor. */
    protected fun TestScope.cloudJobs(): CloudJobs =
        jobs ?: testCloudJobs(eagerScope(), File(tmp.root, "ai-results"), gate = cloud().accounts).also { jobs = it }

    protected fun TestScope.viewModel(
        route: EditorRoute = EditorRoute("p1"),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = EditorViewModel(
        route = route,
        savedState = savedState,
        repository = repository,
        tracker = sessions().tracker,
        access = access,
        locator = locator,
        compositions = CompositionFactory(BuiltInLutSource(), locator, texts, Dispatchers.Unconfined),
        playerFactory = { FakePreviewPlayer().also(players::add) },
        compute = main.dispatcher,
        photoPreviews = { FakePhotoPreview().also(photoPreviews::add) },
        covers = { spec ->
            covers += spec
            coverJpeg
        },
        looks = looks,
        pictures = pictures,
        stills = stills,
        frameStills = frameStills,
        reverser = reverser,
        scenes = scenes,
        waveforms = waveforms,
        settings = settings,
        probe = probe,
        recorder = voice,
        sounds = sounds,
        music = music,
        art = art,
        audioPreviews = { FakeAudioPreview().also(audioPreviews::add) },
        names = names,
        fonts = fonts,
        texts = texts,
        captionFiles = CaptionFiles(documents, main.dispatcher),
        templates = templates,
        cutter = cutter,
        faceFinder = faces,
        speech = speech,
        cloudListener = cloudListener,
        cloudJobs = cloudJobs(),
        keys = cloud().vault,
        cloudGate = cloud().accounts,
        voices = voiceMaker,
        photoCloud = photoCloud,
        resultPictures = ResultPictures(locator, { repository.now }, IdGenerator { "n${++nextId}" }, main.dispatcher),
        uprightPhotos = UprightPhotoSource { projectId, photo, maxLongSide ->
            uprightRequests += "$projectId/${photo.id}/$maxLongSide"
            uprightPicture
        },
        locales = locales,
        ids = IdGenerator { "n${++nextId}" },
        clock = { repository.now },
        appScope = eagerScope(),
    )

    protected fun videoUri(n: Int) = "content://media/external/video/media/$n"

    protected fun songUri(n: Int) = "content://media/external/audio/media/$n"

    protected fun song(n: Int, seconds: Int) = MediaAsset(
        id = "s$n",
        uri = songUri(n),
        kind = MediaKind.AUDIO,
        displayName = "Song.mp3",
        mimeType = "audio/mpeg",
        durationUs = seconds * 1_000_000L,
        hasAudio = true,
    )

    protected fun video(n: Int, seconds: Int, sound: Boolean = true) = MediaAsset(
        id = "a$n",
        uri = videoUri(n),
        kind = MediaKind.VIDEO,
        displayName = "VID_$n.mp4",
        mimeType = "video/mp4",
        durationUs = seconds * 1_000_000L,
        width = 1920,
        height = 1080,
        hasAudio = sound,
    )

    protected fun document(type: ProjectType = ProjectType.VIDEO, name: String = "Trip") = ProjectDocument(
        id = "p1",
        name = name,
        type = type,
        canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )

    protected fun project(vararg assets: MediaAsset, name: String = "Trip", editorState: EditorState = EditorState()): ProjectDocument {
        var clip = 0
        return document(name = name)
            .appendAssets(assets.toList(), photoDurationUs = 3_000_000, newId = { "c${++clip}" }, nowMillis = 1)
            .withEditorState(editorState)
    }

    /** Clips c1, c2 and c3 of 5 s, 3 s and 2 s: 10 s. */
    protected fun threeClips(editorState: EditorState = EditorState()) =
        project(video(1, seconds = 5), video(2, seconds = 3), video(3, seconds = 2), editorState = editorState)

    protected fun EditorViewModel.clip(id: String): ClipUi = uiState.value.clips.single { it.id == id }

    protected fun EditorViewModel.clipIds(): List<String> = uiState.value.clips.map { it.id }

    /** The main track's clips the preview plays; gaps have no media. */
    protected fun Composition.clipIds(): List<String> =
        sequences.first().editedMediaItems.filter { it.mediaItem.localConfiguration != null }.map { it.mediaItem.mediaId }
}
