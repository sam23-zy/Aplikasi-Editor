package com.frameflow.studio.core.ai.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binds the on-phone AI engines. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindingsModule
