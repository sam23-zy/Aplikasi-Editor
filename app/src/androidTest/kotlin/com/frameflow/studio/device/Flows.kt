package com.frameflow.studio.device

import android.os.Process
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
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.util.Locale
import kotlin.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.MainActivity
import com.frameflow.studio.core.ui.TestTags
import com.frameflow.studio.navigation.TopLevelDestination
import com.frameflow.studio.feature.autoedit.R as AutoEditR
import com.frameflow.studio.feature.editor.R as EditorR
import com.frameflow.studio.feature.gallery.R as GalleryR

/** The steps several flows share, written once. */
typealias ComposeRule = AndroidComposeTestRule<*, *>

/**
 * The rule every app test drives the app with. Its effects run unconfined, as on a phone, where an
 * effect starts and resumes on the thread that starts or resumes it (the main thread). The rule's
 * default StandardTestDispatcher resumes them on the test thread instead, where media3-ui-compose's
 * Player.listen trips the player's thread check when it removes its listener.
 *
 * The rule runs each test in runTest, which fails a test that runs longer than [testTimeout], even
 * one that finished its work: the rule's own default suits every test but a long one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun appComposeRule(testTimeout: Duration = ComposeUiTestConfig().testTimeout) =
    createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(effectContext = UnconfinedTestDispatcher(), testTimeout = testTimeout))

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

/**
 * Lets [ms] pass for the app and for the screen alike. The app's own work runs on the phone's
 * clock; the screen's frames and effects run on the test's clock, which moves only while the test
 * waits for a still screen or moves it. A test that only sleeps leaves the screen as it was, so a
 * playing preview's time stands still on it, and a player handed over meanwhile is never given its
 * surface. Moving the test's clock by the same [ms] keeps the screen up with the app, as on a phone.
 */
fun ComposeRule.passTime(ms: Long) {
    SystemClock.sleep(ms)
    mainClock.advanceTimeBy(ms)
}

/** This process's last [lines] log lines, logged again under FfDiag, to explain a failure about to be reported. */
fun logThisProcess(reason: String, lines: Int = PROCESS_LOG_LINES) {
    val read = try {
        ProcessBuilder("logcat", "-d", "-v", "time", "--pid", Process.myPid().toString(), "-t", lines.toString(), "*:I")
            .redirectErrorStream(true)
            .start()
            .inputStream
            .bufferedReader()
            .use { it.readLines() }
    } catch (e: Exception) {
        listOf("logcat could not be read: $e")
    }
    Log.w("FfDiag", "$reason: this process's last ${read.size} log lines")
    read.forEach { Log.w("FfDiag", "log | $it") }
}

private const val PROCESS_LOG_LINES = 250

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
        // Media added after the test clips is listed first, so a clip can be further down, even
        // below the screen's edge or, once something is picked, under the tray: a tap lands only on
        // a tile shown whole, so the grid is scrolled until it is.
        onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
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

/** Where the playhead is, in seconds, as the editor shows it. */
fun ComposeRule.playheadSeconds(): Double = editorTimes().first

/**
 * What the editor shows while its preview plays, read at once: where the playhead is, and
 * "paused" when the play button does not say Pause. Shows the screen as it is: let the test's
 * clock move first ([passTime]), or it shows the screen as it was when the clock last moved.
 */
fun ComposeRule.previewWhilePlaying(): String = runWithoutImplicitWait {
    val seconds = editorTimes().first
    val button = onNodeWithTag(TestTags.EDITOR_PLAY).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
    val playing = button?.contains(AppDevice.str(EditorR.string.editor_pause)) == true
    String.format(Locale.ROOT, "%.2f%s", seconds, if (playing) "" else " paused")
}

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
