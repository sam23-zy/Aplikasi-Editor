package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.KeyState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class KeyVaultTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val cipher = TestKeyCipher()
    private val storeFile by lazy { File(tmp.root, "ai_keys.preferences_pb") }

    private fun vaultTest(body: suspend TestScope.(KeyVault) -> Unit) = runTest {
        val job = Job()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + job)) { storeFile }
        try {
            body(KeyVault(store, cipher, dispatcher))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun aSavedKeyReadsBack() = vaultTest { vault ->
        assertTrue(vault.save(AiProviderId.GROQ, "  gsk_abcdefgh  "))
        assertEquals(KeyRead.Key("gsk_abcdefgh"), vault.read(AiProviderId.GROQ))
        assertEquals(KeyState.SAVED, vault.states.first()[AiProviderId.GROQ])
        assertEquals(KeyState.NOT_SET, vault.states.first()[AiProviderId.STABILITY])
    }

    @Test
    fun aKeyThatBreaksTheRuleIsNotSaved() = vaultTest { vault ->
        assertFalse(vault.save(AiProviderId.GROQ, "short"))
        assertFalse(vault.save(AiProviderId.GROQ, "gsk_12 34 56"))
        assertEquals(KeyRead.Missing, vault.read(AiProviderId.GROQ))
    }

    @Test
    fun theKeyIsNotStoredInPlainText() = vaultTest { vault ->
        vault.save(AiProviderId.GROQ, "gsk_abcdefgh")
        assertFalse(storeFile.readBytes().decodeToString().contains("gsk_abcdefgh"))
    }

    @Test
    fun anUnreadableKeyReadsAsEnterAgain() = vaultTest { vault ->
        vault.save(AiProviderId.STABILITY, "sk-abcdefgh")
        cipher.failOpen = true
        assertEquals(KeyRead.Unreadable, vault.read(AiProviderId.STABILITY))
        assertEquals(KeyState.ENTER_AGAIN, vault.states.first()[AiProviderId.STABILITY])
    }

    @Test
    fun aDamagedEntryReadsAsEnterAgain() = runTest {
        val job = Job()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + job)) { storeFile }
        store.edit { it[stringPreferencesKey("GEMINI_data")] = "not base64 !!" }
        val vault = KeyVault(store, cipher, dispatcher)
        assertEquals(KeyRead.Unreadable, vault.read(AiProviderId.GEMINI))
        assertEquals(KeyState.ENTER_AGAIN, vault.states.first()[AiProviderId.GEMINI])
        job.cancelAndJoin()
    }

    @Test
    fun removeForgetsTheKey() = vaultTest { vault ->
        vault.save(AiProviderId.GEMINI, "AIzaabcdefgh")
        vault.remove(AiProviderId.GEMINI)
        assertEquals(KeyRead.Missing, vault.read(AiProviderId.GEMINI))
        assertEquals(KeyState.NOT_SET, vault.states.first()[AiProviderId.GEMINI])
    }

    @Test
    fun aReadKeyNeverPrintsItself() = vaultTest { vault ->
        vault.save(AiProviderId.GROQ, "gsk_abcdefgh")
        assertFalse(vault.read(AiProviderId.GROQ).toString().contains("gsk_abcdefgh"))
    }
}
