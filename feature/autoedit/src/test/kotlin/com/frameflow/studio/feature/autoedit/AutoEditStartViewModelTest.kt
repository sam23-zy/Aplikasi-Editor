package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.testing.FakeAutoEditAvailability
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Rule
import org.junit.Test

class AutoEditStartViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun enginesAreNullUntilKnownThenFollowTheAvailability() {
        val availability = FakeAutoEditAvailability(initial = null)
        val viewModel = AutoEditStartViewModel(availability)

        assertNull(viewModel.engines.value, "nothing is known before the availability answers")

        availability.state.value = GEMINI
        assertEquals(GEMINI, viewModel.engines.value)

        availability.state.value = NO_AI
        assertEquals(NO_AI, viewModel.engines.value, "a key removed meanwhile is followed")
    }

    private companion object {
        val GEMINI = AutoEditEngines(gemini = true, geminiModel = "Gemini 3.0 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE)
        val NO_AI = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE)
    }
}
