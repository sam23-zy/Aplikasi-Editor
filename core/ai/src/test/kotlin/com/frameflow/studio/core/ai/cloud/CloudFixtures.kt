package com.frameflow.studio.core.ai.cloud

/**
 * The cipher core:ai's own tests use: it "seals" by reversing the bytes, with a fixed IV, and
 * fails to open while [failOpen] is set. (core:testing's FakeKeyCipher does the same for the
 * modules above; core:testing itself depends on core:ai, so these tests keep their own.)
 */
internal class TestKeyCipher(var failOpen: Boolean = false) : KeyCipher {
    override fun seal(plain: ByteArray): SealedKey = SealedKey(ByteArray(12) { it.toByte() }, plain.reversedArray())

    override fun open(sealed: SealedKey): ByteArray? = if (failOpen) null else sealed.data.reversedArray()
}
