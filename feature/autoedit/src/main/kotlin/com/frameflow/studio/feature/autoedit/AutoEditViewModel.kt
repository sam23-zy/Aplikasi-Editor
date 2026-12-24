package com.frameflow.studio.feature.autoedit

import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditOptions
import com.frameflow.studio.core.autoedit.plan.AutoEditPlan
import com.frameflow.studio.core.autoedit.plan.AutoEditPlanner
import com.frameflow.studio.core.autoedit.plan.AutoEditRequest
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.Intensity
import com.frameflow.studio.core.autoedit.plan.ItemOrder
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.TransitionSet
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.analysis.MediaAnalyzer
import com.frameflow.studio.core.media.audio.MusicBeats
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Auto Edit (design §7): looks through the picked media, plans an edit for the options, prepares
 * its music and plays it in place. Nothing is saved until [edit] or [export].
 *
 * Every change of option makes the plan again from the start: the job making the last one is
 * cancelled, so only the latest choice reaches the preview.
 */
@HiltViewModel(assistedFactory = AutoEditViewModel.Factory::class)
class AutoEditViewModel @AssistedInject constructor(
    @Assisted private val route: AutoEditRoute,
    private val savedState: SavedStateHandle,
    private val probe: MediaProbe,
    private val analyzer: MediaAnalyzer,
    private val music: MusicLibrary,
    private val beats: MusicBeats,
    private val compositions: CompositionFactory,
    playerFactory: PreviewPlayerFactory,
    private val importer: ImportMediaUseCase,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: AutoEditRoute): AutoEditViewModel
    }

    /** The picked media as looked through: what could be read, with what analysis measured. */
    private class Looked(val items: List<PlanItem>, val unreadable: Int, val settings: AppSettings)

    private val preview = playerFactory.create()

    /** The preview's player for a surface to show; a new one comes when the edit needs another video graph. */
    val player: StateFlow<Player?> = preview.player

    private var defaultAspect = AspectChoice.AUTO

    /** Music made ready, by choice, so going back to it is immediate. */
    private val madeMusic = HashMap<MusicChoice, PlanMusic>()

    /** Music that could not be made or read: not tried again, nor said again. */
    private val failedMusic = HashSet<MusicChoice>()

    private val _uiState = MutableStateFlow(
        stateFor(restoredOptions(), AutoEditUiState(AutoEditStage.Looking(0, route.uris.size), AutoEditOptions(), MusicChoice.None, null, AspectChoice.AUTO, false)),
    )
    val uiState: StateFlow<AutoEditUiState> = _uiState.asStateFlow()

    private val _effects = Channel<AutoEditEffect>(Channel.BUFFERED)
    val effects: Flow<AutoEditEffect> = _effects.receiveAsFlow()

    private var looked: Looked? = null
    private var planJob: Job? = null
    private var plan: AutoEditPlan? = null

    init {
        viewModelScope.launch {
            preview.state.collect { state -> _uiState.update { it.copy(isPlaying = state.isPlaying, positionUs = state.positionUs) } }
        }
        viewModelScope.launch { look() }
    }

    fun selectStyle(style: AutoEditStyle) = change { it.withStyle(style) }

    /** Null is Auto; otherwise one of [AutoEditOptions.DURATIONS]. */
    fun setDuration(seconds: Int?) {
        if (seconds != null && seconds !in AutoEditOptions.DURATIONS) return
        change { it.copy(durationS = seconds) }
    }

    fun setMusic(choice: MusicChoice) = change { it.copy(music = choice) }

    /** Opens the music picker; its song comes back through [onMusicPicked]. */
    fun pickFromPhone() {
        _effects.trySend(AutoEditEffect.PickMusic)
    }

    fun onMusicPicked(uri: String, name: String) = setMusic(MusicChoice.Phone(uri, name))

    fun setAspect(choice: AspectChoice) = change { it.copy(aspect = choice) }

    fun setTransitions(set: TransitionSet) = change { it.copy(transitions = set) }

    fun setIntensity(level: Intensity) = change { it.copy(intensity = level) }

    fun setOriginalSound(on: Boolean) = change { it.copy(originalSound = on) }

    fun setOrder(order: ItemOrder) = change { it.copy(order = order) }

    /**
     * The title, cut at [AutoEditOptions.MAX_TITLE] characters. The plan is made again once typing
     * pauses, so the preview does not start over at every letter.
     */
    fun setTitle(text: String) = change(settleMs = TITLE_PAUSE_MS) { it.copy(title = text.take(AutoEditOptions.MAX_TITLE)) }

    /** Another plan of the same media and options, from the next seed. */
    fun shuffle() = change { it.copy(seed = it.seed + 1) }

    fun togglePlay() {
        if (preview.state.value.isPlaying) preview.pause() else preview.play()
    }

    fun seekTo(positionUs: Long) {
        preview.seekTo(positionUs.coerceIn(0, _uiState.value.durationUs))
    }

    /** The screen went out of sight: the preview pauses. */
    fun onStop() {
        preview.pause()
    }

    /** Saves the plan as a new project, named [fallbackName] when it has no title, and opens it in the editor. */
    fun edit(fallbackName: String) = save(fallbackName) { AutoEditEffect.OpenEditor(it) }

    /** Saves the plan as [edit] does and opens its export screen. */
    fun export(fallbackName: String) = save(fallbackName) { AutoEditEffect.OpenExport(it) }

    override fun onCleared() {
        preview.release()
    }

    private fun restoredOptions(): AutoEditOptions = savedState.get<String>(OPTIONS_KEY)
        ?.let { saved -> runCatching { json.decodeFromString(AutoEditOptions.serializer(), saved) }.getOrNull() }
        ?: AutoEditOptions()

    /** [state] showing [options]: the music, aspect and sound they come to. */
    private fun stateFor(options: AutoEditOptions, state: AutoEditUiState): AutoEditUiState {
        val choice = options.effectiveMusic()
        return state.copy(
            options = options,
            music = choice,
            musicName = nameOf(choice),
            aspect = options.effectiveAspect(defaultAspect),
            originalSound = options.effectiveOriginalSound(hasMusic = choice != MusicChoice.None && choice !in failedMusic),
        )
    }

    private fun nameOf(choice: MusicChoice): String? = when (choice) {
        is MusicChoice.Library -> MusicTrack.byId(choice.trackId)?.title
        is MusicChoice.Phone -> choice.name
        MusicChoice.None -> null
    }

    private fun change(settleMs: Long = 0, edit: (AutoEditOptions) -> AutoEditOptions) {
        val options = edit(_uiState.value.options)
        if (options == _uiState.value.options) return
        savedState[OPTIONS_KEY] = json.encodeToString(AutoEditOptions.serializer(), options)
        _uiState.update { stateFor(options, it) }
        replan(settleMs)
    }

    private suspend fun look() {
        val appSettings = settings.settings.first()
        defaultAspect = appSettings.defaultAspect
        _uiState.update { stateFor(it.options, it) }
        val total = route.uris.size
        val readable = probeAll().filterNotNull()
        val unreadable = total - readable.size
        _uiState.update { it.copy(stage = AutoEditStage.Looking(unreadable, total)) }
        val analyses = if (readable.isEmpty()) {
            emptyMap()
        } else {
            analyzer.analyzeAll(readable) { done, _ -> _uiState.update { it.copy(stage = AutoEditStage.Looking(unreadable + done, total)) } }
        }
        val found = Looked(readable.map { PlanItem(it, analyses[it.id]) }, unreadable, appSettings)
        // Whether anything can be used does not hang on the options: a plan without music tells.
        val usable = withContext(compute) { AutoEditPlanner.plan(request(found, _uiState.value.options, music = null)).clipCount > 0 }
        if (!usable) {
            _uiState.update { it.copy(stage = AutoEditStage.NothingReadable) }
            return
        }
        looked = found
        _uiState.update { it.copy(stage = AutoEditStage.Ready) }
        replan()
    }

    /** The picked items, a few at a time, in their order: null for one that cannot be read. */
    private suspend fun probeAll(): List<MediaAsset?> = coroutineScope {
        val lanes = Semaphore(PROBES_AT_A_TIME)
        val now = clock.nowMillis()
        route.uris.mapIndexed { index, uri ->
            async {
                val asset = lanes.withPermit { probe.probe(uri, hint = null) }.getOrNull()?.takeIf { it.isVisual }
                asset?.copy(
                    id = ids.newId(),
                    dateTakenMillis = route.dates.getOrNull(index)?.takeIf { it > 0 } ?: asset.dateTakenMillis,
                    importedAtMillis = now,
                )
            }
        }.awaitAll()
    }

    private fun request(looked: Looked, options: AutoEditOptions, music: PlanMusic?) = AutoEditRequest(
        items = looked.items,
        options = options,
        music = music,
        resolution = looked.settings.defaultResolution,
        frameRate = looked.settings.defaultFrameRate,
        defaultAspect = looked.settings.defaultAspect,
        fallbackName = PLAN_NAME,
        nowMillis = clock.nowMillis(),
        newId = ids::newId,
    )

    /** Makes the plan of the options as they are, after [settleMs], and plays it from the start. */
    @OptIn(UnstableApi::class)
    private fun replan(settleMs: Long = 0) {
        val found = looked ?: return
        planJob?.cancel()
        planJob = viewModelScope.launch {
            if (settleMs > 0) delay(settleMs)
            val options = _uiState.value.options
            val music = musicFor(options.effectiveMusic())
            val made = withContext(compute) { AutoEditPlanner.plan(request(found, options, music)) }
            plan = made
            val mainTrack = made.document.timeline.mainTrack
            _uiState.update {
                it.copy(
                    summary = PlanSummary(made.durationUs, made.clipCount, made.leftOut.size + found.unreadable, made.document.canvas.aspectRatio),
                    weakBeat = made.weakBeat,
                    originalSound = mainTrack?.muted?.not() ?: it.originalSound,
                    durationUs = made.durationUs,
                )
            }
            val document = made.document
            val composition = withContext(compute) {
                val render = RenderPlanner.plan(document, offlineAssetIds = emptySet())
                compositions.warm(render)
                compositions.build(render, document.canvas, document.id)
            }
            preview.setComposition(composition, 0)
            preview.play()
        }
    }

    /** [choice] made ready for the plan, or null for none, or when it cannot be made or read. */
    private suspend fun musicFor(choice: MusicChoice): PlanMusic? {
        if (choice == MusicChoice.None) return null.also { setMusicStatus(MusicStatus.NONE) }
        madeMusic[choice]?.let { return it.also { setMusicStatus(MusicStatus.READY) } }
        if (choice in failedMusic) return null.also { setMusicStatus(MusicStatus.FAILED) }
        val made = try {
            when (choice) {
                is MusicChoice.Library -> libraryMusic(choice)
                is MusicChoice.Phone -> phoneMusic(choice)
                MusicChoice.None -> null
            }
        } catch (_: IOException) {
            null
        }
        if (made == null) {
            failedMusic += choice
            _uiState.update { stateFor(it.options, it).copy(musicStatus = MusicStatus.FAILED) }
            _effects.trySend(AutoEditEffect.ShowMessage(AutoEditMessage.MUSIC_FAILED))
            return null
        }
        madeMusic[choice] = made
        setMusicStatus(MusicStatus.READY)
        return made
    }

    /** A library track, rendered on the phone first when it is not yet: its beats are known exactly. */
    private suspend fun libraryMusic(choice: MusicChoice.Library): PlanMusic? {
        val track = MusicTrack.byId(choice.trackId) ?: return null
        if (!music.isReady(track)) setMusicStatus(MusicStatus.PREPARING)
        music.ensure(track)
        return PlanMusic(music.asset(track, ids.newId(), clock.nowMillis()), track.beatGrid(), startUs = 0)
    }

    /** A song from the phone, starting on its first beat once its beats are found. */
    private suspend fun phoneMusic(choice: MusicChoice.Phone): PlanMusic? {
        setMusicStatus(MusicStatus.FINDING_BEAT)
        val probed = probe.probe(choice.uri, hint = null).getOrNull()?.takeIf { it.kind == MediaKind.AUDIO } ?: return null
        val asset = probed.copy(id = ids.newId(), displayName = choice.name.ifBlank { probed.displayName }, importedAtMillis = clock.nowMillis())
        val grid = beats.grid(asset) ?: return null
        return PlanMusic(asset, grid, startUs = grid.beatsUs.firstOrNull() ?: 0)
    }

    private fun setMusicStatus(status: MusicStatus) {
        _uiState.update { it.copy(musicStatus = status) }
    }

    private fun save(fallbackName: String, opened: (projectId: String) -> AutoEditEffect) {
        val state = _uiState.value
        if (state.saving || state.stage != AutoEditStage.Ready) return
        _uiState.update { it.copy(saving = true) }
        preview.pause()
        viewModelScope.launch {
            try {
                val latest = latestPlan()
                val name = _uiState.value.options.title.trim().ifBlank { fallbackName }
                _effects.send(opened(importer.saveGenerated(latest.document.copy(name = name))))
            } catch (_: IOException) {
                _effects.send(AutoEditEffect.ShowMessage(AutoEditMessage.SAVE_FAILED))
            } finally {
                _uiState.update { it.copy(saving = false) }
            }
        }
    }

    /** The plan of the options as they are now, waiting while it is still being made. */
    private suspend fun latestPlan(): AutoEditPlan {
        while (true) {
            val job = planJob
            job?.join()
            if (job === planJob) return checkNotNull(plan) { "Auto Edit saved before it had a plan" }
        }
    }

    private companion object {
        const val OPTIONS_KEY = "options"
        const val PROBES_AT_A_TIME = 4
        const val TITLE_PAUSE_MS = 600L

        /** The plan's own name; saving gives the project the title, or the screen's fallback name. */
        const val PLAN_NAME = "Auto edit"

        val json = Json { ignoreUnknownKeys = true }
    }
}
