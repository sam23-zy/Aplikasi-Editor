package com.frameflow.studio.core.media.export

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EncoderSelector
import com.frameflow.studio.core.media.capabilities.runsInSoftware
import com.google.common.collect.ImmutableList

/**
 * The encoders Media3 would pick, kept to the software ones, as Settings asks when hardware
 * encoding is off. A type with no software encoder keeps them all: a slower export is the choice,
 * a failed one never is.
 */
@OptIn(UnstableApi::class)
internal fun softwareEncoderSelector(base: EncoderSelector = EncoderSelector.DEFAULT): EncoderSelector = EncoderSelector { mimeType ->
    val all = base.selectEncoderInfos(mimeType)
    val software = all.filter { it.runsInSoftware() }
    if (software.isEmpty()) all else ImmutableList.copyOf(software)
}
