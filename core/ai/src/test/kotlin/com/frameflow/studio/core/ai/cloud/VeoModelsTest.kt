package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.common.Clock
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VeoModelsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var now = 1_000_000_000L

    private fun model(name: String) = VeoModel(name, name.substringAfter('/'))

    @Test
    fun theHighestVersionIsChosen() {
        val models = listOf(model("models/veo-2.0-generate-001"), model("models/veo-3.1-generate-preview"), model("models/veo-3.0-generate-001"))
        assertEquals("models/veo-3.1-generate-preview", VeoModels.newest(models)!!.name)
    }

    @Test
    fun onATieTheFullModelBeatsFastAndAReleaseBeatsAPreview() {
        assertEquals(
            "models/veo-3.1-generate-001",
            VeoModels.newest(listOf(model("models/veo-3.1-fast-generate-001"), model("models/veo-3.1-generate-preview"), model("models/veo-3.1-generate-001")))!!.name,
        )
        assertEquals(
            "models/veo-3.1-generate-preview",
            VeoModels.newest(listOf(model("models/veo-3.1-fast-generate-001"), model("models/veo-3.1-generate-preview")))!!.name,
        )
        assertEquals("models/veo-3-a", VeoModels.newest(listOf(model("models/veo-3-b"), model("models/veo-3-a")))!!.name)
    }

    @Test
    fun aVersionWithoutAMinorCountsAsPointZero() {
        assertEquals("models/veo-3-generate", VeoModels.newest(listOf(model("models/veo-2.9-generate"), model("models/veo-3-generate")))!!.name)
    }

    @Test
    fun noVeoMeansNone() = assertNull(VeoModels.newest(emptyList()))

    @Test
    fun theListIsReadAgainAfterADay() = runTest {
        val store = VeoModelStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())) { File(folder.root, "ai_cloud.preferences_pb") }, Clock { now })
        assertNull(store.fresh())

        store.save(listOf(VeoModel("models/veo-3.1-generate-preview", "Veo 3.1")))
        assertEquals(listOf(VeoModel("models/veo-3.1-generate-preview", "Veo 3.1")), store.fresh())

        now += 23 * 3_600_000L
        assertNotNull(store.fresh())
        now += 2 * 3_600_000L
        assertNull(store.fresh())
    }

    @Test
    fun theChoiceIsKeptAndCanBeCleared() = runTest {
        val store = VeoModelStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())) { File(folder.root, "ai_cloud.preferences_pb") }, Clock { now })
        assertNull(store.choice.first())

        store.choose("models/veo-3.0-generate-001")
        assertEquals("models/veo-3.0-generate-001", store.choice.first())

        store.choose(null)
        assertNull(store.choice.first())
    }
}
