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
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
internal class AutoEditViewModel @AssistedInject constructor(
    @Assisted private val route: AutoEditRoute,
    private val savedState: SavedStateHandle,
    private val materials: EditMaterials,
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
    private val sight = PreviewInSight(preview)

    /** The preview's player for a surface to show; a new one comes when the edit needs another video graph. */
    val player: StateFlow<Player?> = preview.player

    private var defaultAspect = AspectChoice.AUTO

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

    /** The screen is in sight again: a preview made meanwhile starts now. */
    fun onStart() = sight.onStart()

    /** The screen went out of sight: the preview pauses. */
    fun onStop() = sight.onStop()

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
            originalSound = options.effectiveOriginalSound(hasMusic = choice != MusicChoice.None && !materials.hasFailed(choice)),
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
        val media = materials.look(route.uris, route.dates) { done, total -> _uiState.update { it.copy(stage = AutoEditStage.Looking(done, total)) } }
        val found = Looked(media.items, media.unreadable, appSettings)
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

    /** Makes the plan of the options as they are, after [settleMs], and plays it from the start once the screen is in sight. */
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
            sight.start()
        }
    }

    /** [choice] made ready for the plan, or null for none, or when it cannot be made or read (said the first time). */
    private suspend fun musicFor(choice: MusicChoice): PlanMusic? = when (val made = materials.music(choice, onStatus = ::setMusicStatus)) {
        MadeMusic.None -> null
        is MadeMusic.Ready -> made.music
        is MadeMusic.Failed -> {
            if (made.firstTime) {
                _uiState.update { stateFor(it.options, it).copy(musicStatus = MusicStatus.FAILED) }
                _effects.trySend(AutoEditEffect.ShowMessage(AutoEditMessage.MUSIC_FAILED))
            }
            null
        }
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
        const val TITLE_PAUSE_MS = 600L

        /** The plan's own name; saving gives the project the title, or the screen's fallback name. */
        const val PLAN_NAME = "Auto edit"

        val json = Json { ignoreUnknownKeys = true }
    }
}
