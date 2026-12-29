package com.frameflow.studio.feature.autoedit.template

import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.autoedit.template.TemplateRequest
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.TemplateAssets
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.feature.autoedit.EditMaterials
import com.frameflow.studio.feature.autoedit.PreviewInSight
import com.frameflow.studio.feature.autoedit.MadeMusic
import com.frameflow.studio.feature.autoedit.MusicStatus
import com.frameflow.studio.feature.autoedit.navigation.TemplateRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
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

/**
 * A template played as it will be with the person's media: each media slot shows a numbered
 * placeholder still, and the template's music, texts, transitions, effects, cards, stickers and
 * sounds play as they are. Its pictures and sounds are made first, then its music; a picture
 * that cannot be made is left out, and music that cannot be made is said, then left out.
 */
@HiltViewModel(assistedFactory = TemplateViewModel.Factory::class)
internal class TemplateViewModel @AssistedInject constructor(
    @Assisted private val route: TemplateRoute,
    private val catalog: TemplateCatalog,
    private val assets: TemplateAssets,
    private val art: ArtLibrary,
    private val materials: EditMaterials,
    private val compositions: CompositionFactory,
    playerFactory: PreviewPlayerFactory,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: TemplateRoute): TemplateViewModel
    }

    private val preview = playerFactory.create()
    private val sight = PreviewInSight(preview)

    /** The preview's player for a surface to show; null until there is something to play. */
    val player: StateFlow<Player?> = preview.player

    private val _uiState = MutableStateFlow(
        TemplateUiState(
            stage = TemplateStage.Loading,
            name = "",
            lengthUs = 0,
            mediaSlots = 0,
            musicTitle = null,
            frame = AspectRatio.Portrait9x16,
            isPlaying = false,
            positionUs = 0,
            preparingMusic = false,
            building = true,
        ),
    )
    val uiState: StateFlow<TemplateUiState> = _uiState.asStateFlow()

    private val _effects = Channel<TemplateEffect>(Channel.BUFFERED)
    val effects: Flow<TemplateEffect> = _effects.receiveAsFlow()

    private var template: Template? = null

    init {
        viewModelScope.launch {
            preview.state.collect { state -> _uiState.update { it.copy(isPlaying = state.isPlaying, positionUs = state.positionUs) } }
        }
        viewModelScope.launch { load() }
    }

    fun togglePlay() {
        if (preview.state.value.isPlaying) preview.pause() else preview.play()
    }

    fun seekTo(positionUs: Long) {
        preview.seekTo(positionUs.coerceIn(0, _uiState.value.lengthUs))
    }

    /** The screen is in sight again: a preview made meanwhile starts now. */
    fun onStart() = sight.onStart()

    /** The screen went out of sight: the preview pauses. */
    fun onStop() = sight.onStop()

    /** Asks the gallery for as many items as the template has media slots. */
    fun useTemplate() {
        val found = template ?: return
        _effects.trySend(TemplateEffect.UseTemplate(found.id, found.mediaSlots))
    }

    override fun onCleared() {
        preview.release()
    }

    @OptIn(UnstableApi::class)
    private suspend fun load() {
        val found = catalog.find(route.templateId)
        if (found == null) {
            _uiState.update { it.copy(stage = TemplateStage.Missing, building = false) }
            return
        }
        template = found
        val track = found.music?.let { MusicTrack.byId(it.trackId) }
        _uiState.update {
            it.copy(
                stage = TemplateStage.Ready,
                name = found.name,
                lengthUs = found.lengthUs(),
                mediaSlots = found.mediaSlots,
                musicTitle = track?.title,
                frame = found.aspect,
            )
        }
        val media = assets.prepare(found)
        val pins = placeholders(found)
        val music = if (track != null) musicFor(track, found.music?.startBar ?: 0) else null
        val appSettings = settings.settings.first()
        val request = TemplateRequest(
            template = found,
            items = pins.values.toList(),
            pinned = pins,
            music = music,
            media = media,
            resolution = appSettings.defaultResolution,
            frameRate = appSettings.defaultFrameRate,
            nowMillis = clock.nowMillis(),
            newId = ids::newId,
        )
        val plan = withContext(compute) { TemplateBuilder.build(request) }
        if (plan.clipCount == 0) {
            _uiState.update { it.copy(building = false) }
            return
        }
        _uiState.update { it.copy(lengthUs = plan.durationUs) }
        val document = plan.document
        val composition = withContext(compute) {
            val render = RenderPlanner.plan(document, offlineAssetIds = emptySet())
            compositions.warm(render)
            compositions.build(render, document.canvas, document.id)
        }
        preview.setComposition(composition, 0)
        _uiState.update { it.copy(building = false) }
        sight.start()
    }

    /**
     * A numbered placeholder pinned to each media slot, numbered in order from 1 as the person's
     * picked items will be. One that cannot be drawn is left out; the slot is then filled by
     * another placeholder, as a slot is when the person picks fewer items than it has slots.
     */
    private suspend fun placeholders(template: Template): Map<Int, PlanItem> {
        val size = ArtSizes.forAspect(template.aspect)
        val now = clock.nowMillis()
        val pins = LinkedHashMap<Int, PlanItem>()
        var number = 0
        template.slots.forEachIndexed { slot, it ->
            if (it.art != null) return@forEachIndexed
            number++
            val asset = try {
                art.placeholder(number, size, now)
            } catch (_: IOException) {
                return@forEachIndexed
            }
            pins[slot] = PlanItem(asset, analysis = null)
        }
        return pins
    }

    /** The template's track from [startBar], or null when it cannot be made, which is said. */
    private suspend fun musicFor(track: MusicTrack, startBar: Int): PlanMusic? {
        val made = materials.music(MusicChoice.Library(track.id), startBar) { status ->
            _uiState.update { it.copy(preparingMusic = status == MusicStatus.PREPARING || status == MusicStatus.FINDING_BEAT) }
        }
        return when (made) {
            is MadeMusic.Ready -> made.music
            is MadeMusic.Failed -> {
                _uiState.update { it.copy(musicTitle = null) }
                _effects.trySend(TemplateEffect.MusicFailed)
                null
            }
            MadeMusic.None -> null
        }
    }
}
