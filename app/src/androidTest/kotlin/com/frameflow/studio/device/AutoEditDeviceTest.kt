package com.frameflow.studio.device

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.autoedit.R as AutoEditR
import com.frameflow.studio.feature.gallery.R as GalleryR
import com.frameflow.studio.feature.home.R as HomeR

/** Auto Edit of the two test clips: it is made, plays, and opens in the editor. */
@RunWith(AndroidJUnit4::class)
class AutoEditDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun autoEditOfTwoClipsPlaysAndOpensInTheEditor() {
        val media = AppDevice.seedMedia()
        compose.onNode(hasText(AppDevice.str(HomeR.string.home_tool_auto_edit)) and hasClickAction()).performScrollTo().performClick()
        compose.pickInGallery(GalleryR.string.gallery_tab_video, media.clipAId, media.clipBId)

        val edit = hasTestTag(EDIT) and isEnabled()
        compose.waitFor(edit, MAKE_MS)
        compose.onNodeWithTag(PREVIEW).performClick()
        compose.waitFor(
            hasTestTag(PREVIEW) and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AppDevice.str(AutoEditR.string.auto_edit_playing)),
        )
        SystemClock.sleep(PLAY_MS)

        compose.onNode(edit).performClick()
        compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
    }

    private companion object {
        const val PREVIEW = "auto_edit_preview"
        const val EDIT = "auto_edit_edit"
        const val MAKE_MS = 240_000L
        const val PLAY_MS = 2_000L
    }
}
