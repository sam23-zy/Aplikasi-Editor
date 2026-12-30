package com.frameflow.studio.core.ai.autoedit

import com.frameflow.studio.core.ai.cloud.CloudAccounts
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiEditModels
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.KeyState
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Whether Gemini Nano can make an edit now, after a download, or not on this phone. */
enum class NanoAvailability { READY, DOWNLOAD_FIRST, NOT_ON_THIS_PHONE }

/**
 * The AIs Auto Edit can use: Gemini with the person's key, with the display name of the model it
 * would use once the key's models have been read, and Gemini Nano.
 */
data class AutoEditEngines(val gemini: Boolean, val geminiModel: String?, val nano: NanoAvailability) {
    /** Whether any AI can make the edit. */
    val any: Boolean get() = gemini || nano != NanoAvailability.NOT_ON_THIS_PHONE
}

/** Which AIs Auto Edit can use. */
interface AutoEditAvailability {
    /** The AIs available now, given again when the key or the model choice changes. */
    val engines: Flow<AutoEditEngines>
}

/**
 * [AutoEditAvailability] from the Gemini key's state, the saved model list and pick (resolved as
 * the request would resolve them), and Gemini Nano's state. Asking for Nano's state checks every
 * engine on the phone, so it is asked once each time [engines] is collected.
 */
class DefaultAutoEditAvailability @Inject constructor(
    accounts: CloudAccounts,
    phone: AiEngines,
    models: GeminiEditModelStore,
) : AutoEditAvailability {
    override val engines: Flow<AutoEditEngines> = combine(
        accounts.accounts.map { it[AiProviderId.GEMINI]?.key == KeyState.SAVED },
        combine(models.models, models.choice) { listed, choice -> GeminiEditModels.resolve(listed, choice)?.displayName },
        flow { emit(nanoOf(phone.states()[AiEngine.GEMINI_NANO])) },
    ) { gemini, model, nano ->
        AutoEditEngines(gemini = gemini, geminiModel = if (gemini) model else null, nano = nano)
    }.distinctUntilChanged()

    private fun nanoOf(status: EngineStatus?): NanoAvailability = when (status?.state) {
        EngineState.READY -> NanoAvailability.READY
        EngineState.DOWNLOADABLE, EngineState.DOWNLOADING -> NanoAvailability.DOWNLOAD_FIRST
        EngineState.UNAVAILABLE, null -> NanoAvailability.NOT_ON_THIS_PHONE
    }
}
