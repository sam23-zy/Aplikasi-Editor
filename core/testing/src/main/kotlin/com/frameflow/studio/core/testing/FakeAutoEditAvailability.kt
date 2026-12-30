package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** The AIs a test makes available through [state]: none until it says otherwise. */
class FakeAutoEditAvailability(
    initial: AutoEditEngines = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE),
) : AutoEditAvailability {
    val state = MutableStateFlow(initial)

    override val engines: Flow<AutoEditEngines> = state
}
