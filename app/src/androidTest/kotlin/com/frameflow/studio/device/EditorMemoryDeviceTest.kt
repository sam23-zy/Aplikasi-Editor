package com.frameflow.studio.device

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.MainActivity
import com.frameflow.studio.navigation.TopLevelDestination
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.projects.R as ProjectsR

/** Opening and leaving the editor again and again does not keep memory. */
@RunWith(AndroidJUnit4::class)
class EditorMemoryDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun fiveOpensOfTheEditorGrowPssByLessThan40Mb() {
        compose.newVideoProject(AppDevice.seedMedia())
        compose.waitForPreview()
        val openPssKb = Debug.getPss()
        compose.back()
        compose.openTab(TopLevelDestination.PROJECTS)
        val projectsTitle = heading(AppDevice.str(ProjectsR.string.projects_title))

        val openLabel = AppDevice.str(ProjectsR.string.projects_open)
        val projectTile = SemanticsMatcher("a project to open") { it.config.getOrNull(SemanticsActions.OnClick)?.label == openLabel }
        val pssKb = mutableListOf<Long>()
        repeat(OPENS) {
            compose.waitFor(projectTile)
            compose.onAllNodes(projectTile).onFirst().performClick()
            compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
            compose.waitForPreview()
            compose.back()
            compose.waitFor(projectsTitle)
            repeat(2) {
                Runtime.getRuntime().gc()
                SystemClock.sleep(500)
            }
            pssKb += Debug.getPss()
        }
        Log.w("FfDiag", "memory editor pss_kb=${pssKb.joinToString(",")}")
        Log.w("FfDiag", "memory editor open pss_kb=$openPssKb")
        val growthKb = pssKb.last() - pssKb.first()
        assertTrue("PSS grew $growthKb KB over $OPENS opens of the editor: $pssKb", growthKb < LIMIT_KB)
    }

    private companion object {
        const val OPENS = 5
        const val LIMIT_KB = 40 * 1024
    }
}
