package com.frameflow.studio.feature.editor

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.feature.editor.art.label
import com.frameflow.studio.feature.editor.audio.label
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** The names and words items get as they are added to a project, in the app's language. */
interface ItemNames {
    /** A built-in sound's name. */
    fun sound(sound: Sound): String

    /** The name of a project's [number]th voice recording: "Voice 2". */
    fun recording(number: Int): String

    /** The words a new text starts with: "Text". */
    fun newText(): String

    /** The words a new caption starts with: "Caption". */
    fun newCaption(): String

    /** A sticker's name, as the timeline shows it. */
    fun sticker(sticker: StickerArt): String

    /** A shape's name. */
    fun shape(kind: ShapeKind): String

    /** A frame's name. */
    fun frame(frame: FrameArt): String

    /** A background card's name: its colour's or gradient's. */
    fun backdrop(backdrop: Backdrop): String
}

/** [ItemNames] from the app's strings, in the language chosen in Settings. */
internal class ResourceItemNames @Inject constructor(@ApplicationContext private val context: Context) : ItemNames {
    override fun sound(sound: Sound): String = localized().getString(sound.label)

    override fun recording(number: Int): String = localized().getString(R.string.editor_voice_name, number)

    override fun newText(): String = localized().getString(R.string.editor_text_new)

    override fun newCaption(): String = localized().getString(R.string.editor_caption_new)

    override fun sticker(sticker: StickerArt): String = localized().getString(sticker.label)

    override fun shape(kind: ShapeKind): String = localized().getString(kind.label)

    override fun frame(frame: FrameArt): String = localized().getString(frame.label)

    override fun backdrop(backdrop: Backdrop): String = localized().getString(backdrop.label)

    /**
     * Before Android 13 only activities follow the language picked in Settings, so the names are
     * looked up in it here. The app bundle keeps every language in the base (app/build.gradle.kts),
     * so the chosen one's strings are always installed.
     */
    @SuppressLint("AppBundleLocaleChanges")
    private fun localized(): Context {
        val chosen = AppCompatDelegate.getApplicationLocales()
        if (chosen.isEmpty) return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(chosen.toLanguageTags()))
        return context.createConfigurationContext(configuration)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ItemNamesModule {
    @Binds
    fun itemNames(names: ResourceItemNames): ItemNames
}
