package com.frameflow.studio.feature.editor.audio

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.feature.editor.R
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** The names sound gets as it is added to a project, in the app's language. */
interface AudioNames {
    /** A built-in sound's name. */
    fun sound(sound: Sound): String

    /** The name of a project's [number]th voice recording: "Voice 2". */
    fun recording(number: Int): String
}

/** [AudioNames] from the app's strings, in the language chosen in Settings. */
internal class ResourceAudioNames @Inject constructor(@ApplicationContext private val context: Context) : AudioNames {
    override fun sound(sound: Sound): String = localized().getString(sound.label)

    override fun recording(number: Int): String = localized().getString(R.string.editor_voice_name, number)

    /** Before Android 13 only activities follow the language picked in Settings, so the names are looked up in it here. */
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
internal interface AudioNamesModule {
    @Binds
    fun audioNames(names: ResourceAudioNames): AudioNames
}
