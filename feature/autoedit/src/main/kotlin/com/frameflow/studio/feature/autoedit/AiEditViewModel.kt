package com.frameflow.studio.feature.autoedit

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.AutoEditCache
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.EditRunner
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.RunRequest
import com.frameflow.studio.core.ai.autoedit.RunResult
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.ai.autoedit.UsedEngine
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.autoedit.ai.AnswerChecker
import com.frameflow.studio.core.autoedit.ai.AnswerReader
import com.frameflow.studio.core.autoedit.ai.BuildRequest
import com.frameflow.studio.core.autoedit.ai.BuiltEdit
import com.frameflow.studio.core.autoedit.ai.CheckedEdit
import com.frameflow.studio.core.autoedit.ai.EditBuilder
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClip
import com.frameflow.studio.core.autoedit.ai.EditClips
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.NanoLines
import com.frameflow.studio.core.autoedit.ai.PersonMusic
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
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
 * AI Auto Edit (design §4 and §11): reads the picked clips, lets the person choose, asks the AI once
 * for each Make or Try again, and builds its answer into a preview. No edit is ever made without
 * the AI's answer, and nothing is saved as a project until [edit] or [export].
 *
 * The choices, the answer's name in the cache and whether a request is on its way are kept in saved
 * state: a restart after the answer arrived rebuilds the result without asking again, and one
 * before it shows Interrupted. Nothing is ever sent again on its own.
 *
 * Try again sets the result shown aside until the new edit is built: a Try again that is stopped,
 * fails or gives nothing usable leaves the way back to it, after a restart too.
 */
