package com.frameflow.studio.core.ai.cloud

import javax.inject.Qualifier

/** The DataStore file `ai_keys`: the sealed API keys. Never backed up. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AiKeysPreferences

/** The DataStore file `ai_cloud`: consent, limits, usage and job records. Never backed up. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AiCloudPreferences
