package com.frameflow.studio.feature.settings.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.ai.cloud.KeyRead
import com.frameflow.studio.core.model.ai.AiProviderId.GEMINI
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.AiProviderId.STABILITY
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.ai.ProviderAccount
import com.frameflow.studio.core.testing.FakeEditModelChooser
import com.frameflow.studio.core.testing.FakeProviderTester
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.core.testing.testGeminiEditModelStore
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
    private val modelStore: GeminiEditModelStore = testGeminiEditModelStore()
    private val chooser = FakeEditModelChooser(modelStore)
    private val flash = GeminiModel("models/gemini-3.0-flash", "Gemini 3.0 Flash", 65_536)
    private val pro = GeminiModel("models/gemini-2.5-pro", "Gemini 2.5 Pro", 65_536)

    private fun TestScope.newViewModel(): AiProvidersViewModel {
        cloud = TestCloudAccounts(CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()), folder.newFolder())
        val vm = AiProvidersViewModel(cloud.accounts, cloud.vault, tester, chooser, modelStore)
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

    @Test
    fun turningOnAutoEditAsksItsOwnConsent() = runTest {
        val vm = newViewModel()

        vm.askToAllow(GEMINI, CloudUse.AUTO_EDIT)
        assertEquals(GEMINI, vm.uiState.value.asking)
        assertEquals(CloudUse.AUTO_EDIT, vm.uiState.value.askingUse)
        vm.allow()
        advanceUntilIdle()

        val gemini = cloud.accounts.accounts.first().getValue(GEMINI)
        assertTrue(gemini.autoEditAllowed)
        assertFalse(gemini.allowed)
        assertNull(vm.uiState.value.asking)
        assertEquals(CloudUse.GENERAL, vm.uiState.value.askingUse)
    }

    @Test
    fun takingBackAutoEditKeepsVideo() = runTest {
        val vm = newViewModel()
        cloud.accounts.allow(GEMINI)
        cloud.accounts.allow(GEMINI, CloudUse.AUTO_EDIT)

        vm.takeBack(GEMINI, CloudUse.AUTO_EDIT)
        advanceUntilIdle()

        val gemini = cloud.accounts.accounts.first().getValue(GEMINI)
        assertFalse(gemini.autoEditAllowed)
        assertTrue(gemini.allowed)
    }

    @Test
    fun aTestStillAsksForTheGeneralConsent() = runTest {
        val vm = newViewModel()
        cloud.vault.save(GEMINI, "AIzaabcdefgh")
        cloud.accounts.allow(GEMINI, CloudUse.AUTO_EDIT)

        vm.test(GEMINI)
        advanceUntilIdle()

        assertEquals(GEMINI, vm.uiState.value.asking)
        assertEquals(CloudUse.GENERAL, vm.uiState.value.askingUse)
        assertEquals(emptyList<Any>(), tester.calls)
    }

    @Test
    fun choosingTheModelReadsTheListAndSavesTheChoice() = runTest {
        val vm = newViewModel()
        chooser.listed = CloudOutcome.Ok(listOf(pro, flash))
        assertNull(vm.uiState.value.autoEditModel)

        vm.chooseAutoEditModel()
        advanceUntilIdle()

        assertEquals(1, chooser.lists)
        assertEquals(listOf(pro, flash), vm.uiState.value.modelChoice)
        assertFalse(vm.uiState.value.loadingModels)
        // Until the person picks, the model shown is the one Auto Edit would use.
        assertEquals("Gemini 3.0 Flash", vm.uiState.value.autoEditModel)

        vm.setAutoEditModel(pro.name)
        advanceUntilIdle()

        assertEquals(pro.name, modelStore.choice.first())
        assertNull(vm.uiState.value.modelChoice)
        assertEquals("Gemini 2.5 Pro", vm.uiState.value.autoEditModel)
    }

    @Test
    fun closingTheChoiceChangesNothing() = runTest {
        val vm = newViewModel()
        chooser.listed = CloudOutcome.Ok(listOf(pro, flash))
        vm.chooseAutoEditModel()
        advanceUntilIdle()

        vm.closeModelChoice()
        advanceUntilIdle()

        assertNull(vm.uiState.value.modelChoice)
        assertNull(modelStore.choice.first())
    }

    @Test
    fun aListThatFailsIsShown() = runTest {
        val vm = newViewModel()
        chooser.listed = CloudOutcome.Failed(CloudError.NoInternet)

        vm.chooseAutoEditModel()
        advanceUntilIdle()

        assertEquals(CloudError.NoInternet, vm.uiState.value.modelsError)
        assertNull(vm.uiState.value.modelChoice)
        assertFalse(vm.uiState.value.loadingModels)

        // An empty list is no choice at all.
        chooser.listed = CloudOutcome.Ok(emptyList())
        vm.chooseAutoEditModel()
        advanceUntilIdle()
        assertEquals(CloudError.UnexpectedAnswer, vm.uiState.value.modelsError)
        assertNull(vm.uiState.value.modelChoice)

        // A list read afterwards clears the error.
        chooser.listed = CloudOutcome.Ok(listOf(flash))
        vm.chooseAutoEditModel()
        advanceUntilIdle()
        assertNull(vm.uiState.value.modelsError)
        assertEquals(listOf(flash), vm.uiState.value.modelChoice)
    }
}
