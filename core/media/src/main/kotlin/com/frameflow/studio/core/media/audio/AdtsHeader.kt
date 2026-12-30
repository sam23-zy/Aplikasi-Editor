package com.frameflow.studio.core.media.audio

/** The 7-byte header that starts each AAC frame in an ADTS stream (`audio/aac`), as ISO/IEC 13818-7 lays it out. */
object AdtsHeader {
    /** Bytes in a header without a CRC. */
    const val SIZE = 7

    /** The largest frame the 13-bit length can say, header included. */
    private const val MAX_FRAME_BYTES = 0x1FFF

    /** Sampling frequency indices, in the order the standard numbers them. */
    private val RATES = intArrayOf(96_000, 88_200, 64_000, 48_000, 44_100, 32_000, 24_000, 22_050, 16_000, 12_000, 11_025, 8_000, 7_350)

    /** AAC-LC is audio object type 2, written as one less. */
    private const val PROFILE_LC = 1

    /** Whether [sampleRate] has an index in the standard. */
    fun supports(sampleRate: Int): Boolean = sampleRate in RATES

    /**
     * The header (MPEG-4, AAC-LC, no CRC, one raw block) for a frame of [payloadLength] bytes of
     * [channels] channels at [sampleRate].
     *
     * @throws IllegalArgumentException for a rate the standard has no index for, a channel count
     *   outside 1–7, or a frame too long for the header to say.
     */
    fun header(payloadLength: Int, sampleRate: Int, channels: Int): ByteArray {
        val rate = RATES.indexOf(sampleRate)
        require(rate >= 0) { "ADTS has no index for $sampleRate Hz" }
        require(channels in 1..7) { "ADTS cannot say $channels channels" }
        val frameLength = payloadLength + SIZE
        require(payloadLength >= 0 && frameLength <= MAX_FRAME_BYTES) { "A frame of $payloadLength bytes does not fit ADTS" }
        return byteArrayOf(
            0xFF.toByte(),
            // Sync word, MPEG-4, layer 0, no CRC.
            0xF1.toByte(),
            ((PROFILE_LC shl 6) or (rate shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (frameLength shr 11)).toByte(),
            ((frameLength shr 3) and 0xFF).toByte(),
            // The frame length's last three bits, then a buffer fullness of 0x7FF (variable rate).
            (((frameLength and 7) shl 5) or 0x1F).toByte(),
            // The rest of the fullness, and one raw data block in the frame.
            0xFC.toByte(),
        )
    }
}
