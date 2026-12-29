package com.frameflow.studio.device

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertTrue
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.MainActivity
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.navigation.TopLevelDestination
import com.frameflow.studio.feature.autoedit.R as AutoEditR
import com.frameflow.studio.feature.gallery.R as GalleryR

/** The steps several flows share, written once. */
typealias ComposeRule = AndroidComposeTestRule<*, *>

/**
 * The rule every app test drives the app with. Its effects run unconfined, as on a phone, where an
 * effect starts and resumes on the thread that starts or resumes it (the main thread). The rule's
 * default StandardTestDispatcher resumes them on the test thread instead, where media3-ui-compose's
 * Player.listen trips the player's thread check when it removes its listener.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun appComposeRule() = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(effectContext = UnconfinedTestDispatcher()))

/** How long a screen may take to appear after a tap. */
const val SCREEN_MS = 5_000L

/** How long the gallery may take to list the phone's media. */
const val GALLERY_MS = 15_000L

/** How long picked media may take to become a project in the editor. */
const val PROJECT_MS = 30_000L

const val TIMELINE = "timeline"

fun ComposeRule.waitFor(matcher: SemanticsMatcher, timeoutMs: Long = SCREEN_MS) =
    waitUntil(timeoutMs) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

fun ComposeRule.waitGone(matcher: SemanticsMatcher, timeoutMs: Long = SCREEN_MS) =
    waitUntil(timeoutMs) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

/**
 * [waitFor] while a preview plays. The screen redraws on every tick of the player, so it is never
 * still, and the usual look, which waits for a still screen first, would wait until the playing ends.
 */
fun ComposeRule.waitForWhilePlaying(matcher: SemanticsMatcher, timeoutMs: Long = SCREEN_MS) =
    waitUntil(timeoutMs) { runWithoutImplicitWait { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() } }

/** Taps what [matcher] finds at once, while a preview plays (see [waitForWhilePlaying]). */
fun ComposeRule.tapWhilePlaying(matcher: SemanticsMatcher) {
    runWithoutImplicitWait { onNode(matcher).performClick() }
}

/** A screen title, as the top bar marks it. */
fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

fun tagStartsWith(prefix: String): SemanticsMatcher =
    SemanticsMatcher("test tag starts with $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }

/** The system Back, as a person presses it. */
fun ComposeRule.back() {
    UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
    waitForIdle()
}

fun ComposeRule.openTab(tab: TopLevelDestination) {
    onNodeWithTag(TestTags.tab(tab.name)).performClick()
    waitForIdle()
}

/**
 * In the open gallery: shows the tab titled [tab], then picks [ids] in order, checking that each
 * shows its number in the order, and confirms.
 */
fun ComposeRule.pickInGallery(@StringRes tab: Int, vararg ids: Long) {
    val tabButton = hasText(AppDevice.str(tab)) and hasClickAction()
    waitFor(tabButton)
    onNode(tabButton).performClick()
    waitFor(tagStartsWith("gallery_tile_"), GALLERY_MS)
    ids.forEachIndexed { index, id ->
        val tag = TestTags.galleryTile(id)
        // Media added after the test clips is listed first, so a clip can be further down.
        if (onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
        }
        onNodeWithTag(tag).performClick()
        onNodeWithTag(tag).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, AppDevice.str(GalleryR.string.gallery_cd_selected, index + 1)),
        )
    }
    onNodeWithTag(TestTags.GALLERY_CONFIRM).performClick()
}

/** Home › New video › Video tab › clip A, clip B › Create, then waits for the editor's timeline. */
fun ComposeRule.newVideoProject(media: SeededMedia) {
    onNodeWithTag(TestTags.HOME_NEW_VIDEO).performClick()
    pickInGallery(GalleryR.string.gallery_tab_video, media.clipAId, media.clipBId)
    waitFor(hasTestTag(TIMELINE), PROJECT_MS)
}

/** How long a template may take to be made from the picked clips. */
const val TEMPLATE_MS = 180_000L

/** A template poster card; its picture has a tag of its own. */
val TEMPLATE_POSTER = SemanticsMatcher("a template poster") {
    val tag = it.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
    tag.startsWith("template_poster_") && !tag.startsWith("template_poster_image_")
}

/** Opens the Templates tab and waits for its posters. */
fun ComposeRule.openTemplates() {
    openTab(TopLevelDestination.TEMPLATES)
    waitFor(TEMPLATE_POSTER, GALLERY_MS)
}

