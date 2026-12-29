package com.frameflow.studio.feature.settings

import android.content.Intent

/** Notifications that are [on] until a test turns them off, as a person does in Android's settings. */
internal class FakeAppNotifications(var on: Boolean = true) : AppNotifications {
    override fun enabled(): Boolean = on

    override fun settingsIntent(): Intent = Intent(ACTION)

    companion object {
        const val ACTION = "test.NOTIFICATION_SETTINGS"
    }
}
