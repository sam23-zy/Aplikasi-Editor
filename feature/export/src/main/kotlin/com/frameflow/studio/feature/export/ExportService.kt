package com.frameflow.studio.feature.export

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the app running while an export renders, so it carries on when the person leaves the app.
 * Its notification shows the progress, at most once a second, with Cancel. When the export ends
 * the service stops, and says whether the file was saved or why it was not.
 */
@AndroidEntryPoint
class ExportService : Service() {
    @Inject
    lateinit var exports: ExportController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: ExportNotifications
    private var watching: Job? = null
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        notifications = ExportNotifications(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_CANCEL) {
            exports.cancel()
            if (watching == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        // Android wants the notification as soon as the service has been started for an export.
        val running = exports.state.value as? ExportState.Running
        val notification = notifications.progress(running?.job, running?.percent ?: 0)
        // Not ServiceCompat: on Android 14 and later it drops the types it does not know, mediaProcessing among them.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ExportNotifications.PROGRESS_ID, notification, foregroundType(Build.VERSION.SDK_INT))
        } else {
            startForeground(ExportNotifications.PROGRESS_ID, notification)
        }
        if (watching == null) watching = scope.launch { watch() }
        return START_NOT_STICKY
    }

    /** Android 15 and later stop a long export after their time limit for it: the service stops, as it must. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun watch() {
        var postedAt = Long.MIN_VALUE / 2
        exports.state.collectLatest { state ->
            if (state is ExportState.Running) {
                // A newer percent cancels this wait and takes its place.
                val wait = postedAt + UPDATE_INTERVAL_MS - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                notifications.showProgress(state)
                postedAt = SystemClock.elapsedRealtime()
            } else {
                end(state)
            }
        }
    }

    private fun end(state: ExportState) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        when (state) {
            is ExportState.Done -> notifications.showSaved(state)
            is ExportState.Failed -> notifications.showFailed(state)
            // Cancelled, or put away: nothing to tell.
            else -> Unit
        }
        // Unless another export has started the service since.
        stopSelf(lastStartId)
    }

    companion object {
        const val ACTION_CANCEL = "com.frameflow.studio.export.CANCEL"
        private const val UPDATE_INTERVAL_MS = 1_000L

        /**
         * `dataSync` up to Android 14; `mediaProcessing`, made for this, from Android 15. Called with
         * the device's version, on Android 10 and later only, so a newer type never reaches an older one.
         */
        @SuppressLint("InlinedApi")
        fun foregroundType(sdk: Int): Int = if (sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
    }
}
