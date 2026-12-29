package com.frameflow.studio.device

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The first template, filled with the two test clips: it is made and opens in the editor, showing its picture. */
@RunWith(AndroidJUnit4::class)
class TemplateDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = appComposeRule()

    @Test
    fun firstVideoTemplateFilledWithTheClipsOpensInTheEditor() {
        val media = AppDevice.seedMedia()
        compose.openTemplates()
        compose.firstTemplateIntoEditor(media)
        // A template's preview has layers (its title, transitions): paused, it still shows its first frame.
        compose.waitForPreview()
        compose.waitForStagePicture()
    }
}
