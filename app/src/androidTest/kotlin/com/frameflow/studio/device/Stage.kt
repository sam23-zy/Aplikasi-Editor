package com.frameflow.studio.device

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.ui.TestTags
import org.junit.Assert.assertTrue
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The editor's preview stage, the box its picture is drawn in. */
const val PREVIEW_STAGE = "preview_stage"

/** How long the stage may take to show its first picture once the preview can play. */
const val STAGE_MS = 10_000L

/**
 * Waits until the editor's stage shows a picture: most points around its middle are not black on
 * the screen. The picture is drawn on a surface the semantics cannot see, so only the screen shows
 * it. Time passes for the screen too while it waits ([passTime]), as on a phone: a player handed
 * over meanwhile is given its surface. The log line, and the message when it stays black, also say
 * what the player's surface itself holds, read with PixelCopy, so a picture drawn but not shown is
 * told apart from no picture at all, and what the stage and the play button say. A stage that
 * stays black also has every thread's stack logged ([logThreads]): the player's threads at work or
 * waiting.
 */
fun ComposeRule.waitForStagePicture(timeoutMs: Long = STAGE_MS) {
    val started = SystemClock.elapsedRealtime()
    val deadline = started + timeoutMs
    var shot = stageShot()
    while (shot.share < STAGE_PICTURE_SHARE && SystemClock.elapsedRealtime() < deadline) {
        passTime(STAGE_POLL_MS)
        shot = stageShot()
    }
    val report = "${surfaceReport()}; ${stageWords()}"
    val waited = SystemClock.elapsedRealtime() - started
    Log.w("FfDiag", "stage picture after $waited ms: ${shot.share} of its middle is not black, screen ${shot.grid}; $report")
    if (shot.share < STAGE_PICTURE_SHARE) logThreads("The editor's stage stayed black")
    assertTrue("The editor's stage stayed black: ${shot.share} of its middle shows a picture; $report", shot.share >= STAGE_PICTURE_SHARE)
}

/**
 * The whole screen, in a bitmap whose pixels can be read. The system now and then gives no
 * screenshot, so it is asked a few times; null when it never gives one.
 */
fun screenshot(): Bitmap? {
    repeat(SCREENSHOT_TRIES) {
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        if (screen != null) {
            // Newer Androids give a hardware bitmap, whose pixels cannot be read.
            return screen.copy(Bitmap.Config.ARGB_8888, false).also { screen.recycle() }
        }
        SystemClock.sleep(SCREENSHOT_RETRY_MS)
    }
    return null
}

/** How much of the stage's middle is not black on the screen, and a few of its colours. */
private class StageShot(val share: Double, val grid: String)

private fun ComposeRule.stageShot(): StageShot {
    val bounds = runWithoutImplicitWait { onNodeWithTag(PREVIEW_STAGE).fetchSemanticsNode().boundsInWindow }
    val shot = screenshot() ?: return StageShot(0.0, "no screenshot")
    try {
        val stage = Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
        return StageShot(litShare(shot, stage), colourGrid(shot, stage))
    } finally {
        shot.recycle()
    }
}

/**
 * The player's surface on the screen: where its view is, and what the surface holds, copied
 * straight from it. Read only to explain a black stage.
 */
private fun ComposeRule.surfaceReport(): String {
    var found: SurfaceView? = null
    var where = "no surface view"
    val decor = activity.window.decorView
    runOnUiThread {
        val view = decor.firstSurfaceView() ?: return@runOnUiThread
        val place = IntArray(2).also(view::getLocationOnScreen)
        where = "surface view ${view.width}x${view.height} at ${place[0]},${place[1]}, shown ${view.isShown}"
        found = view
    }
    val view = found ?: return where
    val surface = view.holder.surface
    if (view.width == 0 || view.height == 0 || surface == null || !surface.isValid) return "$where, no surface to read"
    val copy = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
        val result = pixelCopy(view, copy)
        if (result != PixelCopy.SUCCESS) return "$where, PixelCopy result $result"
        val all = Rect(0, 0, copy.width, copy.height)
        return "$where, its surface's middle ${litShare(copy, all)} lit, surface ${colourGrid(copy, all)}"
    } finally {
        copy.recycle()
    }
}

/** What the stage says in words (a message over the picture, if any) and what the play button says. */
private fun ComposeRule.stageWords(): String = runWithoutImplicitWait {
    val words = onAllNodes(hasAnyAncestor(hasTestTag(PREVIEW_STAGE)), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    val play = onAllNodes(hasTestTag(TestTags.EDITOR_PLAY)).fetchSemanticsNodes().firstOrNull()?.config
    val button = when (play) {
        null -> "no play button"
        else -> "play button '${play.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()}'" +
            if (SemanticsProperties.Disabled in play) ", disabled" else ", enabled"
    }
    "stage words ${if (words.isEmpty()) "none" else words.joinToString(" | ")}, $button"
}

private fun View.firstSurfaceView(): SurfaceView? = when (this) {
    is SurfaceView -> this
    is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).firstSurfaceView() }
    else -> null
}

/** Copies what [view]'s surface holds into [into]; the PixelCopy result. */
private fun pixelCopy(view: SurfaceView, into: Bitmap): Int {
    val thread = HandlerThread("stage-copy").apply { start() }
    try {
        val done = CountDownLatch(1)
        var result = PixelCopy.ERROR_UNKNOWN
        PixelCopy.request(view, into, { code -> result = code; done.countDown() }, Handler(thread.looper))
        return if (done.await(PIXEL_COPY_MS, TimeUnit.MILLISECONDS)) result else PixelCopy.ERROR_TIMEOUT
    } finally {
        thread.quitSafely()
    }
}

/** How much of [area]'s middle (the central fifth across, tenth down) in [bitmap] is not black, 0 to 1. */
private fun litShare(bitmap: Bitmap, area: Rect): Double {
    var lit = 0
    var seen = 0
    for (i in 0 until STAGE_GRID) for (j in 0 until STAGE_GRID) {
        val x = (area.left + area.width() * (0.4f + 0.2f * i / (STAGE_GRID - 1))).toInt()
        val y = (area.top + area.height() * (0.45f + 0.1f * j / (STAGE_GRID - 1))).toInt()
        if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) continue
        seen++
        val colour = bitmap.getPixel(x, y)
        if (maxOf(Color.red(colour), Color.green(colour), Color.blue(colour)) > BLACK_LEVEL) lit++
    }
    return if (seen == 0) 0.0 else lit.toDouble() / seen
}

/** A few of [area]'s colours in [bitmap], row by row: "#000000 #1a2b3c … / …". */
private fun colourGrid(bitmap: Bitmap, area: Rect): String =
    (0 until GRID_ROWS).joinToString(" / ") { row ->
        (0 until GRID_COLUMNS).joinToString(" ") { column ->
            val x = (area.left + area.width() * (column + 0.5f) / GRID_COLUMNS).toInt().coerceIn(0, bitmap.width - 1)
            val y = (area.top + area.height() * (row + 0.5f) / GRID_ROWS).toInt().coerceIn(0, bitmap.height - 1)
            "#%06x".format(Locale.ROOT, bitmap.getPixel(x, y) and 0xFFFFFF)
        }
    }

private const val STAGE_PICTURE_SHARE = 0.6
private const val STAGE_POLL_MS = 250L
private const val STAGE_GRID = 5
private const val BLACK_LEVEL = 40
private const val GRID_COLUMNS = 4
private const val GRID_ROWS = 3
private const val SCREENSHOT_TRIES = 5
private const val SCREENSHOT_RETRY_MS = 200L
private const val PIXEL_COPY_MS = 5_000L
