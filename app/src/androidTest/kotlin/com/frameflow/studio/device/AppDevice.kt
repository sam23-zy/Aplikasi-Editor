package com.frameflow.studio.device

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource
import org.junit.rules.TestRule

/** The media the tests put in the phone's gallery. */
data class SeededMedia(val clipA: Uri, val clipB: Uri, val photo: Uri) {
    val clipAId: Long get() = ContentUris.parseId(clipA)
    val clipBId: Long get() = ContentUris.parseId(clipB)
    val photoId: Long get() = ContentUris.parseId(photo)
}

/** What every app device test needs: permissions, media in the gallery, and the app's own words. */
object AppDevice {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val target: Context get() = instrumentation.targetContext

    /** Grants what the app asks people for, as they would, so no system dialog stops a test. */
    fun grantPermissions() {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            add(Manifest.permission.RECORD_AUDIO)
        }
        for (permission in permissions) shell("pm grant ${target.packageName} $permission")
    }

    /** A rule that grants the permissions before the activity under test starts. */
    fun permissions(): TestRule = object : ExternalResource() {
        override fun before() = grantPermissions()
    }

    /** Puts the test clips and photo in the gallery, or finds them there from an earlier test. */
    fun seedMedia(): SeededMedia = TestMediaStore.seed(target, instrumentation.context)

    /** The app's own text for [id], as the person sees it. */
    fun str(@StringRes id: Int, vararg args: Any): String = target.getString(id, *args)

    /** Runs [command] as the shell user and returns what it printed. */
    fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
            java.io.FileInputStream(descriptor.fileDescriptor).bufferedReader().readText()
        }
}
