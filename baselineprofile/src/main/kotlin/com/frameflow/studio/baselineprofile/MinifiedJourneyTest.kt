package com.frameflow.studio.baselineprofile

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The minified, shrunk build (the benchmark build, made like release) used as a person would:
 * a missing class or a resource R8 removed shows up here rather than on a phone.
 */
@RunWith(AndroidJUnit4::class)
class MinifiedJourneyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    /**
     * The Baseline Profile plugin gives every run of this module its rules: "baselineprofile" when
     * the profile is made, which this journey is not part of, and "macrobenchmark" otherwise, as
     * when release-checks asks for this class.
     */
    @Before
    fun notWhileTheProfileIsMade() {
        val rules = InstrumentationRegistry.getArguments().getString("androidx.benchmark.enabledRules").orEmpty()
        assumeFalse(rules.contains("baselineprofile", ignoreCase = true))
    }

    @Test
    fun makesAVideoProjectAndPlaysIt() {
        val context = instrumentation.context
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(TARGET_PACKAGE)) { "$TARGET_PACKAGE is not installed" }
        device.grantPermissions(TARGET_PACKAGE)
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        checkNotNull(device.wait(Until.findObject(By.res("home_new_video")), START_MS)) { "Home did not open" }

        val (before, after) = device.makeVideoProjectAndPlay(TARGET_PACKAGE)
        assertNotEquals("The time shown after 2 s of play", before, after)
    }

    private companion object {
        const val START_MS = 15_000L
    }
}
