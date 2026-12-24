package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.AspectChoice
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The Music row: a library track, a song from the phone, or none. */
@Serializable
sealed interface MusicChoice {
    @Serializable
    @SerialName("library")
    data class Library(val trackId: String) : MusicChoice

    @Serializable
    @SerialName("phone")
    data class Phone(val uri: String, val name: String) : MusicChoice

    @Serializable
    @SerialName("none")
    data object None : MusicChoice
}

/** The Order row. */
@Serializable
enum class ItemOrder { AS_PICKED, BY_DATE }

/**
 * Everything the person chose on the Auto Edit screen (design §6.2). A null [durationS] is Auto;
 * a null [music], [aspect] or [originalSound] follows the style until the person sets it.
 */
@Serializable
data class AutoEditOptions(
    val style: AutoEditStyle = AutoEditStyle.CINEMATIC,
    val durationS: Int? = null,
    val music: MusicChoice? = null,
    val aspect: AspectChoice? = null,
    val transitions: TransitionSet = TransitionSet.STYLE,
    val intensity: Intensity = Intensity.MEDIUM,
    val originalSound: Boolean? = null,
    val order: ItemOrder = ItemOrder.AS_PICKED,
    val title: String = "",
    val seed: Int = 0,
) {
    /** The music to use: the person's choice, or the style's track; Music Sync never goes without. */
    fun effectiveMusic(): MusicChoice = when {
        music == null -> MusicChoice.Library(style.defaultTrack.id)
        music == MusicChoice.None && style == AutoEditStyle.MUSIC_SYNC -> MusicChoice.Library(style.defaultTrack.id)
        else -> music
    }

    /** The person's aspect, else 9:16 for Social Media, else Settings' default. */
    fun effectiveAspect(settingsDefault: AspectChoice): AspectChoice =
        aspect ?: if (style == AutoEditStyle.SOCIAL_MEDIA) AspectChoice.R9_16 else settingsDefault

    /**
     * Whether the clips' own sound plays: as the person set it, else the style's — except that an
     * edit [without music][hasMusic] keeps it, since it is then the only sound.
     */
    fun effectiveOriginalSound(hasMusic: Boolean = effectiveMusic() != MusicChoice.None): Boolean =
        originalSound ?: (!hasMusic || style.originalSound)

    /** Another style, keeping what the person set, except that None gives way to Music Sync's own track. */
    fun withStyle(style: AutoEditStyle): AutoEditOptions =
        copy(style = style, music = if (style == AutoEditStyle.MUSIC_SYNC && music == MusicChoice.None) null else music)

    companion object {
        val DURATIONS = listOf(15, 30, 45, 60)
        const val MAX_TITLE = 60
    }
}
