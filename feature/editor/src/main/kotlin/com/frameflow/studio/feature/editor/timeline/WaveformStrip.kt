package com.frameflow.studio.feature.editor.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.model.Clip
import kotlin.math.ceil
import kotlin.math.max

/**
 * The sound of [clip] as bars, for the part of it this strip covers: from [fromPx] px after the
 * clip's start on the timeline. The bars keep their places on the clip as it scrolls. A flat line
 * stands in while [waveform] is still being read.
 */
@Composable
internal fun WaveformStrip(
    waveform: Waveform?,
    clip: Clip,
    scale: TimelineScale,
    fromPx: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val middle = size.height / 2f
        val line = 1.dp.toPx()
        if (waveform == null) {
            drawLine(color, Offset(0f, middle), Offset(size.width, middle), strokeWidth = line)
            return@Canvas
        }
        val step = 3.dp.toPx()
        val bar = 2.dp.toPx()
        val gain = clip.volume.coerceAtLeast(0f)
        val speed = clip.speed.toDouble()
        var x = (ceil(fromPx / step) * step - fromPx).coerceAtLeast(0f)
        while (x < size.width) {
            val sinceStartUs = scale.toUs(fromPx + x)
            val level = (waveform.levelAt(clip.sourceStartUs + (sinceStartUs * speed).toLong()) * gain).coerceAtMost(1f)
            val half = max(line, level * size.height) / 2f
            drawLine(color, Offset(x, middle - half), Offset(x, middle + half), strokeWidth = bar)
            x += step
        }
    }
}
