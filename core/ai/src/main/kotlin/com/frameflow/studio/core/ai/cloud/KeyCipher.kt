package com.frameflow.studio.core.ai.cloud

/** A key sealed by a [KeyCipher]: the IV the cipher chose, and the encrypted bytes. */
class SealedKey(val iv: ByteArray, val data: ByteArray)

/** Seals and opens the person's API keys. The real one lives in the Android Keystore. */
interface KeyCipher {
    fun seal(plain: ByteArray): SealedKey

    /** The bytes [sealed] holds, or null when they cannot be opened. Never throws. */
    fun open(sealed: SealedKey): ByteArray?
}
