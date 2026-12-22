package com.frameflow.studio.feature.export

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.feature.export.di.ExportControllerModule
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@UninstallModules(ExportControllerModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
class ExportServiceTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    private val fake = FakeExportController()

    @BindValue
    @JvmField
    val controller: ExportController = fake

    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val launcher by lazy { ComponentName(context, "com.frameflow.studio.MainActivity") }
    private val job = ExportJob.Video("p1", "Trip", VideoExportSettings(ResolutionPreset.P1080, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, 192))

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val packages = shadowOf(context.packageManager)
        packages.addActivityIfNotPresent(launcher)
        packages.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @Test
    fun runningStateIsForegroundWithProgress() {
        fake.state.value = ExportState.Running(job, 40)

        val service = startService()

        val shown = shadowOf(service).lastForegroundNotification
        assertEquals("Trip", shown.title)
        assertEquals(40, shown.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(100, shown.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals("Exporting · 40%", shown.text)
        assertEquals("Cancel", shown.actions.single().title.toString())
        assertEquals("export", shown.channelId)
        assertEquals(launcher, shadowOf(shown.contentIntent).savedIntent.component, "tapping it opens the app")
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, service.foregroundServiceType)

        fake.state.value = ExportState.Running(job, 41)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals(40, shownProgress(service), "at most one update a second")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals(41, shownProgress(service))
    }

    @Test
    fun doneStopsAndPostsSaved() {
        fake.state.value = ExportState.Running(job, 90)
        val service = startService()

        fake.state.value = ExportState.Done(job, "content://saved/1", "Movies/FRAMEFLOW", "video/mp4")
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(shadowOf(service).isForegroundStopped)
        assertEquals(1, shadowOf(service).stopSelfId)
        val posted = notifications.allNotifications.single()
        assertEquals("Trip", posted.title)
        assertEquals("Saved to Movies/FRAMEFLOW", posted.text)
        assertEquals(launcher, shadowOf(posted.contentIntent).savedIntent.component)
    }

    @Test
    fun failureStopsAndPostsTheReason() {
        fake.state.value = ExportState.Running(job, 20)
        val service = startService()

        fake.state.value = ExportState.Failed(job, ExportFailure.Reason.NO_SPACE)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(shadowOf(service).isForegroundStopped)
        val posted = notifications.allNotifications.single()
        assertEquals("Trip", posted.title)
        assertEquals("Export failed. There isn't enough free space.", posted.text)
    }

    @Test
    fun cancelActionCancels() {
        fake.state.value = ExportState.Running(job, 40)
        val service = startService()
        val cancel = shadowOf(service).lastForegroundNotification.actions.single().actionIntent
        assertTrue(shadowOf(cancel).isServiceIntent)

        service.onStartCommand(shadowOf(cancel).savedIntent, 0, 2)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(1, fake.cancels)
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(notifications.allNotifications.isEmpty(), "a cancelled export leaves no notification")
    }

    @Test
    fun androidFourteenUsesDataSyncAndLaterVersionsMediaProcessing() {
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, ExportService.foregroundType(34))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, ExportService.foregroundType(35))
    }

    private fun startService(): ExportService =
        Robolectric.buildService(ExportService::class.java, Intent(context, ExportService::class.java)).create().startCommand(0, 1).get()

    private fun shownProgress(service: ExportService): Int =
        notifications.getNotification(shadowOf(service).lastForegroundNotificationId).extras.getInt(Notification.EXTRA_PROGRESS)

    private val Notification.title: String get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.text: String get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
}
