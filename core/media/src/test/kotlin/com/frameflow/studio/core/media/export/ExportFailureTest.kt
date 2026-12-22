package com.frameflow.studio.core.media.export

import android.system.ErrnoException
import android.system.OsConstants
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.export.ExportFailure.Reason
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ExportFailureTest {
    private fun reasonOf(code: Int, cause: Throwable = IOException("broken")): Reason =
        ExportFailure.from(ExportException.createForAssetLoader(cause, code)).reason

    @Test
    fun aSourceThatIsGoneOrUnreadableIsMediaMissing() {
        assertEquals(Reason.MEDIA_MISSING, reasonOf(ExportException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertEquals(Reason.MEDIA_MISSING, reasonOf(ExportException.ERROR_CODE_IO_NO_PERMISSION))
        assertEquals(Reason.MEDIA_MISSING, reasonOf(ExportException.ERROR_CODE_IO_UNSPECIFIED))
        assertEquals(Reason.MEDIA_MISSING, reasonOf(ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE))
    }

    @Test
    fun troubleDecodingOrEncodingIsTheEncoder() {
        val codes = listOf(
            ExportException.ERROR_CODE_DECODER_INIT_FAILED,
            ExportException.ERROR_CODE_DECODING_FAILED,
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
            ExportException.ERROR_CODE_ENCODING_FAILED,
            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
            ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED,
        )

        assertEquals(List(codes.size) { Reason.ENCODER }, codes.map { reasonOf(it) })
    }

    @Test
    fun aFullDiskIsNoSpace_whereverItShowsUp() {
        val full = IOException("write failed: ENOSPC (No space left on device)")
        val errno = ErrnoException("write", OsConstants.ENOSPC)

        assertEquals(Reason.NO_SPACE, reasonOf(ExportException.ERROR_CODE_MUXING_FAILED, full))
        assertEquals(Reason.NO_SPACE, reasonOf(ExportException.ERROR_CODE_IO_UNSPECIFIED, RuntimeException(IOException("write", errno))))
        assertEquals(Reason.NO_SPACE, reasonOf(ExportException.ERROR_CODE_ENCODING_FAILED, full))
    }

    @Test
    fun anythingElseIsUnknown() {
        assertEquals(Reason.UNKNOWN, ExportFailure.from(ExportException.createForUnexpected(IllegalStateException("bug"))).reason)
        assertEquals(Reason.UNKNOWN, reasonOf(ExportException.ERROR_CODE_MUXING_FAILED))
        assertEquals(Reason.UNKNOWN, reasonOf(ExportException.ERROR_CODE_FAILED_RUNTIME_CHECK))
        assertEquals(Reason.UNKNOWN, ExportFailure.from(IllegalArgumentException("odd")).reason)
    }

    @Test
    fun theCauseIsKept_andAFailureStaysItself() {
        val export = ExportException.createForUnexpected(IllegalStateException("bug"))
        val failure = ExportFailure(Reason.NO_SPACE)

        assertSame(export, ExportFailure.from(export).cause)
        assertSame(failure, ExportFailure.from(failure))
    }
}
