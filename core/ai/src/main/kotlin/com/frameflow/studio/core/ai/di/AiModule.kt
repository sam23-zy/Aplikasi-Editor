package com.frameflow.studio.core.ai.di

import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.DefaultAutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.DefaultEditRunner
import com.frameflow.studio.core.ai.autoedit.EditRunner
import com.frameflow.studio.core.ai.autoedit.InputWriter
import com.frameflow.studio.core.ai.autoedit.RunInputWriter
import com.frameflow.studio.core.ai.cutout.MlKitSubjectCutter
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.DefaultAiEngines
import com.frameflow.studio.core.ai.framing.MlKitFaceFinder
import com.frameflow.studio.core.ai.engine.EngineInstaller
import com.frameflow.studio.core.ai.engine.FaceFinder
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.ai.engine.SubjectCutter
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.ai.mlkit.PlayModules
import com.frameflow.studio.core.ai.nano.MlKitNanoModel
import com.frameflow.studio.core.ai.nano.NanoModel
import com.frameflow.studio.core.ai.speech.MlKitSpeechListener
import com.frameflow.studio.core.ai.voice.AndroidVoiceMaker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binds the on-phone AI engines and AI Auto Edit's runner. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindingsModule {
    @Binds
    abstract fun subjectCutter(cutter: MlKitSubjectCutter): SubjectCutter

    @Binds
    abstract fun engineInstaller(modules: PlayModules): EngineInstaller

    @Binds
    abstract fun faceFinder(finder: MlKitFaceFinder): FaceFinder

    @Binds
    abstract fun speechListener(listener: MlKitSpeechListener): SpeechListener

    @Binds
    abstract fun voiceMaker(maker: AndroidVoiceMaker): VoiceMaker

    @Binds
    abstract fun aiEngines(engines: DefaultAiEngines): AiEngines

    @Binds
    abstract fun inputWriter(writer: RunInputWriter): InputWriter

    @Binds
    abstract fun nanoModel(model: MlKitNanoModel): NanoModel

    @Binds
    abstract fun editRunner(runner: DefaultEditRunner): EditRunner
}

/** Which AIs Auto Edit can use. Kept apart from the engines so a test can put its own in. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AutoEditAvailabilityModule {
    @Binds
    abstract fun autoEditAvailability(availability: DefaultAutoEditAvailability): AutoEditAvailability
}
