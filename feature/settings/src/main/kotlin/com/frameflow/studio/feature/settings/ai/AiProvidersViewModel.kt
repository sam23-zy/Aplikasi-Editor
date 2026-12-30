package com.frameflow.studio.feature.settings.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.ai.cloud.CloudAccounts
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.EditModelChooser
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiEditModels
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.ProviderTester
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudRules
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.GroqModel
import com.frameflow.studio.core.model.ai.ProviderAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One provider as Settings shows it. */
data class ProviderRow(val provider: AiProviderId, val account: ProviderAccount)

/**
 * The providers, in [AiProviderId] order, and what is open: the key being [entering] (and
 * whether the last try was [keyRefused]), the provider being [asking] for consent for
 * [askingUse], and the provider whose [testing] request is on its way.
 *
 * For Auto Edit: [autoEditModel] is the name of the Gemini model it uses, or null before the
 * key's list was first read; [modelChoice] holds the list while the choice is open; the list is
 * being read while [loadingModels], and [modelsError] says why the last read failed.
 */
data class AiProvidersUiState(
    val rows: List<ProviderRow> = emptyList(),
    val groqModel: GroqModel = GroqModel.TURBO,
    val entering: AiProviderId? = null,
    val keyRefused: Boolean = false,
    val asking: AiProviderId? = null,
    val askingUse: CloudUse = CloudUse.GENERAL,
    val testing: AiProviderId? = null,
    val autoEditModel: String? = null,
    val modelChoice: List<GeminiModel>? = null,
    val loadingModels: Boolean = false,
    val modelsError: CloudError? = null,
)

/** One-off news for the snackbar. */
sealed interface AiProvidersMessage {
    data class KeySaved(val provider: AiProviderId) : AiProvidersMessage

    data class KeyRemoved(val provider: AiProviderId) : AiProvidersMessage

    data class TestPassed(val provider: AiProviderId, val credits: Double?) : AiProvidersMessage

    data class TestFailed(val provider: AiProviderId, val error: CloudError) : AiProvidersMessage

    /** The phone could not keep a change (its storage, or its keystore for a key). */
    data object NotSaved : AiProvidersMessage
}

/**
 * Settings › AI providers: keys, consent for each use, monthly limits, Groq's model, Auto Edit's
 * Gemini model and a free test request.
 */
