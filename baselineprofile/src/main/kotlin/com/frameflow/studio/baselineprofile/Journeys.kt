package com.frameflow.studio.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * What a person does in the app, as UI Automator sees it: the app's test tags are its views'
 * resource ids. The release-checks job puts the test clips in the phone's gallery first.
 */
const val TARGET_PACKAGE = "com.frameflow.studio"

private const val SCREEN_MS = 5_000L
private const val GALLERY_MS = 15_000L
private const val PROJECT_MS = 30_000L
private const val PLAY_MS = 2_000L

private val TABS = listOf("tab_projects", "tab_ai_studio", "tab_templates", "tab_settings", "tab_home")
private val POSTER: Pattern = Pattern.compile("template_poster_(?!image_).+")

/** Grants what the app asks people for, so no system dialog stops a journey. */
fun MacrobenchmarkScope.grantAndSeed() = device.grantPermissions(packageName)

fun MacrobenchmarkScope.visitEveryTab() {
    for (tab in TABS) {
        device.tap(By.res(tab))
        device.waitForIdle()
    }
}

/** Templates tab: scrolls the posters down and back, opens the first, and comes back. */
fun MacrobenchmarkScope.scrollTemplatesAndOpenOne() {
    device.tap(By.res("tab_templates"))
    val poster = device.waitFor(By.res(POSTER), GALLERY_MS)
    device.findObject(By.scrollable(true))?.let { list ->
        list.setGestureMargin(device.displayWidth / 5)
        list.fling(Direction.DOWN)
        device.waitForIdle()
        list.fling(Direction.UP)
        device.waitForIdle()
    }
    (device.findObject(By.res(POSTER)) ?: poster).click()
    device.waitFor(By.text("Use template"), PROJECT_MS)
    device.pressBack()
    device.waitFor(By.res("tab_home"), SCREEN_MS)
}

fun MacrobenchmarkScope.makeVideoProjectAndPlay() = device.makeVideoProjectAndPlay(packageName)

/**
 * Home › New video › the first test clip › Create › plays 2 s and pauses › Back to Home, from
 * whichever tab is open (the profile's journey comes from Templates).
 * Returns the editor's time line before and after playing.
 */
fun UiDevice.makeVideoProjectAndPlay(packageName: String): Pair<String, String> {
    grantPermissions(packageName)
    tap(By.res("tab_home"))
    tap(By.res("home_new_video"))
    val tile = "gallery_tile_" + mediaStoreId("clip-a.mp4")
    val found = wait(Until.findObject(By.res(tile)), GALLERY_MS)
        ?: findObject(By.scrollable(true))?.let { grid ->
            grid.scrollUntil(Direction.DOWN, Until.findObject(By.res(tile)))
        }
    checkNotNull(found) { "No gallery tile $tile" }.click()
    tap(By.res("gallery_confirm"))
    waitFor(By.res("timeline"), PROJECT_MS)
    val play = waitFor(By.res("editor_play").enabled(true), PROJECT_MS)
    val before = waitFor(By.res("editor_time"), SCREEN_MS).text
    play.click()
    SystemClock.sleep(PLAY_MS)
    waitFor(By.res("editor_play"), SCREEN_MS).click()
    waitForIdle()
    val after = waitFor(By.res("editor_time"), SCREEN_MS).text
    pressBack()
    waitFor(By.res("tab_home"), SCREEN_MS)
    return before to after
}

/** The permissions the app asks for, granted from the shell; ones a level does not have are skipped. */
fun UiDevice.grantPermissions(packageName: String) {
    val permissions = listOf(
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.RECORD_AUDIO",
    )
    for (permission in permissions) executeShellCommand("pm grant $packageName $permission")
}

/** The MediaStore id of the video named [displayName], which the gallery's tile tags carry. */
private fun UiDevice.mediaStoreId(displayName: String): Long {
    val rows = executeShellCommand(
        "content query --uri content://media/external/video/media --projection _id:_display_name",
    )
    val row = rows.lineSequence().firstOrNull { it.contains("_display_name=$displayName") }
    return checkNotNull(row?.let { Regex("_id=(\\d+)").find(it)?.groupValues?.get(1)?.toLong() }) {
        "$displayName is not in the gallery: $rows"
    }
}

private fun UiDevice.tap(selector: BySelector) = waitFor(selector, SCREEN_MS).click()

private fun UiDevice.waitFor(selector: BySelector, timeoutMs: Long): UiObject2 =
    checkNotNull(wait(Until.findObject(selector), timeoutMs)) { "Nothing matched $selector in $timeoutMs ms" }
