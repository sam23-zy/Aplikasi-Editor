package com.frameflow.studio.core.media.probe

import android.media.MediaCodecList
import android.media.MediaFormat
import javax.inject.Inject

/** Whether this phone has a decoder for a sound track's format. */
fun interface AudioDecoders {
    fun canDecode(format: MediaFormat): Boolean
}

/** The phone's own decoders, as the platform's codec list reports them. */
class DeviceAudioDecoders @Inject constructor() : AudioDecoders {
    private val codecs by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS) }

    override fun canDecode(format: MediaFormat): Boolean = codecs.findDecoderForFormat(format) != null
}

/** Names of sound formats as people know them, for messages. */
object SoundFormats {
    private val known = mapOf(
        "audio/ac3" to "AC-3",
        "audio/eac3" to "E-AC-3",
        "audio/eac3-joc" to "E-AC-3",
        "audio/ac4" to "AC-4",
        "audio/vnd.dts" to "DTS",
        "audio/vnd.dts.hd" to "DTS-HD",
        "audio/true-hd" to "TrueHD",
    )

    /** "AC-3" for `audio/ac3`; any other format is its subtype, without a leading `x-`, in capitals ("APE"). */
    fun displayName(mime: String): String =
        known[mime.lowercase()] ?: mime.substringAfter('/').removePrefix("x-").uppercase()
}
