package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.ProviderAccount
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CloudAccountsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val cipher = TestKeyCipher()
    private val dec31 = Instant.parse("2026-12-31T12:00:00Z").toEpochMilli()
    private val jan1 = Instant.parse("2027-01-01T12:00:00Z").toEpochMilli()
    private var now = dec31
    private lateinit var keys: KeyVault
    private lateinit var accounts: CloudAccounts

    /** With [waitsOnTestClock], the waits between looks at the month run on the test's clock; otherwise where the app runs them. */
    private fun accountsTest(waitsOnTestClock: Boolean = false, body: suspend TestScope.() -> Unit) = runTest {
        val job = Job()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + job)
        val keyStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "ai_keys.preferences_pb") }
        val cloudStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "ai_cloud.preferences_pb") }
        keys = KeyVault(keyStore, cipher, dispatcher)
        accounts = if (waitsOnTestClock) {
            CloudAccounts(cloudStore, keys, { now }, dispatcher) { ZoneOffset.UTC }
        } else {
            CloudAccounts(cloudStore, keys, { now }) { ZoneOffset.UTC }
        }
        try {
            body()
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun ready(provider: AiProviderId) {
        keys.save(provider, "key_abcdefgh")
        accounts.allow(provider)
    }

    @Test
    fun nothingIsSentWithoutAKey() = accountsTest {
        assertEquals(CloudError.NoKey, accounts.refusal(AiProviderId.GROQ, counts = true))
        accounts.allow(AiProviderId.GROQ)
        assertEquals(CloudError.NoKey, accounts.refusal(AiProviderId.GROQ, counts = false))
    }

    @Test
    fun aKeyWithoutConsentAsksFirst() = accountsTest {
        keys.save(AiProviderId.GROQ, "gsk_abcdefgh")
        assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GROQ, counts = false))
        accounts.allow(AiProviderId.GROQ)
        assertNull(accounts.refusal(AiProviderId.GROQ, counts = true))
    }

    @Test
    fun theLimitRefusesBeforeSending() = accountsTest {
        ready(AiProviderId.STABILITY)
        accounts.setLimit(AiProviderId.STABILITY, 10)
        repeat(9) { accounts.recordRequest(AiProviderId.STABILITY) }
        assertNull(accounts.refusal(AiProviderId.STABILITY, counts = true))
        accounts.recordRequest(AiProviderId.STABILITY)
        assertEquals(CloudError.LimitReached(10), accounts.refusal(AiProviderId.STABILITY, counts = true))
        assertNull(accounts.refusal(AiProviderId.STABILITY, counts = false))
        accounts.setLimit(AiProviderId.STABILITY, null)
        assertNull(accounts.refusal(AiProviderId.STABILITY, counts = true))
    }

    @Test
    fun aNewMonthStartsAtZero() = accountsTest {
        ready(AiProviderId.GROQ)
        now = dec31
        repeat(3) { accounts.recordRequest(AiProviderId.GROQ) }
        assertEquals(3, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
        now = jan1
        assertEquals(0, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
        accounts.recordRequest(AiProviderId.GROQ)
        assertEquals(1, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
    }

    @Test
    fun monthCountReadsAgainWhenTheMonthTurns() = accountsTest(waitsOnTestClock = true) {
        ready(AiProviderId.GROQ)
        now = Instant.parse("2026-12-31T23:59:00Z").toEpochMilli()
        accounts.recordRequest(AiProviderId.GROQ)
        val seen = mutableListOf<Int>()
        val watching = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            accounts.accounts.collect { seen += it.getValue(AiProviderId.GROQ).usedThisMonth }
        }
        assertEquals("the December count, while the accounts are watched", 1, seen.last())

        now = Instant.parse("2027-01-01T00:00:02Z").toEpochMilli()
        advanceTimeBy(61_000)
        runCurrent()

        assertEquals("January starts again at nothing without anything else changing", 0, seen.last())
        watching.cancel()
    }

    /**
     * A screen watches from its own scope, as a view model does, and its test runs everything
     * that scope's dispatcher holds: the month timer must not be there for ever.
     */
    @Test(timeout = 20_000)
    fun watchingTheAccountsLeavesTheWatchersClockIdle() = accountsTest {
        ready(AiProviderId.GROQ)
        val screen = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        screen.launch { accounts.accounts.collect {} }

        advanceUntilIdle()

        assertTrue("the watcher's clock ran no month timer", testScheduler.currentTime < MONTH_MILLIS)
        screen.cancel()
    }

    @Test
    fun consentCanBeTakenBack() = accountsTest {
        ready(AiProviderId.GEMINI)
        accounts.takeBack(AiProviderId.GEMINI)
        assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GEMINI, counts = false))
        assertFalse(accounts.accounts.first().getValue(AiProviderId.GEMINI).allowed)
    }

    @Test
    fun autoEditNeedsItsOwnConsent() = accountsTest {
        ready(AiProviderId.GEMINI)
        assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.AUTO_EDIT))
        accounts.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        assertNull(accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.AUTO_EDIT))
    }

    @Test
    fun takingBackAutoEditKeepsVideoAllowed() = accountsTest {
        ready(AiProviderId.GEMINI)
        accounts.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        accounts.takeBack(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        assertEquals(CloudError.NeedsConsent, accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.AUTO_EDIT))
        assertNull(accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.GENERAL))
    }

    @Test
    fun accountsShowBothSwitches() = accountsTest {
        ready(AiProviderId.GEMINI)
        val gemini = accounts.accounts.first().getValue(AiProviderId.GEMINI)
        assertTrue(gemini.allowed)
        assertFalse(gemini.autoEditAllowed)
    }

    @Test
    fun oneMonthlyLimitCoversBothUses() = accountsTest {
        ready(AiProviderId.GEMINI)
        accounts.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
        accounts.setLimit(AiProviderId.GEMINI, 2)
        accounts.recordRequest(AiProviderId.GEMINI)
        accounts.recordRequest(AiProviderId.GEMINI)
        assertEquals(CloudError.LimitReached(2), accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.GENERAL))
        assertEquals(CloudError.LimitReached(2), accounts.refusal(AiProviderId.GEMINI, counts = true, CloudUse.AUTO_EDIT))
    }

    @Test
    fun modelListNeedsOnlyTheKey() = accountsTest {
        assertEquals(CloudError.NoKey, accounts.refusal(AiProviderId.GEMINI, counts = false, CloudUse.MODEL_LIST))
        keys.save(AiProviderId.GEMINI, "key_abcdefgh")
        accounts.setLimit(AiProviderId.GEMINI, 1)
        accounts.recordRequest(AiProviderId.GEMINI)
        assertNull(accounts.refusal(AiProviderId.GEMINI, counts = false, CloudUse.MODEL_LIST))
    }

    @Test
    fun anUnreadableKeyAsksForItAgain() = accountsTest {
        ready(AiProviderId.GROQ)
        cipher.failOpen = true
        assertEquals(CloudError.EnterKeyAgain, accounts.refusal(AiProviderId.GROQ, counts = true))
    }

    @Test
    fun accountsShowKeyConsentLimitAndUse() = accountsTest {
        ready(AiProviderId.STABILITY)
        accounts.setLimit(AiProviderId.STABILITY, 25)
        repeat(2) { accounts.recordRequest(AiProviderId.STABILITY) }
        val all = accounts.accounts.first()
        assertEquals(ProviderAccount(KeyState.SAVED, allowed = true, limit = 25, usedThisMonth = 2), all.getValue(AiProviderId.STABILITY))
        assertEquals(ProviderAccount(), all.getValue(AiProviderId.GROQ))
    }

    @Test
    fun groqUsesTurboUntilChanged() = accountsTest {
        assertEquals(GroqModel.TURBO, accounts.groqModel.first())
        accounts.setGroqModel(GroqModel.LARGE)
        assertEquals(GroqModel.LARGE, accounts.groqModel.first())
    }

    private companion object {
        const val MONTH_MILLIS = 31L * 24 * 60 * 60 * 1_000
    }
}
