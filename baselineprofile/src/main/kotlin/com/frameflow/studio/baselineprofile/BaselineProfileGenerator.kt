package com.frameflow.studio.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Makes the profile the app ships with: the code a person runs first (start-up to Home, every
 * tab, the templates, a new project playing) is compiled ahead of time on install.
 * Run by `./gradlew :app:generateReleaseBaselineProfile` on a device with Android 9 or later.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = TARGET_PACKAGE, includeInStartupProfile = true) {
        grantAndSeed()
        pressHome()
        startActivityAndWait()
        visitEveryTab()
        scrollTemplatesAndOpenOne()
        makeVideoProjectAndPlay()
    }
}