@HiltViewModel(assistedFactory = AiEditViewModel.Factory::class)
internal class AiEditViewModel @AssistedInject constructor(
    @Assisted private val route: AutoEditRoute,
    private val savedState: SavedStateHandle,
    private val materials: EditMaterials,
    private val runner: EditRunner,
    availability: AutoEditAvailability,
    private val gate: CloudGate,
    private val cache: AutoEditCache,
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
        fun create(route: AutoEditRoute): AiEditViewModel
    }

    /** A checked answer, who made it and the choices it was asked with: Aspect and Music rebuild from it. */
    private class Answered(val used: UsedEngine, val edit: CheckedEdit, val choices: EditChoices)

    /** The result Try again set aside, and what its screen showed, so it can show again at once. */
    private class Kept(
        val answered: Answered,
        val result: ResultSummary?,
        val resultAspect: AspectChoice?,
        val resultMusic: MusicChoice?,
        val durationUs: Long,
    )

    private val preview = playerFactory.create()
    private val sight = PreviewInSight(preview)

    /** The preview's player for a surface to show; a new one comes when the edit needs another video graph. */
    val player: StateFlow<Player?> = preview.player

    private val _uiState = MutableStateFlow(AiEditUiState(AiEditStage.Looking(0, route.uris.size), choices = restoredChoices()))
    val uiState: StateFlow<AiEditUiState> = _uiState.asStateFlow()

    private val _effects = Channel<AiEditEffect>(Channel.BUFFERED)
    val effects: Flow<AiEditEffect> = _effects.receiveAsFlow()

    /** The readable picks, numbered as the AI knows them. */
    private var clips: List<EditClip> = emptyList()

    /** Looking, or the run and the checking of its answer. */
    private var work: Job? = null

    /**
     * The result being made from a checked answer, with its preview: the first time, or again for a
     * new aspect or music. The latest wins, and dropping the result stops it.
     */
    private var rebuild: Job? = null

    /** The run whose stages are shown; a stopped run's late stages (from OkHttp's thread) are not. */
    @Volatile
    private var runToken: Any? = null

    private var answered: Answered? = null
    private var built: BuiltEdit? = null

    /** The result set aside while Try again asks for another; after a restart only saved state has it. */
    private var kept: Kept? = null

    /** The aspect the result shown was built with (null: the edit's own), and what its music status was. */
    private var shownAspect: AspectChoice? = null
    private var shownMusicStatus = MusicStatus.NONE

    /** Music chosen on the result and not yet made ready: kept until it is, so an aspect chosen meanwhile adds to it. */
    private var pendingMusic: MusicChoice? = null

    /** What the request waiting for consent asks for: the summary to differ from, or null. */
    private var askedPrevious: String? = null

    init {
        viewModelScope.launch {
            preview.state.collect { state -> _uiState.update { it.copy(playing = state.isPlaying, positionUs = state.positionUs) } }
        }
        viewModelScope.launch {
            availability.engines.collect { engines -> _uiState.update { it.copy(engines = engines, engine = engineFor(it.choices.engine, engines)) } }
        }
        work = viewModelScope.launch { look() }
    }

    /** What the person wants, cut at [EditChoices.DESCRIPTION_MAX] characters. */
    fun setDescription(text: String) = change { it.copy(description = cut(text)) }

    /** [engine], when it can make the edit now; one that cannot is not chosen. */
    fun setEngine(engine: EditEngine) {
        val engines = _uiState.value.engines ?: return
        if (usable(engine, engines)) change { it.copy(engine = engine) }
    }

    /** Null is AI chooses. */
    fun setStyle(style: AutoEditStyle?) = change { it.copy(style = style) }

    /** Null is AI chooses; otherwise one of [EditChoices.ASPECTS]. */
    fun setAspect(aspect: AspectChoice?) {
        if (aspect == null || aspect in EditChoices.ASPECTS) change { it.copy(aspect = aspect) }
    }

    /** Null is AI chooses; otherwise one of [EditChoices.LENGTHS]. */
    fun setLength(seconds: Int?) {
        if (seconds == null || seconds in EditChoices.LENGTHS) change { it.copy(lengthS = seconds) }
    }

    /** Null is AI chooses. A track or a song is made ready when Make is tapped. */
    fun setMusic(music: MusicChoice?) {
        if (change { it.copy(music = music) }) setMusicStatus(MusicStatus.NONE)
    }

    /** Opens the music picker; its song comes back through [onMusicPicked]. */
    fun pickFromPhone() {
        _effects.trySend(AiEditEffect.PickMusic)
    }

    /** A song from the phone: the result's music while a result shows, otherwise Setup's. */
    fun onMusicPicked(uri: String, name: String) {
        val song = MusicChoice.Phone(uri, name)
        if (_uiState.value.stage == AiEditStage.Result) setResultMusic(song) else setMusic(song)
    }

    /** Asks the AI for an edit of the clips with Setup's choices. */
    fun make() {
        if (_uiState.value.stage == AiEditStage.Setup) start(previous = null)
    }

    /**
     * Asks again, which counts as a new request: for a clearly different version of the result
     * shown, or for what the failed or interrupted request was asking for.
     */
    fun tryAgain() {
        val previous = when (_uiState.value.stage) {
            AiEditStage.Result -> answered?.edit?.summary
            is AiEditStage.Failed, AiEditStage.Interrupted -> savedState.get<String>(PREVIOUS)
            else -> return
        }
        start(previous)
    }

    /** Back to the result Try again set aside, as it was: nothing is asked again. */
    fun backToEdit() {
        when (_uiState.value.stage) {
            is AiEditStage.Failed, AiEditStage.Interrupted -> showKept()
            else -> Unit
        }
    }

    /** The person allowed Auto Edit to send to Gemini in the consent dialog: the request goes now. */
    fun allow() {
        if (!_uiState.value.asking) return
        val previous = askedPrevious
        _uiState.update { it.copy(asking = false) }
        work = viewModelScope.launch {
            gate.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
            _uiState.value.engine?.let { run(it, previous) }
        }
    }

    /** The person did not allow it: nothing is sent. */
    fun refuse() {
        askedPrevious = null
        _uiState.update { it.copy(asking = false) }
    }

    /**
     * Stops the AI at once and goes back to Setup, or to the result a Try again would have replaced;
     * a request that has all gone is still counted by Google.
     */
    fun cancel() {
        val working = _uiState.value.stage as? AiEditStage.Working ?: return
        stop()
        if (working.sent) _effects.trySend(AiEditEffect.ShowMessage(AiEditMessage.STOPPED_AFTER_SENDING))
    }

    /** Back to Setup with every choice kept; the result and its answer are dropped, and any set aside. */
    fun changeSettings() {
        when (_uiState.value.stage) {
            AiEditStage.Result, is AiEditStage.Failed, AiEditStage.Interrupted -> Unit
            else -> return
        }
        forgetResult()
        dropKept()
        savedState[WORKING] = false
        savedState.remove<String>(PREVIOUS)
        _uiState.update { it.copy(stage = AiEditStage.Setup) }
    }

    /** The result framed for [aspect], from the same answer: nothing is asked again. */
    fun setResultAspect(aspect: AspectChoice) {
        if (_uiState.value.stage != AiEditStage.Result || answered == null || aspect !in EditChoices.ASPECTS) return
        savedState[RESULT_ASPECT] = aspect.name
        rebuildResult()
    }

    /**
     * The result with [music], from the same answer: nothing is asked again. Music that cannot be
     * made leaves the result with the music it had.
     */
    fun setResultMusic(music: MusicChoice) {
        if (_uiState.value.stage != AiEditStage.Result || answered == null) return
        pendingMusic = music
        rebuildResult()
    }

    /**
     * Back: while the AI works it asks first ("Stop the AI edit?"), and with an edit not yet saved,
     * shown or set aside by Try again, it asks "Discard this edit?"; otherwise the screen is left.
     * The screen leaves once an edit is saved, so a result still shown is never saved.
     */
    fun back() {
        val state = _uiState.value
        when {
            state.stage is AiEditStage.Working -> _uiState.update { it.copy(confirmingLeave = true) }
            state.stage == AiEditStage.Result || state.keptEdit -> _uiState.update { it.copy(confirmingDiscard = true) }
            else -> _effects.trySend(AiEditEffect.Leave)
        }
    }

    /**
     * "Stop the AI edit?" answered Stop: the run stops and the screen is left, unless it was a Try
     * again, which goes back to the result it would have replaced.
     */
    fun confirmLeave() {
        val backToEdit = _uiState.value.stage is AiEditStage.Working && stop()
        _uiState.update { it.copy(confirmingLeave = false) }
        if (!backToEdit) _effects.trySend(AiEditEffect.Leave)
    }

    /** "Discard this edit?" answered Discard: the screen is left, and the edit with it. */
    fun confirmDiscard() {
        if (!_uiState.value.confirmingDiscard) return
        _uiState.update { it.copy(confirmingDiscard = false) }
        _effects.trySend(AiEditEffect.Leave)
    }

    /** "Discard this edit?" answered Cancel: the edit stays. */
    fun keepEdit() {
        _uiState.update { it.copy(confirmingDiscard = false) }
    }

    /** "Stop the AI edit?" answered Keep going. */
    fun stay() {
        _uiState.update { it.copy(confirmingLeave = false) }
    }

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

    /** Saves the edit as a new project, named [fallbackName] when the AI gave no title, and opens it. */
    fun edit(fallbackName: String) = save(fallbackName) { AiEditEffect.OpenEditor(it) }

    /** Saves the edit as [edit] does and opens its export screen. */
    fun export(fallbackName: String) = save(fallbackName) { AiEditEffect.OpenExport(it) }

    override fun onCleared() {
        savedState.get<String>(ANSWER)?.let(cache::deleteAnswer)
        savedState.get<String>(KEPT_ANSWER)?.let(cache::deleteAnswer)
        preview.release()
    }

    private fun restoredChoices(): EditChoices = savedState.get<String>(CHOICES)
        ?.let { saved -> runCatching { json.decodeFromString(EditChoices.serializer(), saved) }.getOrNull() }
        ?: EditChoices()

    /** Applies [edit] to the choices in Setup and keeps them; true when they changed. */
    private fun change(edit: (EditChoices) -> EditChoices): Boolean {
        val state = _uiState.value
        if (state.stage != AiEditStage.Setup) return false
        val choices = edit(state.choices)
        if (choices == state.choices) return false
        savedState[CHOICES] = json.encodeToString(EditChoices.serializer(), choices)
        _uiState.update { it.copy(choices = choices, engine = engineFor(choices.engine, it.engines)) }
        return true
    }

    private suspend fun look() {
        val media = materials.look(route.uris, route.dates) { done, total -> _uiState.update { it.copy(stage = AiEditStage.Looking(done, total)) } }
        clips = EditClips.of(media.items)
        if (clips.isEmpty()) {
            _uiState.update { it.copy(stage = AiEditStage.NothingReadable, unreadable = media.unreadable) }
            return
        }
        val thumbnails = clips.take(AiEditUiState.THUMBNAILS).map { clip -> clip.item.asset.let { ClipThumbnail(it.uri, it.kind, it.rotationDegrees) } }
        _uiState.update {
            it.copy(itemCount = clips.size, totalUs = clips.sumOf { clip -> clip.lengthUs }, unreadable = media.unreadable, thumbnails = thumbnails)
        }
        when {
            // The answer arrived before the app closed: it is built again, and nothing is asked.
            savedAnswer() != null -> rebuildSaved()
            savedState.get<Boolean>(WORKING) == true ->
                _uiState.update { it.copy(stage = AiEditStage.Interrupted, keptEdit = savedState.contains(KEPT_ANSWER)) }
            // A Try again that failed before the app closed: the result it would have replaced shows.
            putBackKept() -> rebuildSaved()
            else -> {
                forgetResult()
                _uiState.update { it.copy(stage = AiEditStage.Setup) }
            }
        }
    }

    /** The saved answer and who made it, when both can be read. */
    private fun savedAnswer(): Pair<String, UsedEngine>? {
        val text = savedState.get<String>(ANSWER)?.let(cache::readAnswer) ?: return null
        val used = savedState.get<String>(ENGINE_USED)
            ?.let { saved -> runCatching { json.decodeFromString(UsedEngine.serializer(), saved) }.getOrNull() } ?: return null
        return text to used
    }

    /** Builds the saved answer again without asking; Setup when it can no longer be read. */
    private suspend fun rebuildSaved() {
        val (text, used) = savedAnswer() ?: run {
            forgetResult()
            _uiState.update { it.copy(stage = AiEditStage.Setup) }
            return
        }
        build(text, used, _uiState.value.choices)
    }

    /** Asks for consent first when Gemini needs it, then runs [previous]'s request. */
    private fun start(previous: String?) {
        val engine = _uiState.value.engine ?: return
        if (work?.isActive == true || _uiState.value.asking) return
        work = viewModelScope.launch {
            // Auto Edit's own consent comes before anything is prepared (§10); Gemini Nano sends nothing.
            if (engine == EditEngine.GEMINI && gate.refusal(AiProviderId.GEMINI, counts = false, use = CloudUse.AUTO_EDIT) == CloudError.NeedsConsent) {
                askedPrevious = previous
                _uiState.update { it.copy(asking = true) }
                return@launch
            }
            run(engine, previous)
        }
    }

    private suspend fun run(engine: EditEngine, previous: String?) {
        val choices = _uiState.value.choices
        // The person's own music is made ready first: music that cannot be made sends nothing.
        val personMusic = when (val wanted = choices.music) {
            is MusicChoice.Library, is MusicChoice.Phone -> when (val made = materials.music(wanted, onStatus = ::setMusicStatus)) {
                is MadeMusic.Ready -> made.music
                MadeMusic.None, is MadeMusic.Failed -> {
                    _effects.send(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED))
                    return
                }
            }
            MusicChoice.None, null -> null
        }
        // A new request sets the result shown aside until its own edit is built (a Try again from
        // the result); a restart from here on is an interruption.
        if (answered != null) setAside() else forgetResult()
        if (previous == null) savedState.remove<String>(PREVIOUS) else savedState[PREVIOUS] = previous
        savedState[WORKING] = true
        val token = Any().also { runToken = it }
        _uiState.update { it.copy(stage = AiEditStage.Working(WorkStep.Run(RunStage.Preparing(0, 0)), sent = false)) }
        val started = SystemClock.elapsedRealtime()
        val result = runner.run(RunRequest(clips, choices, engine, personMusic?.let(::forPrompt), previous)) { stage -> showStage(token, stage) }
        runToken = null
        val tookMs = SystemClock.elapsedRealtime() - started
        when (result) {
            is RunResult.Answer -> {
                // Kept before the request is marked done, so a restart in between rebuilds it.
                savedState[ANSWER] = result.answerFile
                savedState[ENGINE_USED] = json.encodeToString(UsedEngine.serializer(), result.engine)
                savedState[WORKING] = false
                Log.i(TAG, "answer after $tookMs ms")
                build(result.text, result.engine, choices)
            }
            is RunResult.Failed -> {
                savedState[WORKING] = false
                Log.i(TAG, "no answer after $tookMs ms")
                _uiState.update { it.copy(stage = AiEditStage.Failed(result.failure), confirmingLeave = false) }
            }
        }
    }

    /** Shows [stage] while [token]'s run is the one under way; it may come from another thread. */
    private fun showStage(token: Any, stage: RunStage) {
        _uiState.update { state ->
            val working = state.stage as? AiEditStage.Working
            if (runToken !== token || working == null || working.step !is WorkStep.Run) {
                state
            } else {
                // Only Gemini's request leaves the phone, and Google counts it once its last byte has
                // gone; Gemini Nano's steps never count as sent.
                val allGone = stage is RunStage.Sending && stage.total > 0 && stage.sent >= stage.total
                state.copy(stage = AiEditStage.Working(WorkStep.Run(stage), sent = working.sent || allGone))
            }
        }
    }

    /** Checks [text] from [used] against the clips and [choices] (§7) and shows the edit it makes (§8). */
    private suspend fun build(text: String, used: UsedEngine, choices: EditChoices) {
        _uiState.update { it.copy(stage = AiEditStage.Working(WorkStep.Building, sent = used.engine == EditEngine.GEMINI)) }
        val photos = clips.filter { it.isPhoto }.map { it.number }.toSet()
        val edit = withContext(compute) {
            val answer = when (used.engine) {
                EditEngine.GEMINI -> AnswerReader.read(text)
                EditEngine.NANO -> NanoLines.read(text, photos)
            }
            answer?.let { AnswerChecker.check(it, clips, choices) }
        }
        if (edit == null) {
            // Nothing valid was left: the answer is never turned into an edit by other means.
            Log.i(TAG, "the answer had nothing that could be used")
            forgetResult()
            _uiState.update { it.copy(stage = AiEditStage.Failed(RunFailure.Unusable), confirmingLeave = false) }
            return
        }
        answered = Answered(used, edit, choices)
        // The new edit replaces the one Try again set aside.
        dropKept()
        rebuildResult()
    }

    /**
     * Builds the result from its answer with the aspect and music chosen for it, music chosen on
     * the result being made ready first. The latest call wins: it is [rebuild] before the one it
     * replaces stops, so saving waits for it.
     */
    private fun rebuildResult() {
        val replaced = rebuild
        val next = viewModelScope.launch(start = CoroutineStart.LAZY) {
            replaced?.cancelAndJoin()
            pendingMusic?.let { music ->
                val made = materials.music(music, onStatus = ::setMusicStatus)
                pendingMusic = null
                if (made is MadeMusic.Failed) {
                    setMusicStatus(shownMusicStatus)
                    _effects.send(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED))
                    if (resultAspect() == shownAspect) return@launch
                } else {
                    savedState[RESULT_MUSIC] = json.encodeToString(MusicChoice.serializer(), music)
                }
            }
            showResult(resultAspect(), resultMusic())
        }
        rebuild = next
        next.start()
    }

    /**
     * Builds the answer framed for [aspect] with [music] (null keeps the edit's own: the person's
     * music, else the AI's track) and shows it. Music that cannot be made leaves the edit without
     * it, keeping the clips' sound (§8), and says so the first time.
     */
    @OptIn(UnstableApi::class)
    private suspend fun showResult(aspect: AspectChoice?, music: MusicChoice?) {
        val answer = answered ?: return
        val started = SystemClock.elapsedRealtime()
        val wanted = music ?: answer.choices.music ?: answer.edit.music?.let { MusicChoice.Library(it.id) } ?: MusicChoice.None
        val made = materials.music(wanted, onStatus = ::setMusicStatus)
        if (made is MadeMusic.Failed && made.firstTime) _effects.send(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED))
        val prepared = (made as? MadeMusic.Ready)?.music
        val appSettings = settings.settings.first()
        val edit = withContext(compute) {
            EditBuilder.build(
                BuildRequest(
                    edit = answer.edit,
                    clips = clips,
                    choices = answer.choices,
                    aspect = aspect,
                    music = prepared,
                    musicFailed = made is MadeMusic.Failed,
                    resolution = appSettings.defaultResolution,
                    frameRate = appSettings.defaultFrameRate,
                    defaultAspect = appSettings.defaultAspect,
                    fallbackName = PLAN_NAME,
                    nowMillis = clock.nowMillis(),
                    newId = ids::newId,
                ),
            )
        }
        built = edit
        shownAspect = aspect
        shownMusicStatus = when {
            prepared != null -> MusicStatus.READY
            made is MadeMusic.Failed -> MusicStatus.FAILED
            else -> MusicStatus.NONE
        }
        val document = edit.document
        val summary = ResultSummary(
            durationUs = edit.durationUs,
            moments = edit.moments,
            clipsUsed = edit.clipsUsed,
            engine = answer.used,
            summary = answer.edit.summary,
            style = answer.edit.style,
            look = answer.edit.look,
            musicTitle = prepared?.let { titleOf(wanted) },
            unusedClips = answer.edit.unusedClips,
            askedUs = edit.askedUs,
            withoutSound = answer.used.engine == EditEngine.NANO,
            musicFailed = made is MadeMusic.Failed,
        )
        _uiState.update {
            it.copy(
                stage = AiEditStage.Result,
                result = summary,
                resultAspect = AspectChoice.entries.firstOrNull { choice -> choice.ratio == document.canvas.aspectRatio },
                resultMusic = if (prepared != null) wanted else MusicChoice.None,
                durationUs = edit.durationUs,
                confirmingLeave = false,
            )
        }
        val composition = withContext(compute) {
            val render = RenderPlanner.plan(document, offlineAssetIds = emptySet())
            compositions.warm(render)
            compositions.build(render, document.canvas, document.id)
        }
        Log.i(TAG, "built ${edit.moments} moments from ${edit.clipsUsed} clips in ${SystemClock.elapsedRealtime() - started} ms")
        sight.show(composition)
    }

    /**
     * Stops whatever runs and goes back to Setup, an answer that already arrived not being kept; a
     * Try again goes back to the result it would have replaced instead, and gives true.
     */
    private fun stop(): Boolean {
        runToken = null
        work?.cancel()
        work = null
        savedState[WORKING] = false
        forgetResult()
        if (showKept()) return true
        _uiState.update { it.copy(stage = AiEditStage.Setup, confirmingLeave = false) }
        return false
    }

    /**
     * Sets the result shown aside for Try again: its preview goes, but its answer and what was
     * chosen for it stay, in saved state too, until the new edit is built.
     */
    private fun setAside() {
        val answer = answered ?: return
        dropKept()
        val state = _uiState.value
        kept = Kept(answer, state.result, state.resultAspect, state.resultMusic, state.durationUs)
        move(ANSWER, KEPT_ANSWER)
        move(ENGINE_USED, KEPT_ENGINE)
        move(RESULT_ASPECT, KEPT_ASPECT)
        move(RESULT_MUSIC, KEPT_MUSIC)
        // Its answer is no longer the result's, so forgetting the result leaves the answer's file.
        forgetResult()
        _uiState.update { it.copy(keptEdit = true) }
    }

    /** Makes the result set aside the result again in saved state; false when there is none. */
    private fun putBackKept(): Boolean {
        if (!savedState.contains(KEPT_ANSWER)) return false
        move(KEPT_ANSWER, ANSWER)
        move(KEPT_ENGINE, ENGINE_USED)
        move(KEPT_ASPECT, RESULT_ASPECT)
        move(KEPT_MUSIC, RESULT_MUSIC)
        savedState.remove<String>(PREVIOUS)
        savedState[WORKING] = false
        _uiState.update { it.copy(keptEdit = false, confirmingLeave = false) }
        return true
    }

    /**
     * Shows the result set aside again: at once as it was, its preview made again, or, after a
     * restart, read and checked again from its answer. False when there is none.
     */
    private fun showKept(): Boolean {
        val held = kept
        if (!putBackKept()) return false
        kept = null
        if (held == null) {
            work = viewModelScope.launch { rebuildSaved() }
            return true
        }
        answered = held.answered
        _uiState.update {
            it.copy(
                stage = AiEditStage.Result,
                result = held.result,
                resultAspect = held.resultAspect,
                resultMusic = held.resultMusic,
                durationUs = held.durationUs,
            )
        }
        rebuildResult()
        return true
    }

    /** Drops the result Try again set aside, with its answer in the cache. */
    private fun dropKept() {
        kept = null
        savedState.get<String>(KEPT_ANSWER)?.takeIf { it != savedState.get<String>(ANSWER) }?.let(cache::deleteAnswer)
        listOf(KEPT_ANSWER, KEPT_ENGINE, KEPT_ASPECT, KEPT_MUSIC).forEach { savedState.remove<String>(it) }
        _uiState.update { it.copy(keptEdit = false) }
    }

    /** Moves the saved value at [from] to [to], removing [to] when there is none. */
    private fun move(from: String, to: String) {
        val value = savedState.get<String>(from)
        if (value == null) savedState.remove<String>(to) else savedState[to] = value
        savedState.remove<String>(from)
    }

    /**
     * Drops the result: its answer in the cache, what saved state keeps of it, and its preview. The
     * result is gone before its build stops, so a save waiting for that build saves nothing.
     */
    private fun forgetResult() {
        val dropped = rebuild
        val shown = built != null
        rebuild = null
        answered = null
        built = null
        shownAspect = null
        pendingMusic = null
        savedState.get<String>(ANSWER)?.let(cache::deleteAnswer)
        savedState.remove<String>(ANSWER)
        savedState.remove<String>(ENGINE_USED)
        savedState.remove<String>(RESULT_ASPECT)
        savedState.remove<String>(RESULT_MUSIC)
        dropped?.cancel()
        if (shown) sight.show(null)
        // Music made for the dropped result is no news to Setup.
        _uiState.update { it.copy(result = null, resultAspect = null, resultMusic = null, musicStatus = MusicStatus.NONE, durationUs = 0, positionUs = 0) }
    }

    private fun resultAspect(): AspectChoice? = savedState.get<String>(RESULT_ASPECT)?.let { name -> AspectChoice.entries.firstOrNull { it.name == name } }

    private fun resultMusic(): MusicChoice? = savedState.get<String>(RESULT_MUSIC)
        ?.let { saved -> runCatching { json.decodeFromString(MusicChoice.serializer(), saved) }.getOrNull() }

    private fun setMusicStatus(status: MusicStatus) {
        _uiState.update { it.copy(musicStatus = status) }
    }

    private fun save(fallbackName: String, opened: (projectId: String) -> AiEditEffect) {
        val state = _uiState.value
        if (state.saving || state.stage != AiEditStage.Result) return
        _uiState.update { it.copy(saving = true) }
        preview.pause()
        viewModelScope.launch {
            try {
                // A result dropped meanwhile (Change settings, Try again) is not saved.
                val edit = latestEdit() ?: return@launch
                val name = answered?.edit?.title ?: fallbackName
                _effects.send(opened(importer.saveGenerated(edit.document.copy(name = name))))
            } catch (_: IOException) {
                _effects.send(AiEditEffect.ShowMessage(AiEditMessage.SAVE_FAILED))
            } finally {
                _uiState.update { it.copy(saving = false) }
            }
        }
    }

    /**
     * The edit as the result shows it, waiting while a new aspect or music is still being made into
     * it; null when the result was dropped.
     */
    private suspend fun latestEdit(): BuiltEdit? {
        while (true) {
            val job = rebuild
            job?.join()
            if (job === rebuild) return built
        }
    }

    /** The AI a Make would use: [chosen] while it can make the edit, else Gemini with a key, else Gemini Nano. */
    private fun engineFor(chosen: EditEngine?, engines: AutoEditEngines?): EditEngine? {
        engines ?: return null
        return chosen?.takeIf { usable(it, engines) } ?: EditEngine.entries.firstOrNull { usable(it, engines) }
    }

    private fun usable(engine: EditEngine, engines: AutoEditEngines): Boolean = when (engine) {
        EditEngine.GEMINI -> engines.gemini
        EditEngine.NANO -> engines.nano != NanoAvailability.NOT_ON_THIS_PHONE
    }

    private companion object {
        const val TAG = "FfAutoEdit"

        const val CHOICES = "choices"
        const val ANSWER = "answer"
        const val ENGINE_USED = "engine_used"
        const val WORKING = "working"
        const val PREVIOUS = "previous_summary"
        const val RESULT_ASPECT = "result_aspect"
        const val RESULT_MUSIC = "result_music"

        /** The result Try again set aside: its answer's name, who made it, and its aspect and music. */
        const val KEPT_ANSWER = "kept_answer"
        const val KEPT_ENGINE = "kept_engine"
        const val KEPT_ASPECT = "kept_aspect"
        const val KEPT_MUSIC = "kept_music"

        /** The edit's own name; saving gives the project the AI's title, or the screen's fallback name. */
        const val PLAN_NAME = "Auto edit"

        val json = Json { ignoreUnknownKeys = true }

        /** [text] cut at [EditChoices.DESCRIPTION_MAX] characters, without splitting a surrogate pair. */
        fun cut(text: String): String {
            if (text.length <= EditChoices.DESCRIPTION_MAX) return text
            val end = if (text[EditChoices.DESCRIPTION_MAX - 1].isHighSurrogate()) EditChoices.DESCRIPTION_MAX - 1 else EditChoices.DESCRIPTION_MAX
            return text.substring(0, end)
        }

        /** The person's track as the prompt tells it: its length from where it starts, and its tempo when steady. */
        fun forPrompt(music: PlanMusic) = PersonMusic(
            lengthUs = (music.asset.durationUs - music.startUs).coerceAtLeast(0),
            bpm = music.grid.bpm.toFloat().takeIf { !music.grid.isWeak && it > 0f },
        )

        fun titleOf(choice: MusicChoice): String? = when (choice) {
            is MusicChoice.Library -> MusicTrack.byId(choice.trackId)?.title
            is MusicChoice.Phone -> choice.name
            MusicChoice.None -> null
        }
    }
}
