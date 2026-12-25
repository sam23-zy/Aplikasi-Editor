package com.frameflow.studio.core.ui.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Opens Android's text-to-speech settings, where an offline voice is added; on a phone without
 * that page, its settings. Says whether either opened.
 */
fun openVoiceSettings(context: Context): Boolean {
    for (action in listOf(TTS_SETTINGS, Settings.ACTION_SETTINGS)) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: ActivityNotFoundException) {
            // The next one, then.
        }
    }
    return false
}

/** The settings page for the phone's speech engine and its voices; not in [Settings], but Android has it. */
private const val TTS_SETTINGS = "com.android.settings.TTS_SETTINGS"