@HiltViewModel
class AiProvidersViewModel @Inject constructor(
    private val accounts: CloudAccounts,
    private val keys: KeyVault,
    private val tester: ProviderTester,
    private val editModels: EditModelChooser,
    private val editModelStore: GeminiEditModelStore,
) : ViewModel() {
    private val open = MutableStateFlow(AiProvidersUiState())

    /** The test that waits for the consent being asked, if the person tapped Test without it. */
    private var waitingTest: AiProviderId? = null

    private val news = Channel<AiProvidersMessage>(Channel.BUFFERED)
    val messages: Flow<AiProvidersMessage> = news.receiveAsFlow()

    val uiState: StateFlow<AiProvidersUiState> = combine(
        accounts.accounts,
        accounts.groqModel,
        editModelStore.models,
        editModelStore.choice,
        open,
    ) { all, model, editModels, editChoice, shown ->
        shown.copy(
            rows = AiProviderId.entries.map { ProviderRow(it, all.getValue(it)) },
            groqModel = model,
            autoEditModel = GeminiEditModels.resolve(editModels, editChoice)?.displayName,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiProvidersUiState())

    fun enterKey(provider: AiProviderId) = open.update { it.copy(entering = provider, keyRefused = false) }

    /** Saves [text], trimmed, for the provider being entered; a key that breaks the rule keeps the dialog open. */
    fun saveKey(text: String) {
        val provider = open.value.entering ?: return
        if (!CloudRules.isValidKey(text.trim())) {
            open.update { it.copy(keyRefused = true) }
            return
        }
        viewModelScope.launch {
            val saved = kept { keys.save(provider, text) } == true
            open.update { if (it.entering == provider) it.copy(entering = null, keyRefused = false) else it }
            news.send(if (saved) AiProvidersMessage.KeySaved(provider) else AiProvidersMessage.NotSaved)
        }
    }

    fun cancelKey() = open.update { it.copy(entering = null, keyRefused = false) }

    fun removeKey(provider: AiProviderId) {
        viewModelScope.launch {
            if (kept { keys.remove(provider) } != null) news.send(AiProvidersMessage.KeyRemoved(provider))
        }
    }

    /** Sends the provider's free test request, asking for consent first when it is not given. */
    fun test(provider: AiProviderId) {
        if (open.value.testing != null) return
        viewModelScope.launch {
            if (accounts.accounts.first().getValue(provider).allowed) {
                runTest(provider)
            } else {
                waitingTest = provider
                open.update { it.copy(asking = provider, askingUse = CloudUse.GENERAL) }
            }
        }
    }

    /** An "Allowed to send" switch turned on: asks for [use]'s own consent, with no test waiting. */
    fun askToAllow(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL) {
        waitingTest = null
        open.update { it.copy(asking = provider, askingUse = use) }
    }

    /** Consent given for the use being asked: kept, then the waiting test, if any, is sent. */
    fun allow() {
        val provider = open.value.asking ?: return
        val use = open.value.askingUse
        val test = waitingTest.takeIf { it == provider && use == CloudUse.GENERAL }
        waitingTest = null
        open.update { it.copy(asking = null, askingUse = CloudUse.GENERAL) }
        viewModelScope.launch {
            if (kept { accounts.allow(provider, use) } != null && test != null) runTest(test)
        }
    }

    fun refuse() {
        waitingTest = null
        open.update { it.copy(asking = null, askingUse = CloudUse.GENERAL) }
    }

    /** An "Allowed to send" switch turned off: takes back [use] only. */
    fun takeBack(provider: AiProviderId, use: CloudUse = CloudUse.GENERAL) {
        viewModelScope.launch { kept { accounts.takeBack(provider, use) } }
    }

    /** "Model for Auto Edit": reads the key's list fresh, then opens the choice; an empty or failed list says why. */
    fun chooseAutoEditModel() {
        if (open.value.loadingModels) return
        open.update { it.copy(loadingModels = true, modelsError = null) }
        viewModelScope.launch {
            val listed = try {
                editModels.list()
            } finally {
                open.update { it.copy(loadingModels = false) }
            }
            open.update {
                when {
                    listed is CloudOutcome.Ok && listed.value.isNotEmpty() -> it.copy(modelChoice = listed.value)
                    listed is CloudOutcome.Failed -> it.copy(modelsError = listed.error)
                    else -> it.copy(modelsError = CloudError.UnexpectedAnswer)
                }
            }
        }
    }

    /** The person picked [name] for Auto Edit: kept, and the choice closes. */
    fun setAutoEditModel(name: String) {
        open.update { it.copy(modelChoice = null) }
        viewModelScope.launch { kept { editModelStore.choose(name) } }
    }

    fun closeModelChoice() = open.update { it.copy(modelChoice = null) }

    fun setLimit(provider: AiProviderId, limit: Int?) {
        if (limit !in CloudRules.MONTHLY_LIMITS) return
        viewModelScope.launch { kept { accounts.setLimit(provider, limit) } }
    }

    fun setGroqModel(model: GroqModel) {
        viewModelScope.launch { kept { accounts.setGroqModel(model) } }
    }

    private suspend fun runTest(provider: AiProviderId) {
        if (open.value.testing != null) return
        open.update { it.copy(testing = provider) }
        val outcome = try {
            tester.test(provider)
        } finally {
            open.update { it.copy(testing = null) }
        }
        news.send(
            when (outcome) {
                is CloudOutcome.Ok -> AiProvidersMessage.TestPassed(provider, outcome.value)
                is CloudOutcome.Failed -> AiProvidersMessage.TestFailed(provider, outcome.error)
            },
        )
    }

    /** Runs a write; null, with the person told, when the phone could not keep it. */
    private suspend fun <T> kept(write: suspend () -> T): T? = try {
        write()
    } catch (e: IOException) {
        news.send(AiProvidersMessage.NotSaved)
        null
    }
}
