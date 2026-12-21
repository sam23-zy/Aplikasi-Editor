package com.frameflow.studio.core.data.project

import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.EditorState
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.withEditorState
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SaveState { Saved, Pending, Saving, Failed }

/** Where a [ProjectSession] writes; implemented by the repository (and by fakes in tests). */
interface ProjectSessionStorage {
    suspend fun save(document: ProjectDocument, structural: Boolean)

    suspend fun snapshot(document: ProjectDocument, reason: String)

    suspend fun readSnapshot(fileName: String): ProjectDocument
}

/**
 * An open project. Every change is saved automatically:
 *
 * * content changes ([edit]) within [STRUCTURAL_DELAY_MS] of the first unsaved change;
 * * editor position changes ([updateEditorState]) within [EDITOR_STATE_DELAY_MS];
 * * immediately on [flush] (the editor calls it when the app goes to the background)
 *   and on [close].
 *
 * Later changes never postpone a scheduled save, so constant playhead updates
 * cannot starve a content save. Content saves also leave a restore point at
 * most once every [SNAPSHOT_INTERVAL_MS].
 */
class ProjectSession(
    initial: ProjectDocument,
    /** Set when the document had to be recovered from a backup or snapshot. */
    val recovered: RecoverySource?,
    private val scope: CoroutineScope,
    /** Outlives [scope] so the last save on [close] can finish. */
    private val closeScope: CoroutineScope,
    private val storage: ProjectSessionStorage,
    private val clock: Clock,
    private var lastSnapshotAtMillis: Long,
    private val onClosed: (ProjectSession) -> Unit = {},
) {
    val projectId: String = initial.id

    private val _document = MutableStateFlow(initial)
    val document: StateFlow<ProjectDocument> = _document.asStateFlow()

    private val _saveState = MutableStateFlow(SaveState.Saved)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    private val lock = Any()
    private var dirtyStructural = false
    private var dirtyEditor = false
    private var scheduled: Job? = null
    private var scheduledStructural = false
    private val saveMutex = Mutex()
    private val closed = CompletableDeferred<Unit>()

    @Volatile
    private var closing = false

    /** False once [close] has been called. */
    val isOpen: Boolean
        get() = !closing

    /** Changes the project content. [structural] = false for view state that is not content. */
    fun edit(structural: Boolean = true, transform: (ProjectDocument) -> ProjectDocument) {
        if (closing) return
        synchronized(lock) {
            val current = _document.value
            val transformed = transform(current)
            if (transformed == current) return
            _document.value = if (structural) transformed.copy(updatedAtMillis = clock.nowMillis()) else transformed
            if (structural) dirtyStructural = true else dirtyEditor = true
            scheduleLocked(structural)
        }
    }

    /** Playhead, selection and similar; saved, but does not count as an edit. */
    fun updateEditorState(transform: (EditorState) -> EditorState) {
        edit(structural = false) { it.withEditorState(transform(it.editorState)) }
    }

    /** Saves any pending change now. */
    suspend fun flush() {
        synchronized(lock) {
            scheduled?.cancel()
            scheduled = null
        }
        save()
    }

    /** Makes an earlier restore point current; the present state becomes a restore point first. */
    suspend fun restoreSnapshot(fileName: String) {
        flush()
        val current = _document.value
        val restored = storage.readSnapshot(fileName)
        storage.snapshot(current, "before-restore")
        lastSnapshotAtMillis = clock.nowMillis()
        edit { restored.copy(id = current.id, createdAtMillis = current.createdAtMillis) }
        flush()
    }

    /** Ends editing. Pending changes are still saved, even after the caller's scope is gone. */
    fun close() {
        if (closing) return
        closing = true
        closeScope.launch {
            try {
                flush()
            } finally {
                closed.complete(Unit)
                onClosed(this@ProjectSession)
            }
        }
    }

    suspend fun awaitClosed() = closed.await()

    private fun scheduleLocked(structural: Boolean) {
        if (_saveState.value != SaveState.Saving) _saveState.value = SaveState.Pending
        val active = scheduled?.isActive == true
        if (active && (scheduledStructural || !structural)) return
        scheduled?.cancel()
        scheduledStructural = structural
        val delayMs = if (structural) STRUCTURAL_DELAY_MS else EDITOR_STATE_DELAY_MS
        scheduled = scope.launch {
            delay(delayMs)
            val self = currentCoroutineContext()[Job]
            synchronized(lock) { if (scheduled === self) scheduled = null }
            save()
        }
    }

    private suspend fun save() = withContext(NonCancellable) {
        saveMutex.withLock {
            val document: ProjectDocument
            val structural: Boolean
            synchronized(lock) {
                if (!dirtyStructural && !dirtyEditor) return@withLock
                document = _document.value
                structural = dirtyStructural
                dirtyStructural = false
                dirtyEditor = false
            }
            _saveState.value = SaveState.Saving
            try {
                storage.save(document, structural)
                val now = clock.nowMillis()
                if (structural && now - lastSnapshotAtMillis >= SNAPSHOT_INTERVAL_MS) {
                    storage.snapshot(document, "autosave")
                    lastSnapshotAtMillis = now
                }
                synchronized(lock) {
                    _saveState.value = if (dirtyStructural || dirtyEditor) SaveState.Pending else SaveState.Saved
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                synchronized(lock) {
                    if (structural) dirtyStructural = true else dirtyEditor = true
                    _saveState.value = SaveState.Failed
                }
            }
        }
    }

    companion object {
        const val STRUCTURAL_DELAY_MS = 300L
        const val EDITOR_STATE_DELAY_MS = 1_000L
        const val SNAPSHOT_INTERVAL_MS = 60_000L
    }
}
