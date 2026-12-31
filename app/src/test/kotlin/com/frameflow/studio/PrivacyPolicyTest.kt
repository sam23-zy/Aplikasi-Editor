package com.frameflow.studio

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/privacy-policy.md says what Auto Edit sends Gemini about each clip and the person's music
 * (design §5.3), and says none of it is never sent.
 */
class PrivacyPolicyTest {
    // Tests run in the app module's folder; the policy is at the repository's root.
    private val policy = File("..", "docs/privacy-policy.md").readText().replace(Regex("\\s+"), " ")

    @Test
    fun whatAutoEditSendsAboutEachClipIsListed() {
        for (fact in SENT) assertTrue("the policy doesn't say Auto Edit sends \"$fact\"", policy.contains(fact, ignoreCase = true))
    }

    @Test
    fun nothingAutoEditSendsIsCalledNeverSent() {
        val never = checkNotNull(Regex("Never sent:([^.]*)\\.").find(policy)) { "the policy has no \"Never sent:\" sentence" }.groupValues[1]
        for (word in listOf("metadata", "length", "frame rate", "shape", "order", "tempo")) {
            assertFalse("\"Never sent:$never.\" names $word, which Auto Edit sends", never.contains(word, ignoreCase = true))
        }
    }

    private companion object {
        /** The facts the prompt gives about each clip, and about the person's music. */
        val SENT = listOf(
            "kind",
            "shape",
            "length",
            "frame rate",
            "whether it has sound",
            "the order you picked",
            "date order",
            "never the date",
            "tempo",
        )
    }
}