/** On the Templates tab: the first poster › Use › clip A, clip B › Edit, then waits for the editor's timeline. */
fun ComposeRule.firstTemplateIntoEditor(media: SeededMedia) {
    onAllNodes(TEMPLATE_POSTER).onFirst().performClick()
    val use = hasText(AppDevice.str(AutoEditR.string.template_use)) and hasClickAction()
    waitFor(use, PROJECT_MS)
    onNode(use).performClick()
    pickInGallery(GalleryR.string.gallery_tab_video, media.clipAId, media.clipBId)

    val edit = hasTestTag("auto_edit_edit") and isEnabled()
    waitFor(edit, TEMPLATE_MS)
    onNode(edit).performClick()
    waitFor(hasTestTag(TIMELINE), PROJECT_MS)
}

/** Home › New photo › Photo tab › the photo › confirm, then waits for the photo on its canvas. */
fun ComposeRule.newPhotoProject(media: SeededMedia) {
    onNodeWithTag(TestTags.HOME_NEW_PHOTO).performClick()
    pickInGallery(GalleryR.string.gallery_tab_photo, media.photoId)
    waitFor(hasTestTag(TestTags.PHOTO_CANVAS), PROJECT_MS)
}

/** The main lane's clips the timeline shows. */
fun ComposeRule.timelineClipCount(): Int = onAllNodes(tagStartsWith("timeline_clip_")).fetchSemanticsNodes().size

/** Waits until the preview can play: its length is known and the play button is on. */
fun ComposeRule.waitForPreview() {
    waitFor(hasTestTag(TestTags.EDITOR_PLAY) and isEnabled(), PROJECT_MS)
    waitUntil(PROJECT_MS) { editorTimes().second > 0.0 }
}

/** The editor's preview stage, the box its picture is drawn in. */
const val PREVIEW_STAGE = "preview_stage"

/** How long the stage may take to show its first picture once the preview can play. */
const val STAGE_MS = 10_000L

/**
 * Waits until the editor's stage shows a picture: most points around its middle are not black on
 * the screen. The picture is drawn on a surface the semantics cannot see, so only the screen shows it.
 */
fun ComposeRule.waitForStagePicture(timeoutMs: Long = STAGE_MS) {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    var share = stagePictureShare()
    while (share < STAGE_PICTURE_SHARE && SystemClock.elapsedRealtime() < deadline) {
        SystemClock.sleep(STAGE_POLL_MS)
        share = stagePictureShare()
    }
    Log.w("FfDiag", "stage picture: $share of its middle is not black")
    assertTrue("The editor's stage stayed black: $share of its middle shows a picture", share >= STAGE_PICTURE_SHARE)
}

/** How much of the stage's middle (the central fifth across, tenth down) is not black on the screen, 0 to 1. */
private fun ComposeRule.stagePictureShare(): Double {
    val bounds = runWithoutImplicitWait { onNodeWithTag(PREVIEW_STAGE).fetchSemanticsNode().boundsInWindow }
    val screen = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()) { "No screenshot" }
    // Newer Androids give a hardware bitmap, whose pixels cannot be read.
    val shot = screen.copy(Bitmap.Config.ARGB_8888, false)
    screen.recycle()
    try {
        var lit = 0
        var seen = 0
        for (i in 0 until STAGE_GRID) for (j in 0 until STAGE_GRID) {
            val x = (bounds.left + bounds.width * (0.4f + 0.2f * i / (STAGE_GRID - 1))).toInt()
            val y = (bounds.top + bounds.height * (0.45f + 0.1f * j / (STAGE_GRID - 1))).toInt()
            if (x !in 0 until shot.width || y !in 0 until shot.height) continue
            seen++
            val colour = shot.getPixel(x, y)
            if (maxOf(Color.red(colour), Color.green(colour), Color.blue(colour)) > BLACK_LEVEL) lit++
        }
        return if (seen == 0) 0.0 else lit.toDouble() / seen
    } finally {
        shot.recycle()
    }
}

private const val STAGE_PICTURE_SHARE = 0.6
private const val STAGE_POLL_MS = 250L
private const val STAGE_GRID = 5
private const val BLACK_LEVEL = 40

/** Where the playhead is, in seconds, as the editor shows it. */
fun ComposeRule.playheadSeconds(): Double = editorTimes().first

/** The editor's time line, "mm:ss:ff / mm:ss:ff", as the playhead and the length in seconds. */
private fun ComposeRule.editorTimes(): Pair<Double, Double> {
    val text = onNodeWithTag(TestTags.EDITOR_TIME).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
    val (position, length) = text.split(" / ")
    return timecodeSeconds(position) to timecodeSeconds(length)
}

/** `mm:ss:ff` or `h:mm:ss:ff`, in seconds; a new project has the app's default frame rate. */
fun timecodeSeconds(timecode: String, fps: Int = AppSettings().defaultFrameRate): Double {
    val parts = timecode.trim().split(':').map(String::toInt)
    val (hours, minutes, seconds, frames) = if (parts.size == 4) parts else listOf(0) + parts
    return hours * 3600.0 + minutes * 60 + seconds + frames.toDouble() / fps
}
