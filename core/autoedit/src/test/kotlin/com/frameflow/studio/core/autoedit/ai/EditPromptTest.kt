package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.AspectChoice
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EditPromptTest {
    private fun input(
        items: List<PlanItem> = listOf(video(durationUs = 12.5.s)),
        pictures: List<MediaKey> = emptyList(),
        sound: Set<Int> = emptySet(),
        choices: EditChoices = EditChoices(),
        personMusic: PersonMusic? = null,
        appLanguage: String = "English",
        previous: String? = null,
    ) = PromptInput(EditClips.of(items), pictures, sound, choices, personMusic, appLanguage, previous)

    /** The request: the prompt's first part. */
    private fun request(input: PromptInput): String {
        val first = EditPrompt.build(input).parts.first()
        assertIs<PromptPart.Text>(first)
        return first.text
    }

    @Test
    fun labelsUseADotWhateverTheLocale() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        try {
            assertEquals("12,5", String.format("%.1f", 12.5), "the phone's own format writes a comma")
            assertEquals("[clip 3 · 12.0 s]", EditPrompt.label(MediaKey(3, 12_000_000)))
            assertEquals("[clip 3 · 12.3 s]", EditPrompt.label(MediaKey(3, 12_345_678)))
            assertEquals("[clip 5 · photo]", EditPrompt.label(MediaKey(5, null)))
            assertEquals("[clip 3 · sound]", EditPrompt.label(MediaKey(3, null, sound = true)))
            val text = request(input(listOf(video(durationUs = 12.5.s))))
            assertTrue("12.5" in text)
            assertFalse("12,5" in text)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun partsComeClipByClipWithTheirLabels() {
        val pictures = listOf(MediaKey(1, 1_500_000), MediaKey(2, null), MediaKey(1, 500_000))

        val parts = EditPrompt.build(input(listOf(video(durationUs = 2.s), photo()), pictures, sound = setOf(1))).parts

        assertIs<PromptPart.Text>(parts.first())
        assertEquals(
            listOf(
                PromptPart.Text("[clip 1 · 0.5 s]"), PromptPart.Media(MediaKey(1, 500_000)),
                PromptPart.Text("[clip 1 · 1.5 s]"), PromptPart.Media(MediaKey(1, 1_500_000)),
                PromptPart.Text("[clip 1 · sound]"), PromptPart.Media(MediaKey(1, null, sound = true)),
                PromptPart.Text("[clip 2 · photo]"), PromptPart.Media(MediaKey(2, null)),
            ),
            parts.drop(1),
        )
    }

    @Test
    fun clipFactsAreUprightAndNeverNameTheFile() {
        val uri = "content://media/external/video/media/4242"
        val dateMillis = 1_767_225_600_000L // 1 January 2026
        val stored = video(id = "asset-7f3a", width = 1920, height = 1080, rotation = 90, date = dateMillis).let {
            it.copy(asset = it.asset.copy(displayName = "VID_20260101_rumah.mp4", uri = uri, sizeBytes = 12_345_678))
        }
        val prompt = EditPrompt.build(input(listOf(stored), pictures = listOf(MediaKey(1, 500_000)), sound = setOf(1)))

        val text = request(input(listOf(stored)))
        assertTrue("1080x1920" in text, text)
        assertTrue("portrait" in text, text)
        val everything = prompt.system + prompt.parts.filterIsInstance<PromptPart.Text>().joinToString("\n") { it.text }
        for (secret in listOf("VID_", "rumah", ".mp4", uri, "asset-7f3a", "2026", dateMillis.toString(), "12345678")) {
            assertFalse(secret in everything, "the prompt holds $secret")
        }
    }

    @Test
    fun choicesAreWordedAsInstructionsOrLeftToTheAi() {
        val chosen = EditChoices(style = AutoEditStyle.TRAVEL, aspect = AspectChoice.R9_16, lengthS = 30, music = MusicChoice.Library("open-road"))
        val lines = request(input(choices = chosen)).lines()
        for (line in listOf("Style: travel", "Aspect: 9:16", "Length: 30 s", "Music: open-road")) assertTrue(line in lines, line)

        val open = request(input(choices = EditChoices())).lines()
        for (line in listOf("Style: you choose", "Aspect: you choose", "Length: you choose, between 5 s and 180 s", "Music: you choose a track or none")) {
            assertTrue(line in open, line)
        }
        assertTrue("Music: none" in request(input(choices = EditChoices(music = MusicChoice.None))).lines())
    }

    @Test
    fun personSongIsDescribed() {
        val song = MusicChoice.Phone("content://media/audio/9", "Lagu_raya.mp3")

        val text = request(input(choices = EditChoices(music = song), personMusic = PersonMusic(192_000_000, 120f)))

        assertTrue("Music: the person's own song, 3:12 long, 120 bpm" in text.lines(), text)
        assertFalse("Lagu" in text)
        val noTempo = request(input(choices = EditChoices(music = song), personMusic = PersonMusic(192_000_000, null)))
        assertTrue("Music: the person's own song, 3:12 long" in noTempo.lines(), noTempo)
    }

    @Test
    fun languageFollowsTheDescriptionElseTheApp() {
        assertTrue("in Malay" in EditPrompt.build(input(appLanguage = "Malay")).system)

        val describedInput = input(choices = EditChoices(description = "jalan-jalan ke Melaka"), appLanguage = "Malay")
        assertTrue("same language as the person's description" in EditPrompt.build(describedInput).system)
        assertTrue("jalan-jalan ke Melaka" in request(describedInput))
    }

    @Test
    fun tryAgainAsksForADifferentVersion() {
        val text = request(input(previous = "A cheerful vlog."))

        assertTrue("A cheerful vlog." in text)
        assertTrue("clearly different version" in text)
        assertFalse("clearly different version" in request(input()))
    }

    @Test
    fun systemListsEveryBuildingBlock() {
        val system = EditPrompt.build(input()).system

        val ids = BuildingBlocks.TRANSITIONS.keys + BuildingBlocks.LOOKS + BuildingBlocks.EFFECTS.keys +
            BuildingBlocks.STYLES.keys + BuildingBlocks.TRACKS.keys + BuildingBlocks.ASPECTS.keys
        for (id in ids) assertTrue(id in system, id)
        for (style in AutoEditStyle.entries) {
            assertTrue(BuildingBlocks.styleLine(style) in system)
            assertTrue(style.defaultTrack.id in BuildingBlocks.styleLine(style))
        }
        for (track in MusicTrack.entries) {
            assertTrue(BuildingBlocks.trackLine(track) in system)
            assertTrue("${track.bpm} bpm" in BuildingBlocks.trackLine(track))
        }
    }
}
