package com.frameflow.studio.core.ai.device

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.KeystoreKeyCipher
import com.frameflow.studio.core.ai.cloud.SealedKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The real Android Keystore: a sealed key opens again, and one changed byte makes it unreadable. */
@RunWith(AndroidJUnit4::class)
class KeystoreDeviceTest {
    @Test
    fun aSealedKeyOpensAndATamperedOneDoesNot() {
        val cipher = KeystoreKeyCipher()
        val plain = "test-key-not-a-secret".encodeToByteArray()
        val sealed = cipher.seal(plain)
        assertEquals(12, sealed.iv.size)
        assertArrayEquals(plain, cipher.open(sealed))
        assertArrayEquals(plain, KeystoreKeyCipher().open(sealed))
        val tampered = sealed.data.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertNull(cipher.open(SealedKey(sealed.iv, tampered)))
        Log.w("FfDiag", "keystore round trip ok")
    }
}
