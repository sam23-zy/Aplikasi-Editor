package com.frameflow.studio.feature.settings.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.KeyRead
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.ProviderAccount
import com.frameflow.studio.core.testing.FakeProviderTester
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AiProvidersViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val tester = FakeProviderTester()
    private lateinit var cloud: TestCloudAccounts

    private fun TestScope.newViewModel(): AiProvidersViewModel {
        cloud = TestCloudAccounts(CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()), folder.newFolder())
        val vm = AiProvidersViewModel(cloud.accounts, cloud.vault, tester)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun eachProviderShowsItsKeyStateUseAndLimit() = runTest {
        val vm = newViewModel()
        cloud.vault.save(GROQ, "gsk_abcdefgh")
        cloud.accounts.allow(GROQ)
        cloud.accounts.setLimit(GROQ, 25)
        repeat(3) { cloud.accounts.recordRequest(GROQ) }

        val rows = vm.uiState.first { it.rows.isNotEmpty() && it.rows[0].account.usedThisMonth == 3 }.rows

        assertEquals(listOf(GROQ, STABILITY, GEMINI), rows.map { it.provider })
        assertEquals(ProviderAccount(KeyState.SAVED, allowed = true, limit = 25, usedThisMonth = 3), rows[0].account)
        assertEquals(ProviderAccount(), rows[1].account)
    }

    @Test
    fun aKeyThatBreaksTheRuleIsRefused() = runTest {
        val vm = newViewModel()
        vm.enterKey(STABILITY)
        vm.saveKey("short")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.keyRefused)
        assertEquals(STABILITY, vm.uiState.value.entering)
        assertEquals(KeyRead.Missing, cloud.vault.read(STABILITY))
    }

    @Test
    fun aGoodKeyIsSavedTrimmed() = runTest {
        val vm = newViewModel()
        vm.enterKey(STABILITY)
        vm.saveKey("  sk-abcdefgh  ")
        advanceUntilIdle()

        assertEquals(KeyRead.Key("sk-abcdefgh"), cloud.vault.read(STABILITY))
        assertNull(vm.uiState.value.entering)
        assertFalse(vm.uiState.value.keyRefused)
        assertEquals(AiProvidersMessage.KeySaved(STABILITY), vm.messages.first())
    }

    @Test
    fun cancellingTheKeyDialogSavesNothing() = runTest {
        val vm = newViewModel()
        vm.enterKey(GROQ)
        vm.cancelKey()

        assertNull(vm.uiState.value.entering)
        assertEquals(KeyRead.Missing, cloud.vault.read(GROQ))
    }

    @Test
    fun testAsksBeforeSendingAnything() = runTest {
        val vm = newViewModel()
        cloud.vault.save(GEMINI, "AIzaabcdefgh")

        vm.test(GEMINI)
        advanceUntilIdle()
        assertEquals(GEMINI, vm.uiState.value.asking)
        assertTrue(tester.calls.isEmpty())

        vm.allow()
        advanceUntilIdle()
        assertEquals(listOf(GEMINI), tester.calls)
        assertNull(vm.uiState.value.asking)
        assertTrue(cloud.accounts.accounts.first().getValue(GEMINI).allowed)
    }

    @Test
    fun refusingSendsNothing() = runTest {
        val vm = newViewModel()
        cloud.vault.save(GEMINI, "AIzaabcdefgh")

        vm.test(GEMINI)
        advanceUntilIdle()
        vm.refuse()
        advanceUntilIdle()

        assertTrue(tester.calls.isEmpty())
        assertNull(vm.uiState.value.asking)
        assertFalse(cloud.accounts.accounts.first().getValue(GEMINI).allowed)
    }

    @Test
    fun theSwitchAsksWithNoTestWaiting() = runTest {
        val vm = newViewModel()
        vm.askToAllow(GROQ)
        assertEquals(GROQ, vm.uiState.value.asking)

        vm.allow()
        advanceUntilIdle()

        assertTrue(cloud.accounts.accounts.first().getValue(GROQ).allowed)
        assertTrue(tester.calls.isEmpty())
    }

    @Test
    fun stabilitysTestShowsItsCredits() = runTest {
        val vm = newViewModel()
        cloud.connect(STABILITY)
        tester.outcome = CloudOutcome.Ok(12.5)

        vm.test(STABILITY)

        assertEquals(AiProvidersMessage.TestPassed(STABILITY, 12.5), vm.messages.first())
        assertNull(vm.uiState.value.testing)
    }

    @Test
    fun aFailedTestSaysWhy() = runTest {
        val vm = newViewModel()
        cloud.connect(GROQ)
        tester.outcome = CloudOutcome.Failed(CloudError.KeyRejected)

        vm.test(GROQ)

        assertEquals(AiProvidersMessage.TestFailed(GROQ, CloudError.KeyRejected), vm.messages.first())
    }

    @Test
    fun takingBackAsksAgainNextTime() = runTest {
        val vm = newViewModel()
        cloud.connect(GROQ)

        vm.takeBack(GROQ)
        advanceUntilIdle()
        vm.test(GROQ)
        advanceUntilIdle()

        assertEquals(GROQ, vm.uiState.value.asking)
        assertTrue(tester.calls.isEmpty())
    }

    @Test
    fun removingAKeyForgetsIt() = runTest {
        val vm = newViewModel()
        cloud.vault.save(GROQ, "gsk_abcdefgh")

        vm.removeKey(GROQ)
        advanceUntilIdle()

        assertEquals(KeyRead.Missing, cloud.vault.read(GROQ))
        assertEquals(AiProvidersMessage.KeyRemoved(GROQ), vm.messages.first())
    }

    @Test
    fun theLimitAndTheGroqModelAreKept() = runTest {
        val vm = newViewModel()
        vm.setLimit(STABILITY, 50)
        vm.setGroqModel(GroqModel.LARGE)
        advanceUntilIdle()

        assertEquals(50, cloud.accounts.accounts.first().getValue(STABILITY).limit)
        assertEquals(GroqModel.LARGE, cloud.accounts.groqModel.first())
        assertEquals(GroqModel.LARGE, vm.uiState.first { it.groqModel == GroqModel.LARGE }.groqModel)

        vm.setLimit(STABILITY, null)
        advanceUntilIdle()
        assertNull(cloud.accounts.accounts.first().getValue(STABILITY).limit)
    }
}
