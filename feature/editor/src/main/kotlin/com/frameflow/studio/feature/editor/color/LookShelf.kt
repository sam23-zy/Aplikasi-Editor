package com.frameflow.studio.feature.editor.color

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.looks.SavedLut
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.ColorPreset
import com.frameflow.studio.core.model.FilterChoice
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The picture the Filters panel shows its looks on. */
internal sealed interface LookPicture {
    data class Photo(val image: PhotoImage, val transform: ClipTransform) : LookPicture

    /** The frame of the video at [uri] nearest [atUs] in the source. */
    data class Frame(val uri: String, val atUs: Long, val transform: ClipTransform) : LookPicture
}

/** The user's looks and presets, and while the Filters panel is open, the picture coloured by each look. */
@Immutable
data class LooksUi(
    val luts: List<SavedLut> = emptyList(),
    val presets: List<ColorPreset> = emptyList(),
    val thumbnails: Map<String, ImageBitmap> = emptyMap(),
    /** The open panel's grade names a look this device does not have. */
    val missingLook: Boolean = false,
) {
    internal fun filtersFor(grade: ColorGrade) = FiltersUi(grade, thumbnails, luts, presets, missingLook)
}

/**
 * Keeps [state] for the Filters panel: the library's looks, and for the panel that is open (see
 * [show]) a thumbnail of each look and whether its own look is missing. Thumbnails are drawn on
 * [compute], a few at a time, and kept while their picture and colour stay the same.
 */
internal class LookShelf(
    scope: CoroutineScope,
    private val looks: LookLibrary,
    private val pictures: LookPictureSource,
    private val compute: CoroutineDispatcher,
) {
    /** What the open panel colours: [picture], graded by [grade]. */
    data class Target(val picture: LookPicture, val grade: ColorGrade)

    private val target = MutableStateFlow<Target?>(null)
    private val thumbnails = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    private val missing = MutableStateFlow(false)

    /** The picture last read, so that it is read again only when it changes. */
    private var source: Pair<LookPicture, Bitmap?>? = null

    /** Each thumbnail drawn for [source], with the grade it shows. */
    private val drawn = HashMap<String, Pair<ColorGrade, ImageBitmap>>()

    val state: StateFlow<LooksUi> = combine(looks.luts, looks.presets, thumbnails, missing, ::LooksUi)
        .stateIn(scope, SharingStarted.Eagerly, LooksUi())

    init {
        // A change of look or intensity draws nothing again: every thumbnail sets its own look.
        val drawing = target.map { it?.let { open -> open.picture to open.grade.copy(filter = null) } }.distinctUntilChanged()
        scope.launch {
            combine(drawing, looks.luts, looks.presets, ::Triple).collectLatest { (shown, luts, presets) ->
                if (shown == null) clear() else draw(shown.first, shown.second, luts, presets)
            }
        }
        scope.launch {
            combine(target.map { it?.grade?.filter?.id }.distinctUntilChanged(), looks.luts) { id, _ -> id }
                .collectLatest { id -> missing.value = id != null && !isAvailable(FilterChoice(id)) }
        }
    }

    /** The panel opened, or what it shows changed; null when it closes, which lets the thumbnails go. */
    fun show(open: Target?) {
        target.value = open
    }

    private fun clear() {
        source = null
        drawn.clear()
        thumbnails.value = emptyMap()
    }

    private suspend fun isAvailable(choice: FilterChoice): Boolean {
        looks.warm(listOf(choice))
        return looks.lut(choice) != null
    }

    private suspend fun draw(picture: LookPicture, base: ColorGrade, luts: List<SavedLut>, presets: List<ColorPreset>) {
        val bitmap = pictureOf(picture) ?: return run { thumbnails.value = emptyMap() }
        val wanted = buildList {
            add(LookKeys.NONE to base)
            presets.forEach { add(LookKeys.preset(it.id) to it.grade) }
            luts.forEach { add(LookKeys.lut(it.id) to base.copy(filter = FilterChoice.lut(it.id))) }
            BuiltInLooks.names.forEach { add(LookKeys.builtin(it) to base.copy(filter = FilterChoice.builtin(it))) }
        }
        val keys = wanted.mapTo(HashSet()) { it.first }
        drawn.keys.retainAll(keys)
        looks.warm(wanted.mapNotNull { it.second.filter })
        withContext(compute) {
            val out = LinkedHashMap<String, ImageBitmap>()
            var fresh = 0
            for ((key, grade) in wanted) {
                ensureActive()
                val kept = drawn[key]?.takeIf { it.first == grade }?.second
                out[key] = kept ?: LookThumbnails.render(bitmap, grade, grade.filter?.let(looks::lut)).asImageBitmap()
                    .also { drawn[key] = grade to it }
                // The ones not drawn again yet keep their old picture until they are.
                if (kept == null && ++fresh % BATCH == 0) thumbnails.value = thumbnails.value.filterKeys { it in keys } + out
            }
            thumbnails.value = out
        }
    }

    private suspend fun pictureOf(picture: LookPicture): Bitmap? {
        source?.let { (shown, bitmap) -> if (shown == picture) return bitmap }
        drawn.clear()
        val bitmap = when (picture) {
            is LookPicture.Photo -> pictures.photo(picture.image, picture.transform, LookThumbnails.MAX_PX)
            is LookPicture.Frame -> pictures.videoFrame(picture.uri, picture.atUs, picture.transform, LookThumbnails.MAX_PX)
        }
        source = picture to bitmap
        return bitmap
    }

    private companion object {
        /** Thumbnails drawn between updates of the panel. */
        const val BATCH = 4
    }
}
