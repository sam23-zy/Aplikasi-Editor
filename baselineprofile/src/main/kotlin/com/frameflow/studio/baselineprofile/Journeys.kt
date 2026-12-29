package com.frameflow.studio.baselineprofile

import android.os.SystemClock
import android.util.Log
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
private const val JOURNEY_TAG = "FfJourney"
private const val SHOWN_ITEMS = 40
private const val EXIT_CHARS = 700
private const val LOG_LINES = 400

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

/**
 * Templates tab: scrolls the posters down and back, opens the first, and comes back. The list is
 * the one holding the posters: the tabs cross-fade, so the tab being left (Home, with its own
 * scrolling column and tools row) is still on screen for a moment, and a list of its goes away
 * under the journey's finger.
 */
fun MacrobenchmarkScope.scrollTemplatesAndOpenOne() {
    device.tap(By.res("tab_templates"))
    val poster = device.waitFor(By.res(POSTER), GALLERY_MS)
    device.findObject(By.scrollable(true).hasDescendant(By.res(POSTER)))?.let { list ->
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
    checkNotNull(wait(Until.findObject(selector), timeoutMs)) { "Nothing matched $selector in $timeoutMs ms; ${whatIsShown()}" }

/**
 * What the phone shows when a journey finds nothing, in short for the failure and at length in the
 * log (tag FfJourney): the app in front and the focused window, whether the app's process lives,
 * the ids and words on the app's screen, how its last process ended as the system recorded it, when
 * Play services was last updated, and the phone's last log lines.
 */
private fun UiDevice.whatIsShown(): String {
    val shown = runCatching {
        findObjects(By.pkg(TARGET_PACKAGE))
            .mapNotNull { node -> node.resourceName ?: node.text?.takeIf(String::isNotBlank) }
            .distinct()
            .take(SHOWN_ITEMS)
            .joinToString()
    }.getOrElse { "unreadable: $it" }
    val facts = listOf(
        "in front: $currentPackageName",
        "focus: ${shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus" in it }?.trim()}",
        "app process: ${shell("pidof $TARGET_PACKAGE").trim().ifEmpty { "none" }}",
        "on its screen: ${shown.ifEmpty { "nothing" }}",
        "its last end: ${lastExit()}",
        "Play services: " + shell("dumpsys package com.google.android.gms").lineSequence().map(String::trim)
            .filter { it.startsWith("versionName=") || it.startsWith("lastUpdateTime=") }.distinct().joinToString(),
    )
    facts.forEach { Log.w(JOURNEY_TAG, it) }
    shell("logcat -d -v time -t $LOG_LINES ActivityManager:I Zygote:I FfEngines:I FfPreview:I *:W")
        .lineSequence()
        .forEach { Log.w(JOURNEY_TAG, "log | $it") }
    return facts.joinToString("; ")
}

/** The newest record of how the app's process ended, on one line. */
private fun UiDevice.lastExit(): String {
    val record = shell("dumpsys activity exit-info $TARGET_PACKAGE").split(Regex("ApplicationExitInfo #\\d+:")).getOrNull(1)
        ?: return "none recorded"
    return record.split(Regex("\\s+")).filter(String::isNotEmpty).joinToString(" ").take(EXIT_CHARS)
}

private fun UiDevice.shell(command: String): String = runCatching { executeShellCommand(command) }.getOrElse { "($command: $it)" }
