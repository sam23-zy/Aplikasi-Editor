package com.frameflow.studio.feature.autoedit.template

import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.autoedit.template.TemplateMedia
import com.frameflow.studio.core.autoedit.template.TemplatePlan
import com.frameflow.studio.core.autoedit.template.TemplateRequest
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.media.art.TemplateAssets
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.feature.autoedit.AutoEditStage
import com.frameflow.studio.feature.autoedit.EditMaterials
import com.frameflow.studio.feature.autoedit.MadeMusic
import com.frameflow.studio.feature.autoedit.MusicStatus
import com.frameflow.studio.feature.autoedit.PreviewInSight
import com.frameflow.studio.feature.autoedit.navigation.SlotPick
import com.frameflow.studio.feature.autoedit.navigation.TemplateResultRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The template result screen (design §9): looks through the picked media, fills the template with
 * it and plays the edit in place, where the person can change its duration, texts and music and
 * replace what fills a slot. Nothing is saved until [edit] or [export].
 *
 * Every change makes the edit again from the start: the job making the last one is cancelled, so
 * only the latest choice reaches the preview.
 */
@HiltViewModel(assistedFactory = TemplateResultViewModel.Factory::class)
internal class TemplateResultViewModel @AssistedInject constructor(
    @Assisted private val route: TemplateResultRoute,
    private val savedState: SavedStateHandle,
    private val catalog: TemplateCatalog,
    private val assets: TemplateAssets,
    private val materials: EditMaterials,
    private val compositions: CompositionFactory,
    private val locator: MediaLocator,
    playerFactory: PreviewPlayerFactory,
    private val importer: ImportMediaUseCase,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: TemplateResultRoute): TemplateResultViewModel
    }

    /** What the person chose, kept across process death. Null [texts] are the placeholders; null [music] is the template's own. */
    @Serializable
    private data class Choices(
        val scale: Float = 1f,
        val texts: List<String>? = null,
        val music: MusicChoice? = null,
        val picks: List<SlotPick> = emptyList(),
    )

    /** The template and the picked media as looked through, with the template's own pictures and sounds made ready. */
    private class Looked(
        val template: Template,
        val items: List<PlanItem>,
        val unreadable: Int,
        val media: TemplateMedia,
        val settings: AppSettings,
    )

    /** What the person picked for a slot, looked through. */
    private class Pin(val pick: SlotPick, val item: PlanItem)

    private val preview = playerFactory.create()
    private val sight = PreviewInSight(preview)

    /** The preview's player for a surface to show; a new one comes when the edit needs another video graph. */
    val player: StateFlow<Player?> = preview.player

    private var choices = restoredChoices()

    private val _uiState = MutableStateFlow(
        TemplateResultUiState(AutoEditStage.Looking(0, route.uris.size + choices.picks.size), scale = choices.scale),
    )
    val uiState: StateFlow<TemplateResultUiState> = _uiState.asStateFlow()

    private val _effects = Channel<TemplateResultEffect>(Channel.BUFFERED)
    val effects: Flow<TemplateResultEffect> = _effects.receiveAsFlow()

    /** The template once found: null until then, and when it is no longer there. */
    private var template: Template? = null
    private val loaded = CompletableDeferred<Template?>()

    /** The person's picks for slots, by slot. */
    private val pins = LinkedHashMap<Int, Pin>()

    private var looked: Looked? = null
    private var buildJob: Job? = null
    private var plan: TemplatePlan? = null

    init {
        viewModelScope.launch {
            preview.state.collect { state -> _uiState.update { it.copy(isPlaying = state.isPlaying, positionUs = state.positionUs) } }
        }
        viewModelScope.launch { look() }
    }

    /** One of [TemplateBuilder.SCALES]: every slot's beats times [scale]. */
    fun setScale(scale: Float) {
        if (scale !in TemplateBuilder.SCALES || scale == choices.scale) return
        change(choices.copy(scale = scale))
    }

    /**
     * The words in place of text [index]'s placeholder, cut at [TextClip.MAX_TEXT] characters; blank
     * leaves the text out. The edit is made again once typing pauses, so the preview does not start
     * over at every letter.
     */
    fun setText(index: Int, text: String) {
        val template = template ?: return
        if (index !in template.texts.indices) return
        val words = (choices.texts ?: template.texts.map { it.text }).toMutableList()
        while (words.size < template.texts.size) words += template.texts[words.size].text
        val cut = text.take(TextClip.MAX_TEXT)
        if (words[index] == cut) return
        words[index] = cut
        change(choices.copy(texts = words), settleMs = TEXT_PAUSE_MS)
    }

    /** The edit's music; one picked before the template is found (a hand-back after process death) is kept for it. */
    fun setMusic(choice: MusicChoice) {
        if (choice == (template?.let(::musicOf) ?: choices.music)) return
        change(choices.copy(music = choice))
    }

    /** Opens the music picker; its song comes back through [onMusicPicked]. */
    fun pickFromPhone() {
        _effects.trySend(TemplateResultEffect.PickMusic)
    }

    fun onMusicPicked(uri: String, name: String) = setMusic(MusicChoice.Phone(uri, name))

    /** Opens the gallery for one item for [slot]; a card is the template's own and cannot be replaced. */
    fun replaceSlot(slot: Int) {
        val state = _uiState.value
        if (state.stage != AutoEditStage.Ready || state.slots.none { it.slot == slot && it.replaceable }) return
        _effects.trySend(TemplateResultEffect.PickForSlot(slot))
    }

    /**
     * [pick] fills its slot from now on. A file that cannot be used says so; one too short for the
     * slot is said and let go when the edit is made.
     */
    fun onSlotPicked(pick: SlotPick) {
        viewModelScope.launch {
            val template = loaded.await() ?: return@launch
            if (pick.slot !in template.slots.indices) return@launch
            _uiState.update { it.copy(replacing = it.replacing + pick.slot) }
            val item = try {
                materials.lookOne(pick.uri, pick.dateMillis)
            } finally {
                _uiState.update { it.copy(replacing = it.replacing - pick.slot) }
            }
            if (item == null) {
                _effects.send(TemplateResultEffect.ShowMessage(TemplateMessage.CANNOT_USE))
                return@launch
            }
            pins[pick.slot] = Pin(pick, item)
            change(choices.copy(picks = choices.picks.filter { it.slot != pick.slot } + pick))
        }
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

    /** Saves the edit as a new project named as the template ([fallbackName] for one without a name) and opens it in the editor. */
    fun edit(fallbackName: String) = save(fallbackName) { TemplateResultEffect.OpenEditor(it) }

    /** Saves the edit as [edit] does and opens its export screen. */
    fun export(fallbackName: String) = save(fallbackName) { TemplateResultEffect.OpenExport(it) }

    override fun onCleared() {
        preview.release()
    }

    private fun restoredChoices(): Choices {
        val saved = savedState.get<String>(CHOICES_KEY)
            ?.let { runCatching { json.decodeFromString(Choices.serializer(), it) }.getOrNull() }
            ?: return Choices()
        return if (saved.scale in TemplateBuilder.SCALES) saved else saved.copy(scale = 1f)
    }

    private fun change(next: Choices, settleMs: Long = 0) {
        remember(next)
        _uiState.update { it.withChoices() }
        rebuild(settleMs)
    }

    private fun remember(next: Choices) {
        choices = next
        savedState[CHOICES_KEY] = json.encodeToString(Choices.serializer(), next)
    }

    /** This state showing the choices as they are now. */
    private fun TemplateResultUiState.withChoices(): TemplateResultUiState {
        val template = template ?: return copy(scale = choices.scale)
        val music = musicOf(template)
        return copy(
            scale = choices.scale,
            texts = template.texts.mapIndexed { i, text -> TextEntry(text.text, choices.texts?.getOrNull(i) ?: text.text) },
            music = music,
            musicName = nameOf(music),
        )
    }

    private fun trackOf(template: Template): MusicTrack? = template.music?.trackId?.let(MusicTrack::byId)

    /** The music the edit uses: the person's choice, else the template's own track (none for a track this version does not know). */
    private fun musicOf(template: Template): MusicChoice =
        choices.music ?: trackOf(template)?.let { MusicChoice.Library(it.id) } ?: MusicChoice.None

    private fun nameOf(choice: MusicChoice): String? = when (choice) {
        is MusicChoice.Library -> MusicTrack.byId(choice.trackId)?.title
        is MusicChoice.Phone -> choice.name
        MusicChoice.None -> null
    }

    private suspend fun look() {
        val template = catalog.find(route.templateId)
        this.template = template
        loaded.complete(template)
        if (template == null) {
            _uiState.update { it.copy(stage = AutoEditStage.NothingReadable, missing = true) }
            _effects.send(TemplateResultEffect.ShowMessage(TemplateMessage.MISSING))
            return
        }
        _uiState.update {
            it.copy(
                name = template.name,
                frame = template.aspect,
                templateTrackId = trackOf(template)?.id,
                scaleLengthsUs = TemplateBuilder.SCALES.map { scale -> TemplateBuilder.lengthUs(template, null, scale) },
            ).withChoices()
        }
        val appSettings = settings.settings.first()
        val total = route.uris.size + choices.picks.size
        val (media, prepared) = coroutineScope {
            val prepared = async { assets.prepare(template) }
            val media = materials.look(route.uris, route.dates) { done, _ -> setLooking(done, total) }
            restorePins(start = route.uris.size, total = total)
            media to prepared.await()
        }
        val found = Looked(template, media.items, media.unreadable, prepared, appSettings)
        // Whether anything can fill the template does not hang on its music: a plan without any tells.
        val request = request(found, music = null)
        val usable = withContext(compute) { TemplateBuilder.build(request).clipCount > 0 }
        if (!usable) {
            _uiState.update { it.copy(stage = AutoEditStage.NothingReadable) }
            return
        }
        looked = found
        _uiState.update { it.copy(stage = AutoEditStage.Ready) }
        rebuild()
    }

    private fun setLooking(done: Int, total: Int) {
        _uiState.update { it.copy(stage = AutoEditStage.Looking(done, total)) }
    }

    /** Looks through the picks kept across process death again; one that can no longer be read is let go. */
    private suspend fun restorePins(start: Int, total: Int) {
        val gone = ArrayList<SlotPick>()
        choices.picks.toList().forEachIndexed { k, pick ->
            val item = materials.lookOne(pick.uri, pick.dateMillis)
            if (item == null) gone += pick else pins.putIfAbsent(pick.slot, Pin(pick, item))
            setLooking(start + k + 1, total)
        }
        if (gone.isNotEmpty()) remember(choices.copy(picks = choices.picks - gone.toSet()))
    }

    private fun request(found: Looked, music: PlanMusic?) = TemplateRequest(
        template = found.template,
        items = found.items,
        pinned = pins.mapValues { it.value.item },
        music = music,
        scale = choices.scale,
        texts = choices.texts,
        media = found.media,
        resolution = found.settings.defaultResolution,
        frameRate = found.settings.defaultFrameRate,
        nowMillis = clock.nowMillis(),
        newId = ids::newId,
    )

    /** Makes the edit of the choices as they are, after [settleMs], and plays it from the start. */
    @OptIn(UnstableApi::class)
    private fun rebuild(settleMs: Long = 0) {
        val found = looked ?: return
        buildJob?.cancel()
        buildJob = viewModelScope.launch {
            if (settleMs > 0) delay(settleMs)
            val music = musicFor(found.template)
            var made = build(found, music)
            // A pick too short for its slot is let go, and the edit made without it.
            val refused = pins.filterValues { pin -> made.leftOut.any { it.assetId == pin.item.asset.id } }.keys.toSet()
            if (refused.isNotEmpty()) {
                refused.forEach(pins::remove)
                remember(choices.copy(picks = choices.picks.filter { it.slot !in refused }))
                _effects.trySend(TemplateResultEffect.ShowMessage(TemplateMessage.TOO_SHORT_FOR_SLOT))
                made = build(found, music)
            }
            plan = made
            _uiState.update {
                it.copy(
                    slots = thumbs(found, made),
                    scaleLengthsUs = TemplateBuilder.SCALES.map { scale -> TemplateBuilder.lengthUs(found.template, music, scale) },
                    durationUs = made.durationUs,
                    clipCount = made.clipCount,
                    leftOut = made.leftOut.size + found.unreadable,
                )
            }
            if (made.clipCount == 0) {
                // Nothing fills the template at these choices: nothing to play or save.
                preview.pause()
                sight.cancel()
                return@launch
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

    private suspend fun build(found: Looked, music: PlanMusic?): TemplatePlan {
        val request = request(found, music)
        return withContext(compute) { TemplateBuilder.build(request) }
    }

    /** The edit's music made ready, or null for none, and when it cannot be made or read (said the first time). */
    private suspend fun musicFor(template: Template): PlanMusic? {
        val choice = musicOf(template)
        // The template's own track starts at its bar; any other music from its start.
        val startBar = template.music?.takeIf { choice is MusicChoice.Library && choice.trackId == it.trackId }?.startBar ?: 0
        return when (val made = materials.music(choice, startBar, onStatus = ::setMusicStatus)) {
            MadeMusic.None -> null
            is MadeMusic.Ready -> made.music
            is MadeMusic.Failed -> {
                if (made.firstTime) _effects.trySend(TemplateResultEffect.ShowMessage(TemplateMessage.MUSIC_FAILED))
                null
            }
        }
    }

    private fun setMusicStatus(status: MusicStatus) {
        _uiState.update { it.copy(musicStatus = status) }
    }

    /** Each slot of the template as [plan] fills it, numbered as the person sees it. */
    private fun thumbs(found: Looked, plan: TemplatePlan): List<SlotThumb> {
        val fills = plan.fills.associateBy { it.slot }
        var clips = 0
        var cards = 0
        return found.template.slots.mapIndexed { index, slot ->
            val fill = fills[index]
            val item = fill?.item
            val card = fill != null && item == null
            val asset = item?.asset ?: slot.art?.takeIf { card }?.let(found.media::art)
            SlotThumb(
                slot = index,
                number = if (card) ++cards else ++clips,
                uri = asset?.let { locator.uriOf(it, plan.document.id) },
                isVideo = item?.asset?.kind == MediaKind.VIDEO,
                atUs = fill?.sourceStartUs ?: 0,
                replaceable = !card,
            )
        }
    }

    private fun save(fallbackName: String, opened: (projectId: String) -> TemplateResultEffect) {
        val state = _uiState.value
        val found = looked
        // Media still being looked at for a slot would be missing from what is saved.
        if (state.saving || state.stage != AutoEditStage.Ready || state.replacing.isNotEmpty() || found == null) return
        _uiState.update { it.copy(saving = true) }
        preview.pause()
        viewModelScope.launch {
            try {
                val latest = latestPlan()
                if (latest.clipCount == 0) return@launch
                val name = found.template.name.trim().ifBlank { fallbackName }
                _effects.send(opened(importer.saveGenerated(latest.document.copy(name = name))))
            } catch (_: IOException) {
                _effects.send(TemplateResultEffect.ShowMessage(TemplateMessage.SAVE_FAILED))
            } finally {
                _uiState.update { it.copy(saving = false) }
            }
        }
    }

    /** The edit of the choices as they are now, waiting while it is still being made. */
    private suspend fun latestPlan(): TemplatePlan {
        while (true) {
            val job = buildJob
            job?.join()
            if (job === buildJob) return checkNotNull(plan) { "A template was saved before it was made" }
        }
    }

    private companion object {
        const val CHOICES_KEY = "template_choices"
        const val TEXT_PAUSE_MS = 600L

        val json = Json { ignoreUnknownKeys = true }
    }
}
