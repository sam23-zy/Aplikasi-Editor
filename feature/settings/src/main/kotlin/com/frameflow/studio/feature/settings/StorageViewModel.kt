package com.frameflow.studio.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.frameflow.studio.core.data.storage.StorageRepository
import com.frameflow.studio.core.data.storage.StorageUsage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What can be cleared; projects and the built-in music they use never are, here. */
enum class StorageBucket { THUMBNAILS, TEMPORARY, ANALYSIS, AI_RESULTS }

data class StorageUiState(
    /** Null until measured, or when measuring failed. */
    val usage: StorageUsage? = null,
    /** The clear that is running, if any. */
    val clearing: StorageBucket? = null,
    /** The last measurement failed, so sizes are unknown; caches can still be cleared. */
    val unmeasurable: Boolean = false,
)

sealed interface StorageEffect {
    /** [freedBytes] is null when the size before or after is unknown. */
    data class Cleared(val bucket: StorageBucket, val freedBytes: Long?) : StorageEffect

    data class Failed(val bucket: StorageBucket) : StorageEffect
}

@HiltViewModel
class StorageViewModel @Inject constructor(private val storage: StorageRepository) : ViewModel() {
    private val state = MutableStateFlow(StorageUiState())
    val uiState: StateFlow<StorageUiState> = state.asStateFlow()

    private val effectChannel = Channel<StorageEffect>(Channel.BUFFERED)
    val effects: Flow<StorageEffect> = effectChannel.receiveAsFlow()

    init {
        viewModelScope.launch { measure() }
    }

    /** Clears [bucket], measures again and says how much was freed. */
    fun clear(bucket: StorageBucket) {
        if (state.value.clearing != null) return
        val before = state.value.usage?.bytes(bucket)
        state.update { it.copy(clearing = bucket) }
        viewModelScope.launch {
            val cleared = try {
                when (bucket) {
                    StorageBucket.THUMBNAILS -> storage.clearThumbnailCache()
                    StorageBucket.TEMPORARY -> storage.clearTemporaryFiles()
                    StorageBucket.ANALYSIS -> storage.clearAnalysis()
                    StorageBucket.AI_RESULTS -> storage.clearAiResults()
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            val after = measure()?.bytes(bucket)
            state.update { it.copy(clearing = null) }
            effectChannel.send(
                if (cleared) {
                    val freed = if (before != null && after != null) (before - after).coerceAtLeast(0) else null
                    StorageEffect.Cleared(bucket, freed)
                } else {
                    StorageEffect.Failed(bucket)
                },
            )
        }
    }

    /** Measures again; when that fails, sizes read as unknown rather than stale. */
    private suspend fun measure(): StorageUsage? {
        val usage = try {
            storage.usage()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        state.update { it.copy(usage = usage, unmeasurable = usage == null) }
        return usage
    }

    private fun StorageUsage.bytes(bucket: StorageBucket): Long = when (bucket) {
        StorageBucket.THUMBNAILS -> thumbnailCacheBytes
        StorageBucket.TEMPORARY -> tempBytes
        StorageBucket.ANALYSIS -> analysisBytes
        StorageBucket.AI_RESULTS -> aiResultsBytes
    }
}
