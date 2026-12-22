package com.frameflow.studio.feature.gallery.music

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** The permission that lets the music picker list the device's sounds on this Android version. */
internal object AudioPermissions {

    fun toRequest(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, toRequest()) == PackageManager.PERMISSION_GRANTED

    /** False once the system will no longer show the request (denied for good): only Settings can grant it. */
    fun canAskAgain(context: Context): Boolean {
        val activity = context.findActivity() ?: return false
        return ActivityCompat.shouldShowRequestPermissionRationale(activity, toRequest())
    }

    private fun Context.findActivity(): Activity? {
        var context: Context? = this
        while (context is ContextWrapper) {
            if (context is Activity) return context
            context = context.baseContext
        }
        return null
    }
}
