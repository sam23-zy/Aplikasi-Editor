package com.frameflow.studio.device

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    val compose = appComposeRule()

    @Test
    fun autoEditOfTwoClipsPlaysAndOpensInTheEditor() {
        val media = AppDevice.seedMedia()
        compose.onNode(hasText(AppDevice.str(HomeR.string.home_tool_auto_edit)) and hasClickAction()).performScrollTo().performClick()
        compose.pickInGallery(GalleryR.string.gallery_tab_video, media.clipAId, media.clipBId)

        val edit = hasTestTag(EDIT) and isEnabled()
        compose.waitFor(edit, MAKE_MS)
        // The made edit plays by itself once its preview is ready: a tap before then would race it.
        compose.waitForWhilePlaying(preview(AutoEditR.string.auto_edit_playing), PROJECT_MS)
        // A tap pauses it, and another plays it again.
        compose.tapWhilePlaying(hasTestTag(PREVIEW))
        compose.waitForWhilePlaying(preview(AutoEditR.string.auto_edit_paused))
        compose.tapWhilePlaying(hasTestTag(PREVIEW))
        compose.waitForWhilePlaying(preview(AutoEditR.string.auto_edit_playing))

        compose.tapWhilePlaying(edit)
        compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
    }

    private companion object {
        const val PREVIEW = "auto_edit_preview"
        const val EDIT = "auto_edit_edit"
        const val MAKE_MS = 240_000L

        /** The preview, saying it is playing or paused as [state] does. */
        fun preview(@StringRes state: Int) =
            hasTestTag(PREVIEW) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AppDevice.str(state))
    }
}
