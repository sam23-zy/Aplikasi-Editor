package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * The AIs a test makes available through [state]: none until it says otherwise. A null [state] is
 * not known yet, so [engines] gives nothing until the test sets it.
 */
class FakeAutoEditAvailability(
    initial: AutoEditEngines? = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE),
) : AutoEditAvailability {
    val state = MutableStateFlow(initial)

    override val engines: Flow<AutoEditEngines> = state.filterNotNull()
}
