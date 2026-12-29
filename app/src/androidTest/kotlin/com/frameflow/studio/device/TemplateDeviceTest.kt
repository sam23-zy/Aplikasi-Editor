package com.frameflow.studio.device

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The first template, filled with the two test clips: it is made and opens in the editor. */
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
    }
}
