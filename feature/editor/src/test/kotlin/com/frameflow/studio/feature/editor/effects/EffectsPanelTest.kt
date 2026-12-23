package com.frameflow.studio.feature.editor.effects

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class EffectsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    /** What the panel set, in order; each is also put back, as the editor would. */
    private val sets = mutableListOf<List<EffectChoice>>()
    private var fulls = 0
    private var effects by mutableStateOf(emptyList<EffectChoice>())

    private fun show(initial: List<EffectChoice> = emptyList(), kinds: List<EffectKind> = EffectKind.entries) {
        effects = initial
        compose.setContent {
            FrameflowTheme {
                EffectsPanel(
                    effects = effects,
                    kinds = kinds,
                    onEffects = {
                        sets += it
                        effects = it
                    },
                    onFull = { fulls++ },
                    onDone = {},
                )
            }
        }
    }

    private fun tile(kind: EffectKind) = compose.onNodeWithTag("effect_${kind.name}").performScrollTo()

    @Test
    fun tapAddsAndSelects() {
        show()
        compose.onNodeWithContentDescription("Intensity").assertDoesNotExist()

        tile(EffectKind.GLOW).performClick()

        assertEquals(listOf(listOf(EffectChoice(EffectKind.GLOW))), sets)
        tile(EffectKind.GLOW).assertIsSelected()
        compose.onNodeWithText("50%").assertExists()

        tile(EffectKind.FILM).performClick()

        assertEquals(listOf(EffectChoice(EffectKind.GLOW), EffectChoice(EffectKind.FILM)), sets.last(), "added after the others")
        tile(EffectKind.FILM).assertIsSelected()
        tile(EffectKind.GLOW).assertIsNotSelected()
    }

    @Test
    fun tapOnAnAppliedOneSelectsIt() {
        show(listOf(EffectChoice(EffectKind.BLUR, 0.2f), EffectChoice(EffectKind.VHS, 0.8f)))
        tile(EffectKind.VHS).assertIsSelected()
        compose.onNodeWithText("80%").assertExists()

        tile(EffectKind.BLUR).performClick()

        assertEquals(emptyList(), sets, "selecting changes nothing")
        tile(EffectKind.BLUR).assertIsSelected()
        tile(EffectKind.VHS).assertIsNotSelected()
        compose.onNodeWithText("20%").assertExists()
    }

    @Test
    fun tapOnTheSelectedOneRemovesIt() {
        show(listOf(EffectChoice(EffectKind.BLUR, 0.2f), EffectChoice(EffectKind.VHS, 0.8f)))

        tile(EffectKind.VHS).performClick()

        assertEquals(listOf(listOf(EffectChoice(EffectKind.BLUR, 0.2f))), sets)
        tile(EffectKind.BLUR).assertIsSelected()

        tile(EffectKind.BLUR).performClick()

        assertEquals(emptyList(), sets.last())
        compose.onNodeWithContentDescription("Intensity").assertDoesNotExist()
        compose.onNodeWithText("Up to 3 effects on a clip").assertExists()
    }

    @Test
    fun fourthGoesToOnFull() {
        show(listOf(EffectChoice(EffectKind.BLUR), EffectChoice(EffectKind.GLOW), EffectChoice(EffectKind.FILM)))

        tile(EffectKind.WAVE).performClick()

        assertEquals(1, fulls)
        assertEquals(emptyList(), sets)
        tile(EffectKind.FILM).assertIsSelected()
    }

    @Test
    fun sliderSetsTheSelectedOnesIntensityOnRelease() {
        show(listOf(EffectChoice(EffectKind.BLUR, 0.2f), EffectChoice(EffectKind.VHS, 0.8f)))
        tile(EffectKind.BLUR).performClick()

        compose.onNodeWithContentDescription("Intensity").performSemanticsAction(SemanticsActions.SetProgress) { it(65f) }

        assertEquals(listOf(listOf(EffectChoice(EffectKind.BLUR, 0.65f), EffectChoice(EffectKind.VHS, 0.8f))), sets)

        compose.onNodeWithContentDescription("Intensity").performTouchInput { swipeRight(startX = centerX, endX = right) }

        assertEquals(2, sets.size, "one change a release")
        assertTrue(sets.last()[0].intensity > 0.9f, "dragged near the end: ${sets.last()[0].intensity}")
        assertEquals(0.8f, sets.last()[1].intensity, 0.0001f, "the other is kept")
    }

    @Test
    fun appliedTilesShowTheirOrder() {
        show(listOf(EffectChoice(EffectKind.WAVE), EffectChoice(EffectKind.BLUR)))

        assertEquals(listOf("1"), orderOf(EffectKind.WAVE))
        assertEquals(listOf("2"), orderOf(EffectKind.BLUR))
        assertEquals(emptyList(), orderOf(EffectKind.GLOW))

        tile(EffectKind.GLOW).performClick()

        assertEquals(listOf("3"), orderOf(EffectKind.GLOW))
    }

    @Test
    fun photoKindsAreSeven() {
        val photoKinds = EffectKind.entries.filter { it.forPhotos }
        show(kinds = photoKinds)

        assertEquals(
            listOf(
                EffectKind.BLUR,
                EffectKind.GLOW,
                EffectKind.VHS,
                EffectKind.FILM,
                EffectKind.RETRO,
                EffectKind.LIGHT_LEAK,
                EffectKind.NOISE_REDUCTION,
            ),
            photoKinds,
        )
        for (kind in EffectKind.entries) {
            val shown = compose.onAllNodes(hasTag("effect_${kind.name}")).fetchSemanticsNodes().size
            assertEquals(if (kind.forPhotos) 1 else 0, shown, "$kind")
        }
        compose.onNodeWithText("Noise reduction").assertExists()
        compose.onNodeWithText("Wave").assertDoesNotExist()
    }

    /** The order number shown on [kind]'s tile, if any. */
    private fun orderOf(kind: EffectKind): List<String> = compose
        .onAllNodes(hasTag("effect_order_${kind.name}"), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }

    private fun hasTag(tag: String) = SemanticsMatcher("tag $tag") { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
}
