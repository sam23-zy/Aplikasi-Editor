/** SDK levels shared by every Android module. */
internal object FrameflowSdk {
    /** Required by current AndroidX (e.g. androidx.core 1.20, Compose 1.13 needs 37.1+). */
    const val COMPILE = 37
    const val COMPILE_MINOR = 2

    /** Android 8.0. */
    const val MIN = 26

    /** Android 16: the Google Play target requirement in force. */
    const val TARGET = 36
}
