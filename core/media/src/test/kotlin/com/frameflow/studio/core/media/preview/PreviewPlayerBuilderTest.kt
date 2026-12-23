package com.frameflow.studio.core.media.preview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MultipleInputVideoGraph
import androidx.media3.transformer.CompositionPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PreviewPlayerBuilderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun aLayeredPreviewStacksItsLayers_andNeverPrewarmsVideo() {
        val builder = ProjectPreviewPlayer.builder(context, layered = true)

        assertTrue(builder.field("videoGraphFactory") is MultipleInputVideoGraph.Factory)
        // A second decoder per layer makes each clip change wait for the layer to end: it never does.
        assertEquals(false, builder.field("videoPrewarmingEnabled"))
    }

    @Test
    fun aOneLayerPreviewKeepsMedia3sDefaults() {
        val builder = ProjectPreviewPlayer.builder(context, layered = false)

        assertNull(builder.field("videoGraphFactory"))
        assertEquals(true, builder.field("videoPrewarmingEnabled"))
    }

    private fun CompositionPlayer.Builder.field(name: String): Any? =
        CompositionPlayer.Builder::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)
}
