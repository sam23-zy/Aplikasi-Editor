package com.frameflow.studio.core.data.templates

import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.MediaDirectories
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TemplateCatalogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var store: FileTemplateStore
    private lateinit var catalog: TemplateCatalog

    private fun TestScope.setUp() {
        val media = tmp.root
        val dirs = MediaDirectories(
            projects = File(media, "projects"),
            sounds = File(media, "sounds"),
            fonts = File(media, "fonts"),
            waveforms = File(media, "waveforms"),
            analysis = File(media, "analysis"),
            music = File(media, "music"),
            art = File(media, "art"),
            templates = File(media, "templates"),
            placeholders = File(media, "placeholders"),
        )
        var now = 0L
        store = FileTemplateStore(dirs, UnconfinedTestDispatcher(testScheduler), Clock { now++ })
        catalog = TemplateCatalog(store)
    }

    @Test
    fun findsBuiltInAndSavedTemplates() = runTest {
        setUp()
        val mine = TemplateLibrary.all.first().copy(id = "mine-1", name = "Mine", category = null)
        store.save(mine, poster = null)

        assertEquals(TemplateLibrary.all, catalog.builtIn)
        assertEquals(listOf(mine), catalog.saved.first().map { it.template })
        assertEquals(TemplateLibrary.all[3], catalog.find(TemplateLibrary.all[3].id))
        assertEquals(mine, catalog.find("mine-1"))
    }

    @Test
    fun aBuiltInIdIsFoundBeforeASavedOne() = runTest {
        setUp()
        val builtIn = TemplateLibrary.all.first()
        store.save(builtIn.copy(name = "A copy"), poster = null)

        assertEquals(builtIn, catalog.find(builtIn.id))
    }

    @Test
    fun anUnknownIdIsNull() = runTest {
        setUp()
        assertNull(catalog.find("mine-404"))
        assertNull(catalog.find(""))
    }
}
