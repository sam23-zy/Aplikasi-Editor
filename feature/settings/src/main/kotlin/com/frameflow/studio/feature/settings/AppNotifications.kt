package com.frameflow.studio.feature.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Whether this app may show notifications, which exports need for their progress, and where that is changed. */
interface AppNotifications {
    fun enabled(): Boolean

    /** Android's page for this app's notifications. */
    fun settingsIntent(): Intent
}

/** The system's answer, which also counts the Android 13 permission; it changes only in Android's settings. */
class AndroidAppNotifications @Inject constructor(@param:ApplicationContext private val context: Context) : AppNotifications {
    override fun enabled(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    override fun settingsIntent(): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationsModule {
    @Binds
    abstract fun appNotifications(impl: AndroidAppNotifications): AppNotifications
}
