package com.frameflow.studio.core.ai.nano

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClips
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PromptInput
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import java.io.File
import kotlinx.coroutines.CoroutineScope

/** Clip 1: a 12 s portrait video at 30 fps with sound; clip 2: a landscape photo. */
internal val nanoClips = EditClips.of(
    listOf(
        PlanItem(
            MediaAsset(
                "a", "content://media/a", MediaKind.VIDEO, "a.mp4", durationUs = 12_000_000, width = 1920, height = 1080,
                rotationDegrees = 90, frameRate = 30f, hasAudio = true,
            ),
            null,
        ),
        PlanItem(MediaAsset("b", "content://media/b", MediaKind.IMAGE, "b.jpg", width = 4000, height = 3000), null),
    ),
)

/** A request over [nanoClips] with [pictures] written and no sound, as Gemini Nano gets it. */
internal fun nanoInput(pictures: List<MediaKey>, choices: EditChoices = EditChoices(), previous: String? = null) = PromptInput(
    clips = nanoClips,
    pictures = pictures,
    sound = emptySet(),
    choices = choices,
    personMusic = null,
    appLanguage = "Malay",
    previous = previous,
)

/** A [NanoMemory] kept in a file in [dir], on [scope]. */
internal fun fileMemory(dir: File, scope: CoroutineScope) =
    NanoMemory(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "ai_cloud.preferences_pb") })
