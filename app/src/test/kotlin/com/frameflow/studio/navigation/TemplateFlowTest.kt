package com.frameflow.studio.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.feature.autoedit.navigation.AUTO_EDIT_MUSIC_RESULT
import com.frameflow.studio.feature.autoedit.navigation.SlotPick
import com.frameflow.studio.feature.autoedit.navigation.TEMPLATE_SLOT_RESULT
import com.frameflow.studio.feature.autoedit.navigation.TemplateResultRoute
import com.frameflow.studio.feature.autoedit.navigation.TemplateRoute
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.export.navigation.ExportRoute
import com.frameflow.studio.feature.gallery.GalleryMode
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import com.frameflow.studio.feature.gallery.navigation.MusicRoute
import com.frameflow.studio.feature.templates.navigation.TemplatesRoute
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From a poster to the template, its gallery, its result, and the saved project; each step once. */
@RunWith(AndroidJUnit4::class)
class TemplateFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController

    private val picks = listOf("content://media/external/video/media/1", "content://media/external/images/media/2")
    private val dates = listOf(20L, 10L)

    /** The Templates tab, with nothing over it yet. */
    private fun showTemplates() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = TemplatesRoute) {
                composable<TemplatesRoute> { Text("templates") }
                composable<TemplateRoute> { Text("template") }
                composable<GalleryRoute> { Text("gallery") }
                composable<TemplateResultRoute> { Text("result") }
                composable<MusicRoute> { Text("music") }
                composable<EditorRoute> { Text("editor") }
                composable<ExportRoute> { Text("export") }
            }
        }
        compose.waitForIdle()
    }

    private fun go(route: Any) {
        compose.runOnIdle { nav.navigate(route) }
    }

    private fun isAt(check: (androidx.navigation.NavDestination) -> Boolean): Boolean = check(nav.currentDestination!!)

    @Test
    fun replaceInTheEditorOpensOneGalleryForTheClip() {
        showTemplates()
        go(EditorRoute("p1"))

        compose.runOnIdle {
            nav.replaceClipFromEditor("p1", "c2")
            nav.replaceClipFromEditor("p1", "c2")
        }

        compose.runOnIdle {
            val route = nav.currentBackStackEntry!!.toRoute<GalleryRoute>()
            assertEquals(GalleryMode.REPLACE_CLIP, route.mode)
            assertEquals("p1", route.projectId)
            assertEquals("c2", route.clipId)
            assertEquals(1, route.maxSelection)
            nav.popBackStack()
            assertTrue(isAt { it.hasRoute<EditorRoute>() }, "one gallery, so one Back returns to the editor")
        }
    }

    @Test
    fun aPosterOpensItsTemplateOnce() {
        showTemplates()

        compose.runOnIdle {
            nav.openTemplate("glow-up")
            nav.openTemplate("glow-up")
        }

        compose.runOnIdle {
            assertEquals(TemplateRoute("glow-up"), nav.currentBackStackEntry!!.toRoute<TemplateRoute>())
            nav.popBackStack()
            assertTrue(isAt { it.hasRoute<TemplatesRoute>() }, "one template, so one Back returns to the tab")
        }
    }

    @Test
    fun useTemplateOpensTheGalleryForItsSlots() {
        showTemplates()
        go(TemplateRoute("glow-up"))

        compose.runOnIdle {
            nav.openTemplateGallery("glow-up", slots = 8)
            nav.openTemplateGallery("glow-up", slots = 8)
        }

        compose.runOnIdle {
            assertEquals(GalleryRoute(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 8), nav.currentBackStackEntry!!.toRoute<GalleryRoute>())
            nav.popBackStack()
            assertTrue(isAt { it.hasRoute<TemplateRoute>() }, "one gallery, so one Back returns to the template")
        }
    }

    @Test
    fun aTemplatePickOpensTheResult() {
        showTemplates()
        go(TemplateRoute("glow-up"))
        val gallery = GalleryRoute(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 8)
        go(gallery)

        compose.runOnIdle {
            nav.deliverGalleryPick(gallery, picks, dates)
            // A second tap on the gallery's button, before it has gone, hands over nothing more.
            nav.deliverGalleryPick(gallery, picks, dates)
        }

        compose.runOnIdle {
            assertEquals(TemplateResultRoute("glow-up", picks, dates), nav.currentBackStackEntry!!.toRoute<TemplateResultRoute>())
            nav.popBackStack()
            assertTrue(isAt { it.hasRoute<GalleryRoute>() }, "the gallery stays underneath, so Back returns to the picks")
        }
    }

    @Test
    fun aSlotPickIsHandedBack() {
        showTemplates()
        go(TemplateRoute("glow-up"))
        go(TemplateResultRoute("glow-up", picks, dates))
        compose.runOnIdle {
            nav.openSlotGallery(slot = 2)
            nav.openSlotGallery(slot = 2)
        }
        val gallery = GalleryRoute(GalleryMode.TEMPLATE_SLOT, slot = 2)
        compose.runOnIdle { assertEquals(gallery, nav.currentBackStackEntry!!.toRoute<GalleryRoute>()) }
        val video = "content://media/external/video/media/7"

        compose.runOnIdle {
            nav.deliverGalleryPick(gallery, listOf(video), listOf(70L))
            nav.deliverGalleryPick(gallery, listOf(video), listOf(70L))
        }

        compose.runOnIdle {
            assertTrue(isAt { it.hasRoute<TemplateResultRoute>() }, "the gallery leaves, once, and the result stays")
            val json = nav.currentBackStackEntry!!.savedStateHandle.get<String>(TEMPLATE_SLOT_RESULT)
            assertEquals(SlotPick(slot = 2, uri = video, dateMillis = 70L), json?.let(SlotPick::fromJson))
        }
    }

    @Test
    fun theResultsMusicComesBackToIt() {
        showTemplates()
        go(TemplateResultRoute("glow-up", picks, dates))

        compose.runOnIdle {
            nav.pickMusicForAutoEdit()
            nav.pickMusicForAutoEdit()
        }
        compose.runOnIdle {
            assertTrue(isAt { it.hasRoute<MusicRoute>() })
            nav.deliverMusicPick("content://media/external/audio/media/9", "Holiday", relinkAssetId = null, handBack = true)
        }

        compose.runOnIdle {
            assertTrue(isAt { it.hasRoute<TemplateResultRoute>() }, "one picker, so the result is under it")
            val song = nav.currentBackStackEntry!!.savedStateHandle.get<ArrayList<String>>(AUTO_EDIT_MUSIC_RESULT)
            assertEquals(arrayListOf("content://media/external/audio/media/9", "Holiday"), song)
        }
    }

    @Test
    fun aSavedEditOpensOverTheTemplate() {
        showTemplates()
        go(TemplateRoute("glow-up"))
        go(GalleryRoute(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 8))
        go(TemplateResultRoute("glow-up", picks, dates))

        compose.runOnIdle { nav.openGeneratedProject("project-1", export = true) }

        compose.runOnIdle {
            assertEquals(ExportRoute("project-1"), nav.currentBackStackEntry!!.toRoute<ExportRoute>())
            nav.popBackStack()
            assertEquals("project-1", nav.currentBackStackEntry!!.toRoute<EditorRoute>().projectId)
            nav.popBackStack()
            assertTrue(isAt { it.hasRoute<TemplateRoute>() }, "Back from the editor returns to the template, not its gallery")
        }
    }
}
