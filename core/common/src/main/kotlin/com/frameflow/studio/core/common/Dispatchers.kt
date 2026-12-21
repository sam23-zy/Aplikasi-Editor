package com.frameflow.studio.core.common

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class DefaultDispatcher

/** A scope that lives as long as the app process (for work that must outlive a screen). */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
