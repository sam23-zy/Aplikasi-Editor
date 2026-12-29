package com.frameflow.studio.core.media.di

import android.content.Context
import com.frameflow.studio.core.media.analysis.MediaAnalyzer
import com.frameflow.studio.core.media.analysis.RetrieverMediaAnalyzer
import com.frameflow.studio.core.media.analysis.RetrieverSceneFinder
import com.frameflow.studio.core.media.analysis.SceneFinder
import com.frameflow.studio.core.media.audio.AndroidVoiceRecorder
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.audio.DecodingMusicBeats
import com.frameflow.studio.core.media.audio.ExoAudioPreviewFactory
import com.frameflow.studio.core.media.audio.MusicBeats
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.audio.SynthMusicLibrary
import com.frameflow.studio.core.media.audio.VoiceRecorder
import com.frameflow.studio.core.media.audio.WaveformCache
import com.frameflow.studio.core.media.audio.WaveformSource
import com.frameflow.studio.core.media.capabilities.AndroidEncoderCatalog
import com.frameflow.studio.core.media.capabilities.AndroidVideoEncoderCapabilities
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.VideoEncoderCapabilities
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.color.MediaLookPictures
import com.frameflow.studio.core.media.edit.FrameStills
import com.frameflow.studio.core.media.edit.MediaCodecReverser
import com.frameflow.studio.core.media.edit.RetrieverFrameStills
import com.frameflow.studio.core.media.edit.VideoReverser
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.media.files.filesFolder
import com.frameflow.studio.core.media.photo.PhotoPreviewFactory
import com.frameflow.studio.core.media.photo.PhotoPreviewRendererFactory
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.media.probe.AndroidMediaAccess
import com.frameflow.studio.core.media.probe.AndroidMediaProbe
import com.frameflow.studio.core.media.probe.AudioDecoders
import com.frameflow.studio.core.media.probe.DeviceAudioDecoders
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.AndroidAudioStoreSource
import com.frameflow.studio.core.media.store.AndroidMediaStoreSource
import com.frameflow.studio.core.media.store.AudioStoreSource
import com.frameflow.studio.core.media.store.MediaStoreSource
import com.frameflow.studio.core.media.thumbnail.AndroidClipStillSource
import com.frameflow.studio.core.media.thumbnail.AndroidProjectThumbnailGenerator
import com.frameflow.studio.core.media.thumbnail.ClipStillSource
import com.frameflow.studio.core.media.thumbnail.ProjectThumbnailGenerator
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaBindingsModule {
    @Binds
    abstract fun mediaStoreSource(impl: AndroidMediaStoreSource): MediaStoreSource

    @Binds
    abstract fun mediaProbe(impl: AndroidMediaProbe): MediaProbe

    @Binds
    abstract fun audioDecoders(impl: DeviceAudioDecoders): AudioDecoders

    @Binds
    abstract fun mediaAccess(impl: AndroidMediaAccess): MediaAccess

    @Binds
    abstract fun projectThumbnailGenerator(impl: AndroidProjectThumbnailGenerator): ProjectThumbnailGenerator

    @Binds
    abstract fun encoderCatalog(impl: AndroidEncoderCatalog): EncoderCatalog

    @Binds
    abstract fun videoEncoderCapabilities(impl: AndroidVideoEncoderCapabilities): VideoEncoderCapabilities

    @Binds
    abstract fun photoPreviewFactory(impl: PhotoPreviewRendererFactory): PhotoPreviewFactory

    @Binds
    abstract fun lookPictures(impl: MediaLookPictures): LookPictureSource

    @Binds
    abstract fun voiceRecorder(impl: AndroidVoiceRecorder): VoiceRecorder

    @Binds
    abstract fun audioStoreSource(impl: AndroidAudioStoreSource): AudioStoreSource

    @Binds
    abstract fun audioPreviewFactory(impl: ExoAudioPreviewFactory): AudioPreviewFactory

    @Binds
    abstract fun waveformSource(impl: WaveformCache): WaveformSource

    @Binds
    abstract fun frameStills(impl: RetrieverFrameStills): FrameStills

    @Binds
    abstract fun videoReverser(impl: MediaCodecReverser): VideoReverser

    @Binds
    abstract fun clipStills(impl: AndroidClipStillSource): ClipStillSource

    @Binds
    abstract fun mediaAnalyzer(impl: RetrieverMediaAnalyzer): MediaAnalyzer

    @Binds
    abstract fun sceneFinder(impl: RetrieverSceneFinder): SceneFinder

    @Binds
    abstract fun musicLibrary(impl: SynthMusicLibrary): MusicLibrary

    @Binds
    abstract fun musicBeats(impl: DecodingMusicBeats): MusicBeats
}

@Module
@InstallIn(SingletonComponent::class)
object MediaProvidersModule {
    @Provides
    @Singleton
    fun mediaDirectories(@ApplicationContext context: Context) = MediaDirectories(
        projects = File(context.filesFolder(), "projects"),
        sounds = File(context.filesFolder(), "sounds"),
        fonts = File(context.filesFolder(), "fonts"),
        waveforms = File(context.cacheFolder(), "waveforms"),
        analysis = File(context.cacheFolder(), "analysis"),
        music = File(context.filesFolder(), "music"),
        art = File(context.filesFolder(), "assets"),
        templates = File(context.filesFolder(), "templates"),
        placeholders = File(context.cacheFolder(), "placeholders"),
        aiResults = File(context.filesFolder(), MediaDirectories.AI_RESULTS),
    )

    @Provides
    fun previewPlayerFactory(@ApplicationContext context: Context): PreviewPlayerFactory =
        PreviewPlayerFactory { ProjectPreviewPlayer(context) }
}
