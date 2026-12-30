package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.CloudError
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Which Gemini model Auto Edit uses, and the list Settings offers. */
interface EditModelChooser {
    /**
     * The model the next request uses: the person's pick while it is listed, else the default.
     * The list is read first when the saved one is missing, empty or older than a day.
     */
    suspend fun current(): CloudOutcome<GeminiModel>

    /** The models Auto Edit may use, for Settings: always read fresh, and saved. */
    suspend fun list(): CloudOutcome<List<GeminiModel>>
}

/** [EditModelChooser] from the key's own model list, kept in [store]. Reading the list is never counted. */
@Singleton
class GeminiEditModelChooser @Inject constructor(
    private val client: GeminiEditClient,
    private val store: GeminiEditModelStore,
) : EditModelChooser {
    override suspend fun current(): CloudOutcome<GeminiModel> {
        val saved = store.models.first()
        // An empty list is read again: a key that had no model for this may have one now.
        val models = if (saved.isNotEmpty() && store.fresh()) {
            saved
        } else {
            when (val read = list()) {
                is CloudOutcome.Failed -> return read
                is CloudOutcome.Ok -> read.value
            }
        }
        return GeminiEditModels.resolve(models, store.choice.first())
            ?.let { CloudOutcome.Ok(it) }
            ?: CloudOutcome.Failed(CloudError.UnexpectedAnswer)
    }

    override suspend fun list(): CloudOutcome<List<GeminiModel>> = when (val read = client.models()) {
        is CloudOutcome.Failed -> read
        is CloudOutcome.Ok -> {
            val models = GeminiEditModels.eligible(read.value)
            try {
                store.save(models)
            } catch (_: IOException) {
                // Not kept: the list is read again next time.
            }
            CloudOutcome.Ok(models)
        }
    }
}
