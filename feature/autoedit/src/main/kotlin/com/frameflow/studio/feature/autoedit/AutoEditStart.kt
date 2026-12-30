package com.frameflow.studio.feature.autoedit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.designsystem.component.FfBottomSheet

/**
 * The gate before Auto Edit's gallery (design §4.1): nothing while the AIs are being found; once
 * one can make the edit (Gemini with the person's key, or Gemini Nano, ready or still to
 * download), the gallery through [onPick], once; else "Auto Edit needs AI" in a sheet, whose
 * Connect Gemini goes to [onConnectGemini] and whose Close, Back or a tap outside to [onClose].
 */
@Composable
internal fun AutoEditStart(engines: AutoEditEngines?, onPick: () -> Unit, onConnectGemini: () -> Unit, onClose: () -> Unit) {
    // Held in a dialog window, the gate dims nothing itself: Home or AI Studio stays as it is while
    // the AIs are found and on the way to the gallery, and the sheet's scrim is the only dim, as
    // for every other sheet.
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0f) }
    val pick by rememberUpdatedState(onPick)
    var picked by rememberSaveable { mutableStateOf(false) }
    when {
        engines == null -> Unit
        engines.any -> if (!picked) {
            LaunchedEffect(Unit) {
                picked = true
                pick()
            }
        }
        else -> FfBottomSheet(onDismiss = onClose) {
            NeedsAiContent(onConnectGemini = onConnectGemini, onClose = onClose)
        }
    }
}
