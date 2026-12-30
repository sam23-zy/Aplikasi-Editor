package com.frameflow.studio.core.ai.nano

import kotlin.test.assertEquals
import org.junit.Test

class NanoErrorsTest {
    @Test
    fun codesMapToWhatThePersonIsTold() {
        // BUSY, PER_APP_BATTERY_USE_QUOTA_EXCEEDED, BACKGROUND_USE_BLOCKED
        for (code in listOf(9, 27, 30)) {
            assertEquals(NanoError.BUSY, NanoErrors.of(code, describing = true), "code $code")
            assertEquals(NanoError.BUSY, NanoErrors.of(code, describing = false), "code $code")
        }
        // NOT_SUPPORTED, INVALID_INPUT_IMAGE: a phone whose Nano can't read pictures, when describing one
        for (code in listOf(16, -102)) {
            assertEquals(NanoError.REFUSES_PICTURES, NanoErrors.of(code, describing = true), "code $code")
            assertEquals(NanoError.FAILED, NanoErrors.of(code, describing = false), "code $code")
        }
        // NOT_AVAILABLE, FEATURE_NOT_FOUND, AICORE_INCOMPATIBLE, NEEDS_SYSTEM_UPDATE
        for (code in listOf(8, 606, -101, 604)) {
            assertEquals(NanoError.NOT_AVAILABLE, NanoErrors.of(code, describing = true), "code $code")
            assertEquals(NanoError.NOT_AVAILABLE, NanoErrors.of(code, describing = false), "code $code")
        }
        // RESPONSE_GENERATION_ERROR, UNKNOWN, REQUEST_TOO_LARGE, NOT_ENOUGH_DISK_SPACE and anything else
        for (code in listOf(15, 0, 12, 501, 12345)) {
            assertEquals(NanoError.FAILED, NanoErrors.of(code, describing = true), "code $code")
            assertEquals(NanoError.FAILED, NanoErrors.of(code, describing = false), "code $code")
        }
    }
}
