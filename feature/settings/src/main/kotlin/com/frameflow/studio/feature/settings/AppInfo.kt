package com.frameflow.studio.feature.settings

/** What About shows of this build; the app fills it from its build config. */
data class AppInfo(
    val versionName: String,
    val versionCode: Long,
    val buildType: String,
    /** Short commit the build was made from, or "local". */
    val commit: String,
)
