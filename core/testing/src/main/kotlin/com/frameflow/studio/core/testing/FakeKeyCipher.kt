package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.KeyCipher
import com.frameflow.studio.core.ai.cloud.SealedKey

/** "Seals" by reversing the bytes, with a fixed 12-byte IV; opens nothing while [failOpen] is set. */
class FakeKeyCipher(var failOpen: Boolean = false) : KeyCipher {
    override fun seal(plain: ByteArray): SealedKey = SealedKey(ByteArray(12) { it.toByte() }, plain.reversedArray())

    override fun open(sealed: SealedKey): ByteArray? = if (failOpen) null else sealed.data.reversedArray()
}
