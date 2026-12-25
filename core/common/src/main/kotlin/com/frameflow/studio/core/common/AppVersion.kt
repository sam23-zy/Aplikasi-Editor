package com.frameflow.studio.core.common

import javax.inject.Qualifier

/** The app's version name, as the cloud user agent names it. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppVersionName
