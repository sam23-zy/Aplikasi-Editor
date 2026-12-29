package com.frameflow.studio.device

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.MainActivity
import com.frameflow.studio.navigation.TopLevelDestination
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.autoedit.R as AutoEditR
import com.frameflow.studio.feature.gallery.R as GalleryR

/** The first template, filled with the two test clips: it is made and opens in the editor. */
@RunWith(AndroidJUnit4::class)
class TemplateDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun firstVideoTemplateFilledWithTheClipsOpensInTheEditor() {
        val media = AppDevice.seedMedia()
        compose.openTab(TopLevelDestination.TEMPLATES)
        compose.waitFor(POSTER, GALLERY_MS)
        compose.onAllNodes(POSTER).onFirst().performClick()

        val use = hasText(AppDevice.str(AutoEditR.string.template_use)) and hasClickAction()
        compose.waitFor(use, PROJECT_MS)
        compose.onNode(use).performClick()
        compose.pickInGallery(GalleryR.string.gallery_tab_video, media.clipAId, media.clipBId)

        val edit = hasTestTag("auto_edit_edit") and isEnabled()
        compose.waitFor(edit, MAKE_MS)
        compose.onNode(edit).performClick()
        compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
    }

    private companion object {
        const val MAKE_MS = 180_000L

        /** A poster card; its picture has a tag of its own. */
        val POSTER = SemanticsMatcher("a template poster") {
            val tag = it.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
            tag.startsWith("template_poster_") && !tag.startsWith("template_poster_image_")
        }
    }
}
