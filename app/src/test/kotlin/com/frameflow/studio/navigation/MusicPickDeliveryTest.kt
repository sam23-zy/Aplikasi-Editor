package com.frameflow.studio.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.feature.autoedit.navigation.AUTO_EDIT_MUSIC_RESULT
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import com.frameflow.studio.feature.editor.navigation.AUDIO_PICK_RESULT
import com.frameflow.studio.feature.gallery.navigation.MusicRoute
import com.frameflow.studio.feature.gallery.navigation.navigateToMusic
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The music picker's answer reaches the screen that opened it, once. */
@RunWith(AndroidJUnit4::class)
class MusicPickDeliveryTest {

    @get:Rule
    val compose = createComposeRule()

    @Serializable
    internal data object Start

    private lateinit var nav: NavHostController

    private val song = "content://media/external/audio/media/9"

    /** Start, then Auto Edit, with nothing over it yet. */
    private fun showAutoEdit() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Start) {
                composable<Start> { Text("start") }
                composable<AutoEditRoute> { Text("auto edit") }
                composable<MusicRoute> { Text("music") }
            }
        }
        compose.runOnIdle { nav.navigate(AutoEditRoute(listOf("content://media/external/video/media/1"), listOf(0L))) }
        compose.waitForIdle()
    }

    private fun results() = nav.currentBackStackEntry!!.savedStateHandle

    @Test
    fun autoEditOpensOnePickerHowEverOftenItAsks() {
        showAutoEdit()

        compose.runOnIdle {
            nav.pickMusicForAutoEdit()
            nav.pickMusicForAutoEdit()
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<MusicRoute>())
            nav.popBackStack()
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditRoute>(), "one picker, so one Back returns to Auto Edit")
        }
    }

    @Test
    fun aSongPickedForAutoEditGoesBackWithItsName() {
        showAutoEdit()
        compose.runOnIdle { nav.pickMusicForAutoEdit() }

        compose.runOnIdle { nav.deliverMusicPick(song, "Holiday", relinkAssetId = null, handBack = true) }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditRoute>())
            assertEquals(arrayListOf(song, "Holiday"), results().get<ArrayList<String>>(AUTO_EDIT_MUSIC_RESULT))
            assertNull(results().get<ArrayList<String>>(AUDIO_PICK_RESULT))
        }
    }

    @Test
    fun aSoundPickedForAProjectGoesBackWithTheSoundItRelinks() {
        showAutoEdit()
        compose.runOnIdle { nav.navigateToMusic("project-1", relinkAssetId = "asset-7") }

        compose.runOnIdle { nav.deliverMusicPick(song, "Holiday", relinkAssetId = "asset-7", handBack = false) }

        compose.runOnIdle {
            assertEquals(arrayListOf(song, "asset-7"), results().get<ArrayList<String>>(AUDIO_PICK_RESULT))
            assertNull(results().get<ArrayList<String>>(AUTO_EDIT_MUSIC_RESULT))
        }
    }

    @Test
    fun aSecondPickAsThePickerLeavesIsIgnored() {
        showAutoEdit()
        compose.runOnIdle { nav.pickMusicForAutoEdit() }

        compose.runOnIdle {
            nav.deliverMusicPick(song, "Holiday", relinkAssetId = null, handBack = true)
            nav.deliverMusicPick("content://media/external/audio/media/10", "Rain", relinkAssetId = null, handBack = true)
        }

        compose.runOnIdle {
            assertTrue(nav.currentDestination!!.hasRoute<AutoEditRoute>(), "the screen below the picker stays")
            assertEquals(arrayListOf(song, "Holiday"), results().get<ArrayList<String>>(AUTO_EDIT_MUSIC_RESULT))
        }
    }
}
