package com.frameflow.studio.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ai.AiProviderId.GROQ
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.captions
import com.frameflow.studio.core.testing.TestCloudAccounts
import com.frameflow.studio.feature.editor.work.EditorWork
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/** Auto captions heard by Groq, with the person's key, as an app-wide job the editor waits for. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class EditorCloudCaptionsTest : EditorTestRig() {
    private val stores = mutableListOf<ViewModelStore>()

    /** An editor that can be cleared, as leaving it clears it in the app. */
    private fun TestScope.editor(): Pair<EditorViewModel, ViewModelStore> {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel() as T
        }
        val store = ViewModelStore().also(stores::add)
        return ViewModelProvider.create(store, factory)[EditorViewModel::class] to store
    }

    private fun words(vararg texts: String) = texts.mapIndexed { i, text -> HeardWord(text, i * 400_000L, i * 400_000L + 300_000) }

    private fun document(): ProjectDocument = repository.activeSession("p1")!!.document.value

    private fun texts() = document().captions.map { it.text }

    private suspend fun TestScope.connectGroq() = cloud().connect(GROQ)

    private fun EditorViewModel.startGroqCaptions() {
        openAutoCaptions()
        chooseHearWith(HearWith.GROQ)
        startAutoCaptions()
    }

    @Test
    fun groqCaptionsArePlacedAsOneStep() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("hello", "world"), 2_000_000))
        val (vm) = editor()

        vm.effects.test {
            vm.startGroqCaptions()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CaptionsAdded(1)), awaitItem())
        }

        assertEquals(listOf("captions:p1:en-US"), cloudListener.calls)
        assertEquals(listOf("hello world"), texts())
        assertNull(vm.uiState.value.work)
        assertTrue(cloudJobs().jobs.value.isEmpty(), "the result is used once, then let go")
        vm.undo()
        assertTrue(document().captions.isEmpty(), "one undo takes them all away")
    }

    @Test
    fun groqAsksBeforeSending() = runTest {
        repository.put(threeClips())
        cloud().vault.save(GROQ, TestCloudAccounts.KEYS.getValue(GROQ))
        val (vm) = editor()

        vm.startGroqCaptions()
        advanceUntilIdle()

        assertEquals(GROQ, vm.uiState.value.consent)
        assertTrue(cloudListener.calls.isEmpty(), "nothing is sent before the person allows it")

        vm.allowCloud()
        advanceUntilIdle()

        assertNull(vm.uiState.value.consent)
        assertEquals(1, cloudListener.calls.size)
    }

    @Test
    fun refusingSendsNothing() = runTest {
        repository.put(threeClips())
        cloud().vault.save(GROQ, TestCloudAccounts.KEYS.getValue(GROQ))
        val (vm) = editor()
        vm.startGroqCaptions()
        advanceUntilIdle()

        vm.refuseCloud()
        advanceUntilIdle()

        assertNull(vm.uiState.value.consent)
        assertTrue(cloudListener.calls.isEmpty())
        assertNull(vm.uiState.value.work)
    }

    @Test
    fun captionsArriveAfterTheEditorIsOpenedAgain() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.gate = CompletableDeferred()
        cloudListener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("again"), 1_000_000))
        val (vm, store) = editor()
        vm.openAutoCaptions()
        vm.chooseHearWith(HearWith.GROQ)
        vm.setReplaceCaptions(false)
        vm.startAutoCaptions()
        runCurrent()

        store.clear()
        advanceUntilIdle()
        cloudListener.gate!!.complete(Unit)
        advanceUntilIdle()

        assertTrue(repository.activeSession("p1") == null || texts().isEmpty(), "nothing is placed while the editor is closed")
        editor()
        advanceUntilIdle()

        assertEquals(listOf("again"), texts())
        assertTrue(cloudJobs().jobs.value.isEmpty())
    }

    @Test
    fun aRunningJobKeepsTheEditorWaiting() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.gate = CompletableDeferred()
        val (vm) = editor()

        vm.startGroqCaptions()
        runCurrent()

        val work = assertIs<EditorWork.Cloud>(vm.uiState.value.work)
        assertEquals(GROQ, work.provider)
        assertEquals(0.5f, work.progress, "the windows sent so far")
        vm.openAutoCaptions()
        runCurrent()
        assertNull(vm.uiState.value.autoCaptions, "the editor waits")
    }

    @Test
    fun cancelStopsWaitingAndSaysItMayStillCount() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.gate = CompletableDeferred()
        cloudListener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("late"), 1_000_000))
        val (vm) = editor()
        vm.startGroqCaptions()
        runCurrent()

        vm.effects.test {
            vm.cancelWork()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CloudStopped(GROQ)), awaitItem())
        }

        assertNull(vm.uiState.value.work)
        assertTrue(document().captions.isEmpty())
    }

    @Test
    fun aRefusalSaysWhy() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.outcome = CloudOutcome.Failed(CloudError.TooManyRequests(30))
        val (vm) = editor()

        vm.effects.test {
            vm.startGroqCaptions()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CloudFailed(CloudError.TooManyRequests(30), GROQ)), awaitItem())
        }
        assertTrue(document().captions.isEmpty())
    }

    @Test
    fun theMonthlyLimitIsRefusedBeforeSending() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloud().accounts.setLimit(GROQ, 10)
        repeat(10) { cloud().accounts.recordRequest(GROQ) }
        val (vm) = editor()

        vm.effects.test {
            vm.startGroqCaptions()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.CloudFailed(CloudError.LimitReached(10), GROQ)), awaitItem())
        }
        assertTrue(cloudListener.calls.isEmpty())
    }

    @Test
    fun noWordsHeardSaysSo() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.outcome = CloudOutcome.Ok(HeardResult.NoSpeech)
        val (vm) = editor()

        vm.effects.test {
            vm.startGroqCaptions()
            advanceUntilIdle()
            assertEquals(EditorEffect.ShowMessage(EditorMessage.NoSpeech), awaitItem())
        }
    }

    @Test
    fun thePhoneIsTheDefaultWhenItCanListen() = runTest {
        repository.put(threeClips())
        connectGroq()
        val (vm) = editor()

        vm.openAutoCaptions()
        advanceUntilIdle()

        assertEquals(HearWith.PHONE, vm.uiState.value.autoCaptions!!.hearWith)
    }

    @Test
    fun groqIsTheDefaultWhenThePhoneCannot() = runTest {
        repository.put(threeClips())
        connectGroq()
        speech.languages = listOf(SpeechLanguage("ms-MY", EngineState.UNAVAILABLE))
        val (vm) = editor()

        vm.openAutoCaptions()
        advanceUntilIdle()

        val sheet = vm.uiState.value.autoCaptions!!
        assertEquals(HearWith.GROQ, sheet.hearWith)
        assertTrue(sheet.canStart)
    }

    @Test
    fun withoutAKeyThePhoneStaysTheDefaultAndGroqCannotStart() = runTest {
        repository.put(threeClips())
        speech.languages = listOf(SpeechLanguage("ms-MY", EngineState.UNAVAILABLE))
        val (vm) = editor()
        vm.openAutoCaptions()
        advanceUntilIdle()
        assertEquals(HearWith.PHONE, vm.uiState.value.autoCaptions!!.hearWith)

        vm.chooseHearWith(HearWith.GROQ)
        vm.startAutoCaptions()
        advanceUntilIdle()

        val sheet = vm.uiState.value.autoCaptions!!
        assertEquals(KeyState.NOT_SET, sheet.groqKey)
        assertFalse(sheet.canStart)
        assertTrue(cloudListener.calls.isEmpty())
    }

    @Test
    fun aKeySavedWhileTheSheetIsOpenLetsItStart() = runTest {
        repository.put(threeClips())
        val (vm) = editor()
        vm.openAutoCaptions()
        vm.chooseHearWith(HearWith.GROQ)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.autoCaptions!!.canStart)

        cloud().vault.save(GROQ, TestCloudAccounts.KEYS.getValue(GROQ))
        advanceUntilIdle()

        assertEquals(KeyState.SAVED, vm.uiState.value.autoCaptions!!.groqKey)
        assertTrue(vm.uiState.value.autoCaptions!!.canStart)
    }

    @Test
    fun groqCanTellTheLanguageItselfAndThePhoneCannot() = runTest {
        repository.put(threeClips())
        connectGroq()
        cloudListener.outcome = CloudOutcome.Ok(HeardResult.Heard(words("bonjour"), 1_000_000))
        speech.languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("fr-FR", EngineState.UNAVAILABLE))
        val (vm) = editor()
        vm.openAutoCaptions()
        advanceUntilIdle()

        vm.chooseCaptionLanguage(null)
        vm.chooseCaptionLanguage("fr-FR")
        assertEquals("en-US", vm.uiState.value.autoCaptions!!.selected, "the phone listens in a language it has")

        vm.chooseHearWith(HearWith.GROQ)
        vm.chooseCaptionLanguage("fr-FR")
        assertEquals("fr-FR", vm.uiState.value.autoCaptions!!.selected, "Groq hears languages the phone cannot")
        vm.chooseCaptionLanguage(null)
        assertNull(vm.uiState.value.autoCaptions!!.selected, "Groq tells the language itself")
        vm.startAutoCaptions()
        advanceUntilIdle()

        assertEquals(listOf("captions:p1:null"), cloudListener.calls)
        assertEquals(listOf("bonjour"), texts())
    }

    @Test
    fun backToThePhoneChoosesALanguageItCanHear() = runTest {
        repository.put(threeClips())
        connectGroq()
        speech.languages = listOf(SpeechLanguage("en-US", EngineState.READY), SpeechLanguage("ms-MY", EngineState.UNAVAILABLE))
        val (vm) = editor()
        vm.openAutoCaptions()
        advanceUntilIdle()
        vm.chooseHearWith(HearWith.GROQ)
        vm.chooseCaptionLanguage("ms-MY")

        vm.chooseHearWith(HearWith.PHONE)

        val sheet = vm.uiState.value.autoCaptions!!
        assertEquals("en-US", sheet.selected, "this phone cannot listen in Malay")
        assertTrue(sheet.canStart)
    }
}
