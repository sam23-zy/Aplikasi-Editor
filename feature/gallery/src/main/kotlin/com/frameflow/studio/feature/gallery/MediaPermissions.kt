package com.frameflow.studio.feature.gallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.frameflow.studio.core.model.MediaKind

/** The media permissions the gallery uses on this Android version, and what they allow now. */
internal object MediaPermissions {

    /** Asked for together, so one answer covers photos and videos in every gallery mode. */
    fun toRequest(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** FULL or PARTIAL when the app may read media of [kinds]; null when it may not. */
    fun grantedLevel(context: Context, kinds: Set<MediaKind>): MediaAccessLevel? {
        fun granted(permission: String) =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccessLevel.FULL else null
        }
        val full = kinds.all { kind ->
            when (kind) {
                MediaKind.IMAGE -> granted(Manifest.permission.READ_MEDIA_IMAGES)
                MediaKind.VIDEO -> granted(Manifest.permission.READ_MEDIA_VIDEO)
                MediaKind.AUDIO -> true
            }
        }
        return when {
            full -> MediaAccessLevel.FULL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccessLevel.PARTIAL
            else -> null
        }
    }

    /** False once the system will no longer show the request (denied for good): only Settings can grant it. */
    fun canAskAgain(context: Context): Boolean {
        val activity = context.findActivity() ?: return false
        return toRequest().any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
    }

    fun settingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** The system photo picker's kind filter for [kinds]. */
    fun pickerMediaType(kinds: Set<MediaKind>): PickVisualMedia.VisualMediaType = when {
        MediaKind.VIDEO in kinds && MediaKind.IMAGE in kinds -> PickVisualMedia.ImageAndVideo
        MediaKind.VIDEO in kinds -> PickVisualMedia.VideoOnly
        else -> PickVisualMedia.ImageOnly
    }

    /** How many items the system picker may return: our limit, within the picker's own, and at least 2. */
    fun systemPickerLimit(wanted: Int): Int {
        val pickerMax = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            MediaStore.getPickImagesMaxLimit()
        } else {
            DEFAULT_PICKER_LIMIT
        }
        return minOf(wanted, pickerMax).coerceAtLeast(2)
    }

    /** Keeps read access to a picked item after the app restarts, where the picker allows it. */
    fun keepAccess(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Not every source grants lasting access; the item still works while the app runs.
        }
    }

    private fun Context.findActivity(): Activity? {
        var context: Context? = this
        while (context is ContextWrapper) {
            if (context is Activity) return context
            context = context.baseContext
        }
        return null
    }

    /** The picker's documented default limit, used where the platform cannot tell us. */
    private const val DEFAULT_PICKER_LIMIT = 100
}
