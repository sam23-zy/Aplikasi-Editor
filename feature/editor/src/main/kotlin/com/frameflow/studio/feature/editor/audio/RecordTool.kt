package com.frameflow.studio.feature.editor.audio

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * The Record panel with the microphone permission: the first Record asks for it and starts once it
 * is allowed; refused, the panel explains and asks again, or sends the person to Settings once
 * Android no longer asks.
 */
@Composable
internal fun RecordTool(
    recording: RecordingUi?,
    canReduceNoise: Boolean,
    onStart: (reduceNoise: Boolean) -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.mayRecord()) }
    // Whether this panel has asked yet, and whether Android has stopped showing the request.
    var asked by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    // The noise choice of a Record waiting for the answer; it starts once the microphone is allowed.
    var waiting by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val currentOnStart by rememberUpdatedState(onStart)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        blocked = !allowed && !context.canAskForMicrophone()
        val reduceNoise = waiting
        waiting = null
        if (allowed && reduceNoise != null) currentOnStart(reduceNoise)
    }
    LifecycleResumeEffect(Unit) {
        // It may have been allowed, or taken away, in Settings meanwhile.
        granted = context.mayRecord()
        onPauseOrDispose { }
    }
    val access = when {
        granted -> MicAccess.ALLOWED
        !asked -> MicAccess.NOT_ASKED
        blocked -> MicAccess.BLOCKED
        else -> MicAccess.REFUSED
    }
    RecordPanel(
        recording = recording,
        canReduceNoise = canReduceNoise,
        microphone = access,
        onRecord = { reduceNoise ->
            if (context.mayRecord()) {
                onStart(reduceNoise)
            } else {
                asked = true
                waiting = reduceNoise
                request.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onAllowMicrophone = {
            asked = true
            request.launch(Manifest.permission.RECORD_AUDIO)
        },
        onOpenSettings = {
            val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            try {
                context.startActivity(settings)
            } catch (_: ActivityNotFoundException) {
                // No settings screen to open; the explanation stays.
            }
        },
        onStop = onStop,
        onCancel = onCancel,
        onDone = onDone,
        modifier = modifier,
    )
}

private fun Context.mayRecord(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** False once Android no longer shows the request (refused for good): only Settings can allow it. */
private fun Context.canAskForMicrophone(): Boolean {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return ActivityCompat.shouldShowRequestPermissionRationale(context, Manifest.permission.RECORD_AUDIO)
        context = context.baseContext
    }
    return false
}
