package com.frameflow.studio.feature.export

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.frameflow.studio.core.media.export.ExportFailure

/** The export's notifications, on the quiet "export" channel: the progress while it runs, then the result. */
internal class ExportNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.export_channel))
                .build(),
        )
    }

    /** The job's title, "Exporting · 40%" with a bar, and Cancel. Without a job, only the title of the channel. */
    fun progress(job: ExportJob?, percent: Int): Notification = builder(job)
        .setContentText(context.getString(R.string.export_notification_progress, percent))
        .setProgress(MAX_PERCENT, percent, false)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(0, context.getString(R.string.export_notification_cancel), cancel())
        .build()

    fun showProgress(state: ExportState.Running) = post(PROGRESS_ID, progress(state.job, state.percent))

    fun showSaved(state: ExportState.Done) = post(
        RESULT_ID,
        builder(state.job).setContentText(context.getString(R.string.export_notification_saved, state.folder)).setAutoCancel(true).build(),
    )

    fun showFailed(state: ExportState.Failed) {
        val text = context.getString(R.string.export_notification_failed, context.getString(state.reason.text))
        post(RESULT_ID, builder(state.job).setContentText(text).setAutoCancel(true).build())
    }

    private fun builder(job: ExportJob?) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_export_notification)
        .setContentTitle(job?.title ?: context.getString(R.string.export_channel))
        .setContentIntent(openApp())

    /** Without the permission (Android 13 and later) nothing is shown, and the export runs all the same. */
    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.notify(id, notification)
    }

    /** Brings the app forward where the person left it, as its launcher icon does. */
    private fun openApp(): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun cancel(): PendingIntent = PendingIntent.getService(
        context,
        0,
        Intent(context, ExportService::class.java).setAction(ExportService.ACTION_CANCEL),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "export"
        const val PROGRESS_ID = 1
        const val RESULT_ID = 2
        private const val MAX_PERCENT = 100
    }
}

/** What a failed export says went wrong, as a sentence. */
@get:StringRes
internal val ExportFailure.Reason.text: Int
    get() = when (this) {
        ExportFailure.Reason.NO_SPACE -> R.string.export_failed_no_space
        ExportFailure.Reason.MEDIA_MISSING -> R.string.export_failed_media_missing
        ExportFailure.Reason.ENCODER -> R.string.export_failed_encoder
        ExportFailure.Reason.UNKNOWN -> R.string.export_failed_unknown
    }
