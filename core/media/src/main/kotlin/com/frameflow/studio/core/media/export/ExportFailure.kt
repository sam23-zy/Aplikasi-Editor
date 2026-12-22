package com.frameflow.studio.core.media.export

import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException

/** Why an export did not finish. Whatever it had written is deleted before this is thrown. */
class ExportFailure(val reason: Reason, cause: Throwable? = null) : Exception("Export failed: $reason", cause) {
    enum class Reason {
        /** The device's storage is full. */
        NO_SPACE,

        /** A clip's file is gone or cannot be read. */
        MEDIA_MISSING,

        /** This device could not decode or encode the video. */
        ENCODER,

        /** Anything else. */
        UNKNOWN,
    }

    companion object {
        private const val MAX_CAUSES = 16

        /** The failure [error] stands for: a full disk wherever it shows up, else by Media3's error code. */
        @OptIn(UnstableApi::class)
        fun from(error: Throwable): ExportFailure = when {
            error is ExportFailure -> error
            error.isNoSpace() -> ExportFailure(Reason.NO_SPACE, error)
            error is ExportException -> ExportFailure(reasonFor(error.errorCode), error)
            else -> ExportFailure(Reason.UNKNOWN, error)
        }

        @OptIn(UnstableApi::class)
        private fun reasonFor(errorCode: Int): Reason = when (errorCode) {
            in ExportException.ERROR_CODE_IO_UNSPECIFIED until ExportException.ERROR_CODE_DECODER_INIT_FAILED -> Reason.MEDIA_MISSING
            in ExportException.ERROR_CODE_DECODER_INIT_FAILED until ExportException.ERROR_CODE_MUXING_FAILED -> Reason.ENCODER
            else -> Reason.UNKNOWN
        }

        private fun Throwable.isNoSpace(): Boolean = generateSequence(this) { it.cause }.take(MAX_CAUSES).any { error ->
            if (error is ErrnoException) {
                error.errno == OsConstants.ENOSPC
            } else {
                val message = error.message.orEmpty()
                "ENOSPC" in message || "No space left" in message
            }
        }
    }
}
