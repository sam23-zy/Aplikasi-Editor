package com.frameflow.studio.feature.settings

import com.frameflow.studio.core.data.storage.StorageRepository
import com.frameflow.studio.core.data.storage.StorageUsage
import com.frameflow.studio.core.data.storage.ThumbnailCache
import com.frameflow.studio.core.testing.MainDispatcherRule
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private class FakeThumbnailCache(var bytes: Long) : ThumbnailCache {
        var failure: IOException? = null
        var sizeFailure: IOException? = null

        override fun sizeBytes(): Long {
            sizeFailure?.let { throw it }
            return bytes
        }

        override fun clear() {
            failure?.let { throw it }
            bytes = 0
        }
    }

    private val cache = FakeThumbnailCache(4_000)
    private lateinit var projects: File
    private lateinit var temp: File

    private fun file(dir: File, name: String, size: Int) = File(dir, name).apply {
        parentFile.mkdirs()
        writeBytes(ByteArray(size))
    }

    private fun TestScope.viewModel(io: CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler)): StorageViewModel {
        projects = folder.newFolder("projects")
        temp = folder.newFolder("tmp")
        file(projects, "a/project.json", 300)
        file(projects, "a/thumbnail.jpg", 700)
        file(temp, "probe/frame.bin", 250)
        file(temp, "import.tmp", 50)
        val vm = StorageViewModel(StorageRepository(projects, temp, cache, io))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun measuresWhatTheAppUses() = runTest {
        val vm = viewModel()

        assertEquals(StorageUsage(projectBytes = 1_000, thumbnailCacheBytes = 4_000, tempBytes = 300), vm.uiState.value.usage)
    }

    @Test
    fun clearingTheThumbnailCacheRefreshesUsage() = runTest {
        val vm = viewModel()

        vm.clear(StorageBucket.THUMBNAILS)

        assertEquals(StorageUsage(projectBytes = 1_000, thumbnailCacheBytes = 0, tempBytes = 300), vm.uiState.value.usage)
    }

    @Test
    fun clearingTemporaryFilesRefreshesUsageAndKeepsProjects() = runTest {
        val vm = viewModel()

        vm.clear(StorageBucket.TEMPORARY)

        assertEquals(StorageUsage(projectBytes = 1_000, thumbnailCacheBytes = 4_000, tempBytes = 0), vm.uiState.value.usage)
        assertTrue(File(projects, "a/project.json").exists())
        assertTrue(temp.isDirectory)
    }

    @Test
    fun clearingSaysHowMuchWasFreed() = runTest {
        val vm = viewModel()

        vm.clear(StorageBucket.TEMPORARY)

        assertEquals(StorageEffect.Cleared(StorageBucket.TEMPORARY, freedBytes = 300), vm.effects.first())
    }

    @Test
    fun showsWhichClearIsRunningUntilItEnds() = runTest {
        val io = StandardTestDispatcher(testScheduler)
        val vm = viewModel(io)
        advanceUntilIdle()

        vm.clear(StorageBucket.THUMBNAILS)

        assertEquals(StorageBucket.THUMBNAILS, vm.uiState.value.clearing)
        advanceUntilIdle()
        assertNull(vm.uiState.value.clearing)
    }

    @Test
    fun aSecondClearWhileOneRunsIsIgnored() = runTest {
        val io = StandardTestDispatcher(testScheduler)
        val vm = viewModel(io)
        advanceUntilIdle()

        vm.clear(StorageBucket.THUMBNAILS)
        vm.clear(StorageBucket.TEMPORARY)
        advanceUntilIdle()

        assertEquals(StorageEffect.Cleared(StorageBucket.THUMBNAILS, freedBytes = 4_000), vm.effects.first())
        assertEquals(300L, vm.uiState.value.usage?.tempBytes)
    }

    @Test
    fun storageThatCannotBeMeasuredReadsAsUnknown() = runTest {
        // Coil's disk cache can fail to open its journal on a full disk: the very time people come here.
        cache.sizeFailure = IOException("No space left on device")

        val vm = viewModel()

        assertEquals(StorageUiState(unmeasurable = true), vm.uiState.value)
    }

    @Test
    fun clearingStillWorksWhenSizesAreUnknown() = runTest {
        cache.sizeFailure = IOException("No space left on device")
        val vm = viewModel()
        cache.sizeFailure = null

        vm.clear(StorageBucket.TEMPORARY)

        // The size before was unknown, so how much was freed is too.
        assertEquals(StorageEffect.Cleared(StorageBucket.TEMPORARY, freedBytes = null), vm.effects.first())
        assertEquals(StorageUiState(StorageUsage(projectBytes = 1_000, thumbnailCacheBytes = 4_000, tempBytes = 0)), vm.uiState.value)
    }

    @Test
    fun sizesThatCanNoLongerBeMeasuredAreNotLeftStale() = runTest {
        val vm = viewModel()
        cache.sizeFailure = IOException("No space left on device")

        vm.clear(StorageBucket.TEMPORARY)

        assertEquals(StorageEffect.Cleared(StorageBucket.TEMPORARY, freedBytes = null), vm.effects.first())
        assertEquals(StorageUiState(unmeasurable = true), vm.uiState.value)
    }

    @Test
    fun aClearThatFailsIsReportedAndUsageIsMeasuredAgain() = runTest {
        val vm = viewModel()
        cache.failure = IOException("disk cache locked")
        file(temp, "late.tmp", 20)

        vm.clear(StorageBucket.THUMBNAILS)

        assertEquals(StorageEffect.Failed(StorageBucket.THUMBNAILS), vm.effects.first())
        assertEquals(320L, vm.uiState.value.usage?.tempBytes)
        assertNull(vm.uiState.value.clearing)
    }
}
