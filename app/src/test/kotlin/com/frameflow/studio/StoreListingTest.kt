package com.frameflow.studio

import java.io.DataInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Play listing in fastlane/metadata: its texts in the three languages, within Play's limits and
 * promising nothing a phone may not do, and the two images Play asks for.
 */
class StoreListingTest {
    // Tests run in the app module's folder; the listing is at the repository's root.
    private val root = File("..")
    private val metadata = File(root, "fastlane/metadata/android")

    private fun text(language: String, name: String): String = File(metadata, "$language/$name").readText()

    @Test
    fun eachLanguageHasItsFourTextsWithinPlaysLimits() {
        for (language in LANGUAGES) {
            for ((name, limit) in LIMITS) {
                val value = text(language, name).trim()
                assertTrue("$language/$name is blank", value.isNotBlank())
                assertTrue("$language/$name has ${value.length} characters, over $limit", value.length <= limit)
            }
        }
    }

    @Test
    fun eachTitleIsTheAppsName() {
        val strings = File(root, "app/src/main/res/values/strings.xml").readText()
        val appName = Regex("<string name=\"app_name\"[^>]*>([^<]+)</string>").find(strings)!!.groupValues[1]
        for (language in LANGUAGES) assertEquals(language, appName, text(language, "title.txt").trim())
    }

    @Test
    fun theListingPromisesNothingAPhoneMayNotDo() {
        for ((language, supports) in SUPPORTS) {
            for ((name, _) in LIMITS) {
                val value = text(language, name)
                assertFalse("$language/$name promises free AI", value.contains("free AI", ignoreCase = true))
                assertFalse("$language/$name promises 4K everywhere", value.contains("4K on every phone", ignoreCase = true))
                for (line in value.lines().filter { CAPABILITY.containsMatchIn(it) }) {
                    assertTrue("$language/$name: \"$line\" lacks \"$supports\"", line.contains(supports, ignoreCase = true))
                }
            }
        }
    }

    /**
     * Auto Edit is made by AI: the full description's Auto Edit line, and any line of the change notes
     * that names Auto Edit, names Gemini with the person's key and Gemini Nano only where the phone
     * supports it.
     */
    @Test
    fun autoEditLineNamesTheKeyAndNano() {
        for ((language, supports) in SUPPORTS) {
            val description = text(language, "full_description.txt").lines().filter { it.startsWith("• Auto Edit") }
            assertEquals("$language: Auto Edit lines in the full description", 1, description.size)
            val notes = text(language, "changelogs/default.txt").lines().filter { it.contains("Auto Edit") }
            for (line in description + notes) {
                assertTrue("$language: \"$line\" does not name Gemini Nano", line.contains("Gemini Nano"))
                assertTrue("$language: \"$line\" does not name the person's own key", KEY.getValue(language).containsMatchIn(line))
                assertTrue("$language: \"$line\" lacks \"$supports\"", line.contains(supports, ignoreCase = true))
            }
        }
    }

    @Test
    fun theIconAndFeatureGraphicHavePlaysSizesAndFormats() {
        assertEquals("icon: 512 × 512, RGBA", Png(512, 512, COLOUR_RGBA), png("icon.png"))
        assertEquals("feature graphic: 1024 × 500, RGB", Png(1024, 500, COLOUR_RGB), png("featureGraphic.png"))
    }

    @Test
    fun screenshotsAreFourPortraitPngs() {
        for (number in 1..4) {
            val shot = png("phoneScreenshots/$number.png")
            assertEquals("screenshot $number: 1080 × 1920", 1080 to 1920, shot.width to shot.height)
            assertTrue("screenshot $number: RGB or RGBA, was ${shot.colourType}", shot.colourType == COLOUR_RGB || shot.colourType == COLOUR_RGBA)
        }
        val extra = File(metadata, "en-US/images/phoneScreenshots").list().orEmpty().filter { it.endsWith(".png") } - (1..4).map { "$it.png" }.toSet()
        assertEquals("screenshots besides 1 to 4", emptyList<String>(), extra)
    }

    private data class Png(val width: Int, val height: Int, val colourType: Int)

    /** The width, height and colour type in [name]'s IHDR, the chunk every PNG starts with. */
    private fun png(name: String): Png = DataInputStream(File(metadata, "en-US/images/$name").inputStream()).use { input ->
        val signature = ByteArray(PNG_SIGNATURE.size).also(input::readFully)
        assertTrue("$name is not a PNG", signature.contentEquals(PNG_SIGNATURE))
        input.readInt() // the chunk's length
        val type = ByteArray(4).also(input::readFully)
        assertEquals("IHDR", String(type, Charsets.US_ASCII))
        val width = input.readInt()
        val height = input.readInt()
        input.readUnsignedByte() // bit depth
        Png(width, height, input.readUnsignedByte())
    }

    private companion object {
        val LANGUAGES = listOf("en-US", "ms", "id")
        val LIMITS = listOf(
            "title.txt" to 30,
            "short_description.txt" to 80,
            "full_description.txt" to 4_000,
            "changelogs/default.txt" to 500,
        )
        val SUPPORTS = mapOf(
            "en-US" to "where your phone supports it",
            "ms" to "jika telefon anda menyokongnya",
            "id" to "jika ponsel Anda mendukungnya",
        )

        /** Gemini with the person's own key, in each language. */
        val KEY = mapOf(
            "en-US" to Regex("Gemini with your own key"),
            "ms" to Regex("Gemini dengan kunci anda sendiri"),
            "id" to Regex("Gemini dengan kunci Anda sendiri"),
        )

        /** A resolution or frame rate some phones cannot make. */
        val CAPABILITY = Regex("(?i)\\b(4K|2160p|60 ?fps)\\b")
        const val COLOUR_RGB = 2
        const val COLOUR_RGBA = 6
        val PNG_SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    }
}
