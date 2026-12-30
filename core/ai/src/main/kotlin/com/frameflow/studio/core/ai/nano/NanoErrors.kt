package com.frameflow.studio.core.ai.nano

import com.google.mlkit.genai.common.GenAiException.ErrorCode

/** What an AICore error code means for the person. */
object NanoErrors {
    /** The error for [code]; [describing] when a picture was being read, where an unsupported request means pictures are refused. */
    fun of(code: Int, describing: Boolean): NanoError = when (code) {
        ErrorCode.BUSY, ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED, ErrorCode.BACKGROUND_USE_BLOCKED -> NanoError.BUSY
        ErrorCode.NOT_SUPPORTED, ErrorCode.INVALID_INPUT_IMAGE -> if (describing) NanoError.REFUSES_PICTURES else NanoError.FAILED
        ErrorCode.NOT_AVAILABLE, ErrorCode.FEATURE_NOT_FOUND, ErrorCode.AICORE_INCOMPATIBLE, ErrorCode.NEEDS_SYSTEM_UPDATE -> NanoError.NOT_AVAILABLE
        else -> NanoError.FAILED
    }
}
